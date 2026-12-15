package access.menu;

import access.config.Config;
import access.config.Feature;
import access.invite.InviteClient;
import access.manage.Manage;
import access.model.Authority;
import access.model.Organization;
import access.model.OrganizationMembership;
import access.model.User;
import access.repository.OrganizationRepository;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Single source of truth for the visibility of the menu items in the SURF Access shell. Both the Access client and
 * (through the Invite server) the Invite client render their menu from the result.
 */
@Service
@EnableConfigurationProperties(Config.class)
public class MenuService {

    public static final String HOME = "home";
    public static final String USERS = "users";
    public static final String IDP = "idp";
    public static final String YOUR_APPS = "yourApps";
    public static final String CATALOGUE = "catalogue";
    public static final String POLICIES = "policies";
    public static final String ACCESSIBLE_APPS = "accessibleApps";
    public static final String INVITE = "invite";
    public static final String SRAM = "sram";
    //Rendered as "Support" in the header (top right) by the clients, not in the sidebar
    public static final String SERVICE_DESK = "serviceDesk";
    public static final String FEEDBACK = "feedback";
    public static final String STATISTICS = "statistics";
    public static final String AUDIT = "audit";
    //The only item for external users not yet provisioned: clicking it starts SSO, which auto-provisions the user
    public static final String ACCESS = "access";

    private static final Log LOG = LogFactory.getLog(MenuService.class);

    private final Config config;
    private final InviteClient inviteClient;

    private final Manage manage;
    private final OrganizationRepository organizationRepository;

    @Autowired
    public MenuService(Config config,
                       InviteClient inviteClient,
                       Manage manage,
                       OrganizationRepository organizationRepository) {
        this.config = config;
        this.inviteClient = inviteClient;
        this.manage = manage;
        this.organizationRepository = organizationRepository;
    }

    /**
     * The menu for a user not (yet) provisioned in Access, based on what is known: the home organization in the sub
     * and optionally the organization GUID. An internal user gets what they would get after provisioning, being a
     * regular member of their institution. An external user only gets the item to start SSO.
     */
    public MenuResponse unknownUserMenu(String sub, String organizationId, String organizationGuid) {
        if (isExternalSub(sub)) {
            return new MenuResponse(List.of(ACCESS), List.of(), null, null, true);
        }
        List<Organization> organizations = organizationsByGuid(organizationGuid);
        //Internal users are always provisioned in an institution, also when that organization does not exist yet
        List<String> menuItems = filterDisabledFeatures(menuItemsForAuthorities(false, Set.of(Authority.MEMBER), true));
        return new MenuResponse(
            alignInviteWithRoles(sub, menuItems, false),
            organizations.stream().map(MenuService::summary).toList(),
            currentOrganization(organizations, organizationId).map(MenuService::summary).orElse(null),
            null,
            false);
    }

