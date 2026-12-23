package access.manage;

import access.exception.UserRestrictionException;
import access.model.EntityType;
import access.model.Organization;
import access.model.User;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static access.manage.ManageData.getData;

public interface PolicyAccessRights {

    @SuppressWarnings("unchecked")
    default void confirmPolicyAccess(User user,
                                     PolicyDefinition policyDefinition,
                                     Manage manage,
                                     Organization organization) {
        if (user.isSuperUser()) {
            return;
        }
        Map<String, Object> data = identityProviderData(manage, organization);
        confirmSameIdentityProvider(user, policyDefinition, data);
        //All SP's must be linked to the IdP of the user (=authenticatingAuthority of the User)
        List<String> serviceProviderIdentifiers = policyDefinition.getServiceProviderIds().stream()
                .map(policyProvider -> policyProvider.getName())
                .toList();
        List<String> allowedEntities = ((List<Map<String, String>>) data.getOrDefault("allowedEntities", List.of()))
                .stream()
                .map(allowedEntry -> allowedEntry.get("name"))
                .toList();
        if (!new HashSet<>(allowedEntities).containsAll(serviceProviderIdentifiers)) {
            throwUserRestrictionException(user, policyDefinition);
        }
    }

    /**
     * Is the existing policy owned by the IdP of the organization? The SP's of the policy are deliberately not checked,
     * otherwise a policy can't be changed anymore after one of its SP's is disconnected from the IdP.
     */
    default void confirmPolicyOwnership(User user,
                                        PolicyDefinition existingPolicyDefinition,
                                        Manage manage,
                                        Organization organization) {
        if (user.isSuperUser()) {
            return;
        }
        confirmSameIdentityProvider(user, existingPolicyDefinition, identityProviderData(manage, organization));
    }

    private Map<String, Object> identityProviderData(Manage manage, Organization organization) {
        return getData(manage.providerByManageIdentifier(EntityType.saml20_idp, organization.getManageIdentifier()));
    }

    private void confirmSameIdentityProvider(User user,
                                             PolicyDefinition policyDefinition,
                                             Map<String, Object> identityProviderData) {
        List<String> entityId = List.of((String) identityProviderData.get("entityid"));
        //Is the IdP of the Policy the same as the IdP of the User?
        if (!policyDefinition.getIdentityProviderIds().stream()
                .map(policyProvider -> policyProvider.getName())
                .toList()
                .equals(entityId)) {
            throwUserRestrictionException(user, policyDefinition);
        }
    }

    default void throwUserRestrictionException(User user,
                                               PolicyDefinition policyDefinition) {
        throw new UserRestrictionException(
                String.format("User %s from %s is not allowed access to policy %s",
                        user.getEmail(), user.getAuthenticatingAuthority(), policyDefinition.getIdentityProviderIds()));
    }
}
