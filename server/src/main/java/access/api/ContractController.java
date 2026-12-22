package access.api;

import access.audit.AuditAction;
import access.audit.AuditCategory;
import access.audit.AuditLogger;
import access.config.Config;
import access.exception.JiraUnavailableException;
import access.exception.NotFoundException;
import access.exception.UserRestrictionException;
import access.jira.JiraClient;
import access.jira.JiraIssue;
import access.model.Contract;
import access.model.EntityType;
import access.model.Organization;
import access.model.User;
import access.repository.ContractRepository;
import access.repository.OrganizationRepository;
import access.repository.UserRepository;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static access.SwaggerOpenIdConfig.API_TOKENS_SCHEME_NAME;
import static access.SwaggerOpenIdConfig.OPEN_ID_SCHEME_NAME;

@RestController
@RequestMapping(value = {"/api/v1/contracts"}, produces = MediaType.APPLICATION_JSON_VALUE)
//JiraUnavailableException is thrown only after the contract has already been persisted - rolling back would
//silently undo that persist while leaving no record that the contract was ever submitted
@Transactional(noRollbackFor = JiraUnavailableException.class)
@EnableConfigurationProperties(Config.class)
@SecurityRequirement(name = OPEN_ID_SCHEME_NAME, scopes = {"openid"})
@SecurityRequirement(name = API_TOKENS_SCHEME_NAME)
public class ContractController implements UserAccessRights {

    private static final Log LOG = LogFactory.getLog(ContractController.class);

    private final ContractRepository contractRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final Config config;
    private final JiraClient jiraClient;
    private final AuditLogger auditLogger;

    public ContractController(ContractRepository contractRepository,
                              OrganizationRepository organizationRepository,
                              UserRepository userRepository,
                              Config config,
                              JiraClient jiraClient,
                              AuditLogger auditLogger) {
        this.auditLogger = auditLogger;
        this.contractRepository = contractRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.config = config;
        this.jiraClient = jiraClient;
    }

    @GetMapping("/unsigned")
    public ResponseEntity<List<Contract>> unsigned(User user) {
        LOG.debug("/unsigned contracts");

        confirmSuperUser(user);

        return ResponseEntity.ok(contractRepository.findBySignedContractFalse());
    }

    @GetMapping("/{organizationId}")
    public ResponseEntity<Contract> get(User user, @PathVariable("organizationId") Long organizationId) {
        LOG.debug("/get contract for organizationId " + organizationId);

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new NotFoundException("Organization not found"));
        user = reinitializeUser(user, userRepository);
        confirmInstitutionAdmin(user, organization);

        Contract contract = contractRepository.findByOrganizationId(organizationId)
                .orElseThrow(() -> new NotFoundException("Contract not found"));
        return ResponseEntity.ok(contract);
    }

    @PostMapping("/{organizationId}")
    public ResponseEntity<Contract> create(User user,
                                           @PathVariable("organizationId") Long organizationId,
                                           @Validated @RequestBody Contract contract) {
        LOG.debug("/create contract for organizationId " + organizationId + " by " + user.getEmail());

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new NotFoundException("Organization not found"));
        user = reinitializeUser(user, userRepository);
        confirmInstitutionAdmin(user, organization);

        //Never trust a client-supplied id on a create - would otherwise let save() merge() into (i.e. overwrite)
        //an arbitrary existing contract row instead of inserting a new one
        contract.setId(null);
        contract.setOrganization(organization);
        //No manual signing step in the test environment
        contract.setSignedContract(config.isTestEnvironment());
        Contract saved = contractRepository.save(contract);
        JiraClient.JiraCreateResult jiraResult = null;
        if (!config.isTestEnvironment()) {
            String summary = String.format("User %s submitted a contract for organization %s.",
                user.getName(), organization.getName());
            jiraResult = jiraClient.create(new JiraIssue(
                organization.getName(),
                null,
                String.format("%s%nVisit: %s/system/contracts",
                    summary, config.getClientUrl()),
                summary,
                EntityType.oidc10_rp,
                user.getEmail(),
                null,
                null
            ), true);
            String jiraKey = jiraResult.keyOrPlaceholder();
            LOG.info("Created Jira issue for new Contract: " + jiraKey);
            saved.setTicketKey(jiraKey);
        }
        saved = contractRepository.save(saved);
        auditLogger.log(user, organization, AuditCategory.ORGANISATION, AuditAction.CONTRACT_REQUESTED,
                "contract", saved.getId(), organization.getName(), null);
        //Only now that the contract is persisted - a Jira outage must not roll that back
        if (jiraResult != null) {
            jiraResult.throwIfFailed();
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{organizationId}")
    public ResponseEntity<Contract> update(User user,
                                           @PathVariable("organizationId") Long organizationId,
                                           @Validated @RequestBody Contract contract) {
        LOG.debug("/update contract for organizationId " + organizationId + " by " + user.getEmail());

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new NotFoundException("Organization not found"));
        user = reinitializeUser(user, userRepository);
        confirmInstitutionAdmin(user, organization);

        if (contract.isSignedContract() && !user.isSuperUser()) {
            throw new UserRestrictionException("Only super users can sign a contract");
        }

        Contract existing = contractRepository.findById(contract.getId())
                .orElseThrow(() -> new NotFoundException("Contract not found"));
        //Ensure the contract being updated actually belongs to the organization the caller is admin of,
        //otherwise a client-supplied id could hijack an arbitrary contract from a different organization
        if (existing.getOrganization() == null || !existing.getOrganization().getId().equals(organizationId)) {
            throw new NotFoundException("Contract not found");
        }

        //Merge only the caller-editable fields onto the persisted row - never save the raw request body, which
        //would let any institution admin silently un-sign a contract or rewrite its Jira ticketKey (signedContract
        //may only ever move false->true, and only via the super-user path below)
        existing.merge(contract);
        if (contract.isSignedContract() && user.isSuperUser()) {
            existing.setSignedContract(true);
        }
        Contract saved = contractRepository.save(existing);
        auditLogger.log(user, organization, AuditCategory.ORGANISATION, AuditAction.CONTRACT_UPDATED,
                "contract", saved.getId(), organization.getName(), null);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

}