    public MenuResponse menu(User user, String organizationId) {
        List<OrganizationMembership> memberships = user.getOrganizationMemberships().stream()
            .sorted(Comparator.comparing(OrganizationMembership::getId, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();
        List<MenuResponse.OrganizationSummary> organizations = memberships.stream()
            .map(OrganizationMembership::getOrganization)
            .map(MenuService::summary)
            .toList();
        Optional<Organization> current = currentOrganization(
            memberships.stream().map(OrganizationMembership::getOrganization).toList(), organizationId);
        List<String> menuItems = filterDisabledFeatures(menuItemsForUser(user, current.orElse(null)));
        boolean privileged = user.isSuperUser() || user.isInstitutionAdmin() || user.isInstitutionAdminByInvite();
        menuItems = alignInviteWithRoles(user.getSub(), menuItems, privileged);
        return new MenuResponse(
            menuItems,
            organizations,
            current.map(MenuService::summary).orElse(null),
            new MenuResponse.UserSummary(user.getName(), user.isSuperUser()),
            false);
    }

    /**
     * The sub has the format urn:collab:person:{schacHomeOrganization}:{uid}. A sub of any other format is treated as
     * external, as we can't establish that the user belongs to an institution.
     */
    private boolean isExternalSub(String sub) {
        String[] parts = sub.split(":");
        if (parts.length < 5 || !sub.toLowerCase().startsWith("urn:collab:person:")) {
            return true;
        }
        return config.getExternalSchacHomeOrganizations().stream().anyMatch(parts[3]::equalsIgnoreCase);
    }

    private List<Organization> organizationsByGuid(String organizationGuid) {
        if (!StringUtils.hasText(organizationGuid)) {
            return List.of();
        }
        try {
            return manage.identityProvidersByInstitutionalGUID(organizationGuid).stream()
                .map((Map<String, Object> idp) -> organizationRepository.findByManageIdentifier((String) idp.get("_id")))
                .flatMap(Optional::stream)
                .toList();
        } catch (RuntimeException e) {
            LOG.warn(String.format("Could not fetch the IdPs for organization GUID %s: %s", organizationGuid, e.getMessage()));
            return List.of();
        }
    }

    /**
     * The requested organization (id or manageIdentifier) when it is one of the user's organizations, otherwise the first.
     */
    private Optional<Organization> currentOrganization(List<Organization> organizations, String organizationId) {
        if (StringUtils.hasText(organizationId)) {
            Optional<Organization> requested = organizations.stream()
                .filter(o -> String.valueOf(o.getId()).equals(organizationId) || organizationId.equals(o.getManageIdentifier()))
                .findFirst();
            if (requested.isPresent()) {
                return requested;
            }
        }
        return organizations.stream().findFirst();
    }

    private List<String> menuItemsForUser(User user, Organization currentOrganization) {
        if (currentOrganization == null) {
            //Without an organization there is no other landing page than the home. Roles in Invite don't depend on
            //an organization in Access, e.g. external users with a pending join request: the item is removed for
            //users without Invite roles (except super users)
            List<String> items = commonMenuItems();
            items.add(0, HOME);
            items.add(INVITE);
            return items;
        }
        //Only the memberships of the current organization matter, the user can have other authorities elsewhere
        Set<Authority> authorities = user.getOrganizationMemberships().stream()
            .filter(m -> currentOrganization.getId().equals(m.getOrganization().getId()))
            .map(OrganizationMembership::getAuthority)
            .collect(java.util.stream.Collectors.toSet());
        return menuItemsForAuthorities(user.isSuperUser(), authorities,
            StringUtils.hasText(currentOrganization.getManageIdentifier()));
    }

    //Every user has access to the catalogue and help menu items
    private List<String> commonMenuItems() {
        List<String> items = new ArrayList<>(List.of(CATALOGUE, SERVICE_DESK));
        if (!config.isFeedbackWidgetEnabled()) {
            items.add(FEEDBACK);
        }
        return items;
    }

    private List<String> menuItemsForAuthorities(boolean superUser, Set<Authority> authorities, boolean isInstitution) {
        List<String> items = commonMenuItems();
        boolean onlyGuest = !authorities.isEmpty() && authorities.stream().allMatch(a -> a == Authority.GUEST);
        if (onlyGuest) {
            items.add(YOUR_APPS);
            if (superUser) {
                items.add(0, HOME);
            }
            return items;
        }
        boolean isMember = authorities.contains(Authority.MEMBER);
        boolean isAdmin = authorities.contains(Authority.ADMIN);
        if (isMember || isAdmin) {
            items.addAll(List.of(IDP, USERS, YOUR_APPS));
        }
        //Only the admins and members of an institution have a home, all others land on their apps
        if ((isMember || isAdmin) && isInstitution || superUser) {
            items.add(0, HOME);
        }
        if (isInstitution) {
            items.addAll(List.of(ACCESSIBLE_APPS, INVITE, SRAM));
        }
        if ((isAdmin || superUser) && isInstitution) {
            items.addAll(List.of(STATISTICS, POLICIES, AUDIT));
        }
        return items;
    }

    /**
     * Invite is by invitation only. A user with roles in Invite always gets the Invite item, regardless of the
     * authority in the organization (or the absence of an organization). Without roles there is nothing to manage
     * there, so the item is removed, unless the user is privileged (super user or institution admin). If Invite is
     * not available the items are left as they are.
     */
    private List<String> alignInviteWithRoles(String sub, List<String> items, boolean keepWithoutRoles) {
        boolean contains = items.contains(INVITE);
        if (contains && keepWithoutRoles) {
            return items;
        }
        boolean hasRoles;
        try {
            hasRoles = inviteClient.includeRolesMenuItem(sub);
        } catch (RuntimeException e) {
            LOG.warn(String.format("Could not fetch the Invite roles for %s: %s", sub, e.getMessage()));
            return items;
        }
        if (hasRoles) {
            if (contains) {
                return items;
            }
            List<String> result = new ArrayList<>(items);
            result.add(INVITE);
            return result;
        }
        return contains ? items.stream().filter(item -> !INVITE.equals(item)).toList() : items;
    }

    private List<String> filterDisabledFeatures(List<String> items) {
        Set<String> disabled = config.getFeatures() == null ? Set.of() : config.getFeatures().stream()
            .filter(feature -> !feature.enabled())
            .map(Feature::name)
            .map(Enum::name)
            .collect(java.util.stream.Collectors.toSet());
        return items.stream().filter(item -> !disabled.contains(item)).toList();
    }

    private static MenuResponse.OrganizationSummary summary(Organization organization) {
        return new MenuResponse.OrganizationSummary(organization.getId(), organization.getName(), organization.getManageIdentifier());
    }
}
