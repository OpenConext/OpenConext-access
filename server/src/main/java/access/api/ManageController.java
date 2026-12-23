package access.api;

import access.audit.AuditAction;
import access.audit.AuditCategory;
import access.audit.AuditLogger;
import access.audit.AuditStatus;
import access.audit.ChangeRequestReconciler;

import access.config.Config;
import access.exception.InvalidInputException;
import access.exception.NotFoundException;
import access.exception.UserRestrictionException;
import access.jira.JiraClient;
import access.manage.Assurance;
import access.manage.ChangeRequest;
import access.manage.Consent;
import access.manage.MFAType;
import access.manage.Manage;
import access.manage.StepUpType;
import access.manage.MetaData;
import access.manage.MetaDataFeedParser;
import access.manage.PolicyAccessRights;
import access.manage.PolicyDefinition;
import access.model.Authority;
import access.model.Application;
import access.model.Connection;
import access.model.EntityType;
import access.model.Organization;
import access.model.User;
import access.repository.ApplicationRepository;
import access.repository.ConnectionRepository;
import access.repository.OrganizationRepository;
import access.repository.UserRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Parameter;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.util.Timeout;
import org.opensaml.saml.saml2.metadata.EntityDescriptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import static access.api.Results.createResult;
import static access.manage.ManageData.getData;

@RestController
@RequestMapping(value = {"/api/v1/manage"}, produces = MediaType.APPLICATION_JSON_VALUE)
@EnableConfigurationProperties(Config.class)
@SuppressWarnings("unchecked")
public class ManageController implements UserAccessRights, PolicyAccessRights {

    private static final Log LOG = LogFactory.getLog(ManageController.class);
    private static final Pattern POLICY_ID_PATTERN = Pattern.compile("[\\w-]+");
    //Identifiers of a policy, assigned by Manage
    private static final List<String> POLICY_IMMUTABLE_ATTRIBUTES = List.of("eid", "policyId");

    private final MetaDataFeedParser metaDataFeedParser = new MetaDataFeedParser();
    private final Manage manage;
    private final ObjectMapper objectMapper;
    private final Map<String, Object> arpInfo;
    private final List<Map<String, Object>> privacyInfo;
    private final OrganizationRepository organizationRepository;
    private final JiraClient jiraClient;
    private final UserRepository userRepository;
    private final ConnectionRepository connectionRepository;
    private final ApplicationRepository applicationRepository;
    private final Config config;
    private final long maxMetadataUrlBytes;
    private final int metadataUrlConnectTimeoutMs;
    private final int metadataUrlReadTimeoutMs;
    private final boolean blockPrivateNetworkMetadataUrls;
    private final AuditLogger auditLogger;
    private final ChangeRequestReconciler changeRequestReconciler;

    public ManageController(Manage manage,
                            ObjectMapper objectMapper,
                            OrganizationRepository organizationRepository,
                            JiraClient jiraClient,
                            UserRepository userRepository,
                            ConnectionRepository connectionRepository,
                            ApplicationRepository applicationRepository,
                            Config config,
                            AuditLogger auditLogger,
                            ChangeRequestReconciler changeRequestReconciler,
                            @Value("${config.metadata_url_max_bytes}") long maxMetadataUrlBytes,
                            @Value("${config.metadata_url_connect_timeout_ms}") int metadataUrlConnectTimeoutMs,
                            @Value("${config.metadata_url_read_timeout_ms}") int metadataUrlReadTimeoutMs,
                            @Value("${config.metadata_url_block_private_networks}") boolean blockPrivateNetworkMetadataUrls) throws IOException {
        this.manage = manage;
        this.auditLogger = auditLogger;
        this.changeRequestReconciler = changeRequestReconciler;
        this.objectMapper = objectMapper;
        this.arpInfo = objectMapper.readValue(new ClassPathResource("/metadata/ARP.json").getInputStream(), new TypeReference<>() {
        });
        this.privacyInfo = objectMapper.readValue(new ClassPathResource("/metadata/Privacy.json").getInputStream(), new TypeReference<>() {
        });
        this.organizationRepository = organizationRepository;
        this.jiraClient = jiraClient;
        this.userRepository = userRepository;
        this.connectionRepository = connectionRepository;
        this.applicationRepository = applicationRepository;
        this.config = config;
        this.maxMetadataUrlBytes = maxMetadataUrlBytes;
        this.metadataUrlConnectTimeoutMs = metadataUrlConnectTimeoutMs;
        this.metadataUrlReadTimeoutMs = metadataUrlReadTimeoutMs;
        this.blockPrivateNetworkMetadataUrls = blockPrivateNetworkMetadataUrls;
    }

