package access.invite;

import access.remote.RestClientFactory;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

@Service
public class InviteClient {

    private static final Log LOG = LogFactory.getLog(InviteClient.class);

    private final boolean enabled;
    private final String url;
    private final RestClient restClient;

    public InviteClient(@Value("${invite.enabled}") boolean enabled,
                        @Value("${invite.url}") String url,
                        @Value("${invite.user}") String user,
                        @Value("${invite.password}") String password) {
        this.enabled = enabled;
        this.url = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.restClient = RestClientFactory.buildRestClient(user, password);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> rolesPerOrganizationApplicationId(String organizationGUID,
                                                                       String applicationManageId) {
        if (!enabled) {
            return List.of();
        }
        try {
            return restClient.get()
                .uri(url + "/api/external/v1/internal/invite/roles/{organizationGUID}/{applicationManageId}",
                    organizationGUID, applicationManageId)
                .retrieve()
                .body(List.class);
        } catch (RestClientException e) {
            //Invite can be unavailable, the roles are optional
            LOG.warn("Could not fetch Invite roles: " + e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> rolesSummary(String organizationGUID) {
        if (!enabled) {
            return List.of();
        }
        return restClient.get()
            .uri(url + "/api/external/v1/internal/invite/roles-summary/" + organizationGUID)
            .retrieve()
            .body(List.class);
    }

    public List<Map<String, Object>> rolesPerUser(String sub) {
        if (!enabled) {
            return List.of();
        }
        try {
            return restClient.get()
                .uri(url + "/api/external/v1/internal/invite/roles-mine/{sub}", sub)
                .retrieve()
                .body(List.class);
        } catch (RestClientException e) {
            //Invite can be unavailable, the roles are optional
            LOG.warn("Could not fetch Invite roles: " + e.getMessage());
            return List.of();
        }
    }

    public boolean includeRolesMenuItem(String sub) {
        if (!enabled) {
            return false;
        }
        return Boolean.TRUE.equals(restClient.get()
            .uri(url + "/api/external/v1/internal/invite/has-roles/{sub}", sub)
            .retrieve()
            .body(Boolean.class));
    }
}
