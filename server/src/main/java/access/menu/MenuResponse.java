package access.menu;

import java.util.List;

/**
 * The menu model for one user: the names of the menu items the user is allowed to see, in the current organization.
 * Paths, icons and labels are client-side concerns.
 * <p>
 * For users not (yet) known in Access the user is null. Then unknownExternalUser tells whether this is an external
 * (guest) user, who only gets the item to start SSO, or an internal user, who gets the menu of a regular member.
 */
public record MenuResponse(List<String> menuItems,
                           List<OrganizationSummary> organizations,
                           OrganizationSummary currentOrganization,
                           UserSummary user,
                           boolean unknownExternalUser) {

    public record OrganizationSummary(Long id, String name, String manageIdentifier) {
    }

    public record UserSummary(String name, boolean superUser) {
    }
}