    @GetMapping("/arp")
    public ResponseEntity<Map<String, Object>> arp() {
        LOG.debug("/arp");

        return ResponseEntity.ok(this.arpInfo);
    }

    @GetMapping("/privacy")
    public ResponseEntity<List<Map<String, Object>>> privacy() {
        LOG.debug("/privacy");

        return ResponseEntity.ok(this.privacyInfo);
    }


    private static final int MAX_METADATA_URL_REDIRECTS = 5;

    @PostMapping("/parse")
    public ResponseEntity<List<MetaData>> parse(@RequestBody Map<String, String> requestBody) throws URISyntaxException, MalformedURLException {
        LOG.debug("/parse");

        List<EntityDescriptor> entityDescriptors;
        Resource resource;
        if (requestBody.containsKey("url")) {
            URL url = parseAndValidateUrl(requestBody.get("url"));
            resource = new ByteArrayResource(fetchBoundedUrlContent(url));
        } else {
            String xml = requestBody.get("xml");
            resource = new ByteArrayResource(xml.getBytes(Charset.defaultCharset()));
        }
        entityDescriptors = metaDataFeedParser.importXML(resource);
        return ResponseEntity.ok(entityDescriptors.stream().map(MetaData::new).toList());
    }

    private URL parseAndValidateUrl(String value) throws URISyntaxException, MalformedURLException {
        URL url = new URI(value).toURL();
        String protocol = url.getProtocol().toLowerCase();
        if (!List.of("http", "https").contains(protocol)) {
            throw new InvalidInputException("Not allowed protocol: " + protocol);
        }
        if (blockPrivateNetworkMetadataUrls) {
            assertPublicHost(url.getHost());
        }
        return url;
    }

    private void assertPublicHost(String host) {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new InvalidInputException("Unable to resolve metadata URL host: " + host);
        }
        for (InetAddress address : addresses) {
            if (isDisallowedAddress(address)) {
                throw new InvalidInputException("Metadata URL resolves to a disallowed network address");
            }
        }
    }

    private boolean isDisallowedAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        // IPv6 unique local addresses (fc00::/7) are not covered by isSiteLocalAddress
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }

    //DnsResolver is invoked by the HTTP client at the exact moment it opens the TCP connection, so the address(es)
    //validated here are guaranteed to be the same address(es) actually connected to - this closes the TOCTOU /
    //DNS-rebinding gap that exists when validation (e.g. assertPublicHost) and the real connection each perform
    //their own, separate DNS resolution
    private DnsResolver validatingDnsResolver() {
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                InetAddress[] addresses = InetAddress.getAllByName(host);
                if (blockPrivateNetworkMetadataUrls) {
                    for (InetAddress address : addresses) {
                        if (isDisallowedAddress(address)) {
                            throw new UnknownHostException("Metadata URL resolves to a disallowed network address");
                        }
                    }
                }
                return addresses;
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        };
    }

    private record MetadataUrlFetchStep(String redirectLocation, byte[] body) {
    }

    private MetadataUrlFetchStep handleMetadataUrlResponse(ClassicHttpResponse response) throws IOException {
        int status = response.getCode();
        if (status >= 300 && status < 400) {
            Header locationHeader = response.getFirstHeader("Location");
            String location = locationHeader != null ? locationHeader.getValue() : null;
            if (!StringUtils.hasText(location)) {
                throw new InvalidInputException("Redirect response without Location header");
            }
            return new MetadataUrlFetchStep(location, null);
        }
        if (status != 200) {
            throw new InvalidInputException("Unexpected HTTP status while fetching metadata URL: " + status);
        }
        HttpEntity entity = response.getEntity();
        if (entity == null) {
            return new MetadataUrlFetchStep(null, new byte[0]);
        }
        try (InputStream inputStream = entity.getContent()) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            long total = 0;
            int read;
            while ((read = inputStream.read(chunk)) != -1) {
                total += read;
                if (total > maxMetadataUrlBytes) {
                    throw new InvalidInputException(
                            "Metadata URL content exceeds maximum allowed size of " + maxMetadataUrlBytes + " bytes");
                }
                buffer.write(chunk, 0, read);
            }
            return new MetadataUrlFetchStep(null, buffer.toByteArray());
        }
    }

    private byte[] fetchBoundedUrlContent(URL initialUrl) {
        URL url = initialUrl;
        for (int redirect = 0; ; redirect++) {
            PoolingHttpClientConnectionManager connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
                    .setDnsResolver(validatingDnsResolver())
                    .setDefaultConnectionConfig(ConnectionConfig.custom()
                            .setConnectTimeout(Timeout.ofMilliseconds(metadataUrlConnectTimeoutMs))
                            .build())
                    .build();
            RequestConfig requestConfig = RequestConfig.custom()
                    .setResponseTimeout(Timeout.ofMilliseconds(metadataUrlReadTimeoutMs))
                    .build();

            try (CloseableHttpClient httpClient = HttpClientBuilder.create()
                    .setConnectionManager(connectionManager)
                    .setDefaultRequestConfig(requestConfig)
                    .disableRedirectHandling()
                    .disableCookieManagement()
                    .build()) {

                HttpGet request = new HttpGet(url.toURI());
                MetadataUrlFetchStep step = httpClient.execute(request, this::handleMetadataUrlResponse);

                if (step.redirectLocation() != null) {
                    if (redirect >= MAX_METADATA_URL_REDIRECTS) {
                        throw new InvalidInputException("Too many redirects while fetching metadata URL");
                    }
                    URI resolved = url.toURI().resolve(step.redirectLocation());
                    url = parseAndValidateUrl(resolved.toString());
                    continue;
                }
                return step.body();
            } catch (IOException | URISyntaxException e) {
                throw new InvalidInputException("Unable to fetch metadata from URL: " + e.getMessage());
            }
        }
    }


    @Transactional(readOnly = true)
    @GetMapping("/identity-providers")
    public ResponseEntity<List<Map<String, Object>>> identityProviders() {
        LOG.debug("/identityProviders");

        List<Map<String, Object>> providers = manage.providers(EntityType.saml20_idp);
        return ResponseEntity.ok(providers);
    }

    @Transactional(readOnly = true)
    @GetMapping("/identity-providers-activated-by/{applicationId}")
    public ResponseEntity<List<Map<String, Object>>> identityProvidersActivatedBy(User user,
                                                                                  @PathVariable Long applicationId) {
        LOG.debug("/identity-providers-activated-by for application " + applicationId + " by " + user.getEmail());

        Application application = applicationRepository.findDetailsById(applicationId)
            .orElseThrow(() -> new NotFoundException("Application not found"));
        user = reinitializeUser(user, userRepository);
        confirmApplicationWriteAccess(user, application);

        //Connection names by the entityID of the connection, all connections of the application are used
        Map<String, List<String>> connectionNamesByEntityId = new HashMap<>();
        application.getConnections().forEach(connection -> {
            String entityID = (String) connection.getMetaData().get("entityID");
            if (StringUtils.hasText(entityID)) {
                connectionNamesByEntityId.computeIfAbsent(entityID, k -> new ArrayList<>()).add(connection.getName());
            }
        });
        List<Map<String, Object>> identityProviders = manage
            .identityProvidersByAllowedEntityIds(new ArrayList<>(connectionNamesByEntityId.keySet()));

        List<Map<String, Object>> result = identityProviders.stream().map(idp -> {
            Map<String, Object> data = getData(idp);
            Map<String, Object> metaDataFields = (Map<String, Object>) data.getOrDefault("metaDataFields", Map.of());
            List<Map<String, String>> allowedEntities = (List<Map<String, String>>) data.getOrDefault("allowedEntities", List.of());
            List<String> connectionNames = allowedEntities.stream()
                .map(allowed -> connectionNamesByEntityId.get(allowed.get("name")))
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .distinct()
                .toList();
            Map<String, Object> light = new HashMap<>();
            light.put("id", idp.get("id"));
            light.put("entityid", data.get("entityid"));
            light.put("name:en", metaDataFields.get("name:en"));
            light.put("name:nl", metaDataFields.get("name:nl"));
            light.put("logo", metaDataFields.get("logo:0:url"));
            //publishedOn is a top-level attribute of the Manage entity
            light.put("publishedOn", idp.getOrDefault("publishedOn", data.get("publishedOn")));
            light.put("connections", connectionNames);
            return light;
        }).toList();
        return ResponseEntity.ok(result);
    }

    @Transactional(readOnly = true)
    @GetMapping("/allowed-service-providers/{organizationId}")
    public ResponseEntity<List<Map<String, Object>>> serviceProviders(User user, @PathVariable Long organizationId) {
        LOG.debug("/serviceProviders for user: " + user.getEmail());

        Organization organization = organizationRepository.getReferenceById(organizationId);

        user = reinitializeUser(user, userRepository);
        confirmOrganizationMembership(user, organization, Authority.ADMIN);

        boolean isIdentityProvider = StringUtils.hasText(organization.getManageIdentifier());
        List<Map<String, Object>> serviceProviders = List.of();
        if (isIdentityProvider) {
            Map<String, Object> identityProvider = manage.providerByManageIdentifier(
                    EntityType.saml20_idp, organization.getManageIdentifier());
            Map<String, Object> data = getData(identityProvider);
            boolean allowedall = (boolean) data.getOrDefault("allowedall", false);
            if (allowedall) {
                serviceProviders = manage.serviceProvidersLight();
            } else {
                List<Map<String, String>> allowedEntities = (List<Map<String, String>>) data.get("allowedEntities");
                List<String> names = allowedEntities.stream().map(allowedEntity -> allowedEntity.get("name")).toList();
                serviceProviders = manage.serviceProvidersByEntityID(names);
            }
        }
        return ResponseEntity.ok(serviceProviders);
    }

    @Transactional(readOnly = true)
    @GetMapping("/policies/by-application/{applicationId}")
    public ResponseEntity<List<Map<String, Object>>> policiesByApplication(
            @Parameter(hidden = true) User user,
            @PathVariable Long applicationId,
            @RequestParam(value = "connectionId", required = false) Long connectionId) {
        LOG.debug("/policiesByApplication for application " + applicationId + " by " + user.getEmail());

        Application application = applicationRepository.findDetailsById(applicationId)
                .orElseThrow(() -> new NotFoundException("Application not found"));
        user = reinitializeUser(user, userRepository);
        confirmApplicationWriteAccess(user, application);

        List<Connection> connections = application.getConnections().stream()
                .filter(connection -> connectionId == null || connectionId.equals(connection.getId()))
                .toList();
        if (connectionId != null && connections.isEmpty()) {
            throw new NotFoundException("Connection not found");
        }
        //Never use entityIDs from the client, as this would expose the policies of all other applications
        List<String> serviceProviderEntityIds = connections.stream()
                .map(connection -> (String) connection.getMetaData().get("entityID"))
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        List<Map<String, Object>> policies = manage.policiesByServiceProviders(serviceProviderEntityIds);
        //We need to send the identityProviderIds and serviceProviderIds for the client to check if the policy is owned
        List<Map<String, Object>> policyDataList = policies.stream().map(policy -> {
            Map<String, Object> data = getData(policy);
            return Map.of(
                    "identityProviderIds", data.getOrDefault("identityProviderIds", List.of()),
                    "serviceProviderIds", data.getOrDefault("serviceProviderIds", List.of()));
        }).toList();
        return ResponseEntity.ok(policyDataList);
    }

    @GetMapping("/identity-provider/policies")
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public ResponseEntity<List<Map<String, Object>>> identityProviderPolicies(@Parameter(hidden = true) User user,
                                                                              @RequestParam("organizationId") Long organizationId) {
        LOG.debug("/identityProviderPolicies for " + user.getEmail());

        Organization organization = organizationRepository.getReferenceById(organizationId);

        confirmInstitutionAdmin(user, organization);

        Map<String, Object> provider = this.manage.providerByManageIdentifier(EntityType.saml20_idp, organization.getManageIdentifier());

        List<Map<String, Object>> policies = this.manage.policiesByIdentityProvider((String) getData(provider).get("entityid"));
        return ResponseEntity.ok(policies);
    }


    @GetMapping("/policies")
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public ResponseEntity<List<Map<String, Object>>> policies(@Parameter(hidden = true) User user,
                                                              @RequestParam("entityId") String entityId,
                                                              @RequestParam("organizationId") Long organizationId) {
        LOG.debug("/policies for " + entityId + " for " + user.getEmail());
        Organization organization = organizationRepository.getReferenceById(organizationId);
        confirmInstitutionAdmin(user, organization);
        Map<String, Object> data = getIdentityProvider(organization);
        //we need to ensure the application is connected to the IdP of the user - realtime
        if (!user.isSuperUser()) {
            boolean noneMatch = ((List<Map<String, String>>) data.getOrDefault("allowedEntities", List.of()))
                    .stream()
                    .noneMatch(allowedEntity -> allowedEntity.get("name").equals(entityId));

            if (noneMatch) {
                throw new UserRestrictionException(String.format("User %s is not allowed to request policies for %s",
                        user.getEmail(), entityId));
            }
        }
        List<Map<String, Object>> policies = this.manage
                .policiesByServiceProvider((String) data.get("entityid"), entityId);
        return ResponseEntity.ok(policies);
    }


    @PostMapping("/policies")
    @Transactional
    public ResponseEntity<Map<String, Object>> createPolicy(User user,
                                                            @RequestParam("organizationId") Long organizationId,
                                                            @RequestBody Map<String, Object> policy) {
        LOG.debug("/createPolicy for " + policy + " for " + user.getEmail());

        Organization organization = organizationRepository.getReferenceById(organizationId);

        policyAccessAllowed(user, policy, organization);
        //Never trust the type, id or version from the client, only the data is authorized
        Map<String, Object> newPolicy = new HashMap<>();
        newPolicy.put("type", EntityType.policy.name());
        newPolicy.put("data", getData(policy));
        Map<String, Object> created = manage.createPolicy(newPolicy);
        auditPolicy(user, organization, AuditAction.POLICY_CREATED, newPolicy);
        return ResponseEntity.ok(created);
    }


    @PutMapping("/policies")
    @Transactional
    public ResponseEntity<Map<String, Object>> updatePolicy(User user,
                                                            @RequestParam("organizationId") Long organizationId,
                                                            @RequestBody Map<String, Object> policy) {
        LOG.debug("/updatePolicy for " + policy + " for " + user.getEmail());

        Organization organization = organizationRepository.getReferenceById(organizationId);

        policyAccessAllowed(user, policy, organization);
        //The new data is allowed, but the existing policy that is overwritten must also be owned by the organization
        Map<String, Object> existingPolicy = findExistingPolicy(policy.get("id"));
        confirmPolicyOwnership(user, policyDefinition(existingPolicy), manage, organization);

        Map<String, Object> policyUpdate = mergePolicyUpdate(existingPolicy, policy);
        Map<String, Object> data = getData(policyUpdate);
        String revisionNote = this.revisionNote("Policy", user, policyUpdate, data.get("serviceProviderIds").toString());
        data.put("revisionnote", revisionNote);
        Map<String, Object> updated = manage.updatePolicy(policyUpdate);
        auditPolicy(user, organization, AuditAction.POLICY_UPDATED, policyUpdate);
        return ResponseEntity.ok(updated);
    }

    @PutMapping("/update/consent")
    public ResponseEntity<Map<String, Object>> updateMetaDataConsent(User user,
                                                                     @RequestBody Consent consent) {
        LOG.debug("/updateMetaDataConsent for " + consent + " for " + user.getEmail());

        Organization organization = organizationRepository.findByManageIdentifier(consent.identityProviderId())
                .orElseThrow(() -> new NotFoundException("Organization not found"));

        User userFromDB = reinitializeUser(user, userRepository);
        confirmOrganizationMembership(userFromDB, organization, Authority.ADMIN);

        Map<String, Object> identityProvider = manage.providerByManageIdentifier(EntityType.saml20_idp, consent.identityProviderId());
        Map<String, Object> data = getData(identityProvider);
        //Ensure the application is connected to this IdP
        List<Map<String, String>> allowedEntities = (List<Map<String, String>>) data.get("allowedEntities");
        if (allowedEntities.stream()
                .noneMatch(entity -> consent.name().equals(entity.get("name")))) {
            throw new UserRestrictionException(String.format("%s is not allowed to uppdate consent for %s because this application is not connected to %s",
                    user.getEmail(),
                    consent.name(),
                    consent.identityProviderId()
            ));
        }

        List<Map<String, String>> disableConsent = (List<Map<String, String>>) data.computeIfAbsent("disableConsent", key -> new ArrayList<>());
        Optional<Map<String, String>> optionalCurrentConsent = disableConsent.stream()
                .filter(entry -> consent.name().equals(entry.get("name")))
                .findFirst();
        optionalCurrentConsent.ifPresentOrElse(
                currentConsent -> consent.updateManageMap(currentConsent),
                () -> disableConsent.add(consent.toManageMap()));
        String revisionNote = this.revisionNote("Consent", user, identityProvider, consent.name());
        data.put("revisionnote", revisionNote);
        manage.saveIdentityProvider(identityProvider);
        auditLogger.log(userFromDB, organization, AuditCategory.ACCESS, AuditAction.CONSENT_UPDATED,
                "application", consent.name(), consent.name(), null);

        return createResult();
    }

    @PutMapping("/update/assurance")
    public ResponseEntity<Map<String, Object>> updateMetaDataAssurance(User user,
                                                                       @RequestBody Assurance assurance) {
        LOG.debug("/updateMetaDataAssurance for " + assurance + " for " + user.getEmail());

        Organization organization = organizationRepository.findByManageIdentifier(assurance.identityProviderId())
                .orElseThrow(() -> new NotFoundException("Organization not found"));

        int loaLevel = user.getLoaLevel();
        User userFromDB = reinitializeUser(user, userRepository);
        confirmOrganizationMembership(userFromDB, organization, Authority.ADMIN);

        if (assurance.stepupEntity().level() != null) {
            StepUpType stepUpType = StepUpType.fromLevel(config.getAcrValues(), assurance.stepupEntity().level());
            if (loaLevel < stepUpType.getRequiredLoaLevel()) {
                throw new UserRestrictionException(String.format(
                        "User %s has loaLevel %d but stepUpType %s requires loaLevel %d",
                        user.getEmail(), loaLevel,
                        stepUpType, stepUpType.getRequiredLoaLevel()));
            }
        }

        if (assurance.mfaEntity().level() != null) {
            MFAType mfaType = MFAType.fromValue(assurance.mfaEntity().level());
            if (loaLevel < mfaType.getRequiredLoaLevel()) {
                throw new UserRestrictionException(String.format(
                        "User %s has loaLevel %d but mfaType %s requires loaLevel %d",
                        user.getEmail(), loaLevel,
                        mfaType, mfaType.getRequiredLoaLevel()));
            }
        }

        Map<String, Object> identityProvider = manage.providerByManageIdentifier(EntityType.saml20_idp, assurance.identityProviderId());
        Map<String, Object> data = getData(identityProvider);

        List<Map<String, String>> mfaEntities = (List<Map<String, String>>) data.computeIfAbsent("mfaEntities", key -> new ArrayList<>());
        String previousMfa = levelOf(mfaEntities, assurance.mfaEntity().name());
        if (assurance.mfaEntity().level() == null) {
            mfaEntities.removeIf(e -> assurance.mfaEntity().name().equals(e.get("name")));
        } else {
            Optional<Map<String, String>> existingMfa = mfaEntities.stream()
                    .filter(e -> assurance.mfaEntity().name().equals(e.get("name")))
                    .findFirst();
            existingMfa.ifPresentOrElse(
                    e -> e.put("level", assurance.mfaEntity().level()),
                    () -> {
                        Map<String, String> entry = new HashMap<>();
                        entry.put("name", assurance.mfaEntity().name());
                        entry.put("level", assurance.mfaEntity().level());
                        mfaEntities.add(entry);
                    });
        }

        List<Map<String, String>> stepupEntities = (List<Map<String, String>>) data.computeIfAbsent("stepupEntities", key -> new ArrayList<>());
        String previousStepup = levelOf(stepupEntities, assurance.stepupEntity().name());
        if (assurance.stepupEntity().level() == null) {
            stepupEntities.removeIf(e -> assurance.stepupEntity().name().equals(e.get("name")));
        } else {
            Optional<Map<String, String>> existingStepup = stepupEntities.stream()
                    .filter(e -> assurance.stepupEntity().name().equals(e.get("name")))
                    .findFirst();
            existingStepup.ifPresentOrElse(
                    e -> e.put("level", assurance.stepupEntity().level()),
                    () -> {
                        Map<String, String> entry = new HashMap<>();
                        entry.put("name", assurance.stepupEntity().name());
                        entry.put("level", assurance.stepupEntity().level());
                        stepupEntities.add(entry);
                    });
        }
        String revisionNote = this.revisionNote("Assurance", user, identityProvider, assurance.stepupEntity().name());
        data.put("revisionnote", revisionNote);
        manage.saveIdentityProvider(identityProvider);
        auditAssurance(userFromDB, organization, assurance.stepupEntity().name(), "stepup", previousStepup, assurance.stepupEntity().level());
        auditAssurance(userFromDB, organization, assurance.mfaEntity().name(), "mfa", previousMfa, assurance.mfaEntity().level());
        return createResult();
    }

    private String levelOf(List<Map<String, String>> entities, String name) {
        return entities.stream()
                .filter(entity -> name.equals(entity.get("name")))
                .map(entity -> entity.get("level"))
                .findFirst()
                .orElse(null);
    }

    private void auditAssurance(User user, Organization organization, String name, String field, String from, String to) {
        if (java.util.Objects.equals(from, to)) {
            return;
        }
        auditLogger.log(user, organization, AuditCategory.ACCESS, AuditAction.ASSURANCE_UPDATED,
                "application", name, name,
                AuditLogger.details("field", field, "from", from == null ? "none" : from, "to", to == null ? "none" : to));
    }

    @DeleteMapping("/policies/{policyId}")
    @Transactional
    public ResponseEntity<Void> deletePolicy(User user,
                                             @RequestParam("organizationId") Long organizationId,
                                             @PathVariable String policyId) {
        Map<String, Object> policy = manage.providerByManageIdentifier(EntityType.policy, policyId);

        Organization organization = organizationRepository.getReferenceById(organizationId);

        LOG.debug("/deletePolicy for " + policy + " for " + user.getEmail());

        policyAccessAllowed(user, policy, organization);
        manage.deletePolicy(policy);
        auditPolicy(user, organization, AuditAction.POLICY_DELETED, policy);
        return ResponseEntity.noContent().build();
    }

    private void auditPolicy(User user, Organization organization, AuditAction action, Map<String, Object> policy) {
        Map<String, Object> data = getData(policy);
        auditLogger.log(user, organization, AuditCategory.ACCESS, action, "policy", policy.get("id"),
                (String) data.get("name"), null);
    }


    @PostMapping("/unique-entity-id")
    public ResponseEntity<List<Map<String, Object>>> providersByEntityId(@RequestBody Map<String, String> data) {
        LOG.debug("/unique-entity-id for " + data);

        String entityID = data.get("entityID");
        //It does not matter which entityType we use, all services will be queried
        List<Map<String, Object>> providers = manage.uniqueEntityId(EntityType.saml20_sp, entityID);
        //Callers only need to know whether the entityID is taken, never the identifiers of the entities in Manage
        List<Map<String, Object>> existence = providers.stream()
            .map(provider -> Map.<String, Object>of("entityid", String.valueOf(entityID)))
            .toList();
        return ResponseEntity.ok(existence);
    }


    @PostMapping("/unique-policy-name")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Map<String, Object>>> uniquePolicyName(@Parameter(hidden = true) User user,
                                                                      @RequestParam("organizationId") Long organizationId,
                                                                      @RequestBody Map<String, String> properties) {
        LOG.debug("/unique-policy-name for " + properties + " by " + user.getEmail());

        Organization organization = organizationRepository.getReferenceById(organizationId);
        confirmInstitutionAdmin(user, organization);

        String name = properties.get("name");
        if (!StringUtils.hasText(name)) {
            throw new InvalidInputException("Policy name is required");
        }
        //Callers only need to know whether the name is taken, never the policies of other organizations
        List<Map<String, Object>> existence = manage.uniquePolicyName(name).stream()
                .map(policy -> Map.<String, Object>of("name", name))
                .toList();
        return ResponseEntity.ok(existence);
    }

    @GetMapping("/autocomplete/{type}")
    public List<Map<String, Object>> autoCompleteEntities(User user,
                                                          @PathVariable EntityType type,
                                                          @RequestParam("query") String query) {
        //Only used to import existing Manage entities, which is a super user feature. The results contain Manage identifiers
        confirmSuperUser(user);
        Map<String, List<Map<String, Object>>> entities = manage.autoCompleteEntities(type, query);
        //We concat the suggestions and alternatives
        List<Map<String, Object>> suggestions = entities.getOrDefault("suggestions", new ArrayList<>());
        List<Map<String, Object>> alternatives = entities.getOrDefault("alternatives", new ArrayList<>());
        suggestions.addAll(alternatives);
        return suggestions;
    }


    @GetMapping("/allowed-attributes")
    public ResponseEntity<List<Map<String, Object>>> allowedAttributes() {
        LOG.debug("/allowedAttributes");

        return ResponseEntity.ok(manage.allowedAttributes());
    }

    @GetMapping("/scopes")
    public ResponseEntity<List<Map<String, Object>>> allScopes() {
        LOG.debug("/scopes");

        return ResponseEntity.ok(manage.allScopes());

    }

    @Transactional
    @PutMapping("/reject-change-request")
    public ResponseEntity<Map<String, Object>> rejectChangeRequest(User user, @RequestBody ChangeRequest changeRequest) {
        LOG.debug("/reject-change-request " + changeRequest + " by " + user.getEmail());

        String metaDataId = changeRequest.getMetaDataId();
        Connection connection = connectionRepository.findByProtocolAndManageIdentifier(EntityType.valueOf(changeRequest.getType()), metaDataId)
                .orElseThrow(() -> new NotFoundException("No connection found for " + metaDataId));
        User userFromDB = reinitializeUser(user, userRepository);
        confirmApplicationWriteAccess(userFromDB, connection.getApplication());
        List<Map<String, Object>> changeRequests = manage.getChangeRequests(connection);
        changeRequests.stream().filter(cr -> cr.get("id").equals(changeRequest.getId()))
            .findAny()
                .ifPresent(cr -> {
                    manage.rejectChangeRequest(changeRequest);
                    changeRequestReconciler.closeLocally(userFromDB, connection.getApplication().getOrganization().getId(),
                            changeRequest.getId(), AuditStatus.REJECTED);
                    jiraClient.comment((String) cr.get("ticketKey"), "Ticket can be closed by request of the requestor");
                });
        return Results.okResult();
    }

    private void policyAccessAllowed(User user, Map<String, Object> policy, Organization organization) {
        confirmInstitutionAdmin(user, organization);
        confirmPolicyAccess(user, policyDefinition(policy), manage, organization);
    }

    private PolicyDefinition policyDefinition(Map<String, Object> policy) {
        //We don't want to use PolicyDefinition as @RequestBody, because the template from Manage is leading
        return this.objectMapper.convertValue(policy.get("data"), PolicyDefinition.class);
    }

    private Map<String, Object> findExistingPolicy(Object policyId) {
        //The id is provided by the client and ends up in the path of the Manage URL
        if (!(policyId instanceof String id) || !POLICY_ID_PATTERN.matcher(id).matches()) {
            throw new InvalidInputException("Invalid policy id");
        }
        Map<String, Object> existingPolicy = manage.providerByManageIdentifier(EntityType.policy, id);
        if (existingPolicy == null || !id.equals(existingPolicy.get("id")) ||
                !EntityType.policy.name().equals(existingPolicy.get("type"))) {
            throw new NotFoundException("Policy not found: " + id);
        }
        return existingPolicy;
    }

    private Map<String, Object> mergePolicyUpdate(Map<String, Object> existingPolicy, Map<String, Object> policy) {
        //The existing policy is leading for everything but the data, as Manage trusts the metadata we send
        Map<String, Object> policyUpdate = new HashMap<>(existingPolicy);
        if (policy.get("version") != null) {
            //Optimistic locking in Manage, based on the version the user has edited
            policyUpdate.put("version", policy.get("version"));
        }
        Map<String, Object> existingData = getData(existingPolicy);
        Map<String, Object> data = new HashMap<>(getData(policy));
        POLICY_IMMUTABLE_ATTRIBUTES.forEach(attribute -> {
            data.remove(attribute);
            if (existingData.containsKey(attribute)) {
                data.put(attribute, existingData.get(attribute));
            }
        });
        policyUpdate.put("data", data);
        return policyUpdate;
    }

    private Map<String, Object> getIdentityProvider(Organization organization) {
        //We can't use any cache as this method is called right after automatic connection allowed
        Map<String, Object> identityProvider = manage.providerByManageIdentifier(EntityType.saml20_idp, organization.getManageIdentifier());
        return getData(identityProvider);
    }

    private String revisionNote(String section, User user, Map<String, Object> identityProvider, String applicationEntityId) {
        return String.format("Update in %s settings by %s from %s for %s.",
                section,
                user.getName(),
                getData(identityProvider).get("entityid"),
                applicationEntityId);
    }

}
