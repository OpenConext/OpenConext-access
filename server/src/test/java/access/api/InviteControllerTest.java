package access.api;

import access.AbstractTest;
import access.AccessCookieFilter;
import access.model.EntityType;
import access.model.Organization;
import tools.jackson.core.type.TypeReference;
import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class InviteControllerTest extends AbstractTest {

    @SneakyThrows
    @Test
    void rolesPerOrganizationInviteApplication() {
        List<Map<String, Object>> roles = objectMapper.readValue(new ClassPathResource("/invite/roles.json").getInputStream(), new TypeReference<>() {
        });
        String rolesResult = objectMapper.writeValueAsString(roles);

        //Does not matter
        String applicationManageId = UUID.randomUUID().toString();

        stubFor(get(urlPathMatching("/api/external/v1/internal/invite/roles/" + ORGANISATION_GUID + "/" + applicationManageId)).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(rolesResult)));

        super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForGetChangeRequests(getChangeRequests());

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", "new_institution_admin",
            institutionalAdminEntitlementOperator(ORGANISATION_GUID));
        //This will create an institution admin with the ORGANISATION_GUID as organizationGUID
        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .get("/api/v1/users/me");

        List<Map<String, Object>> inviteRoles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("organizationGUID", ORGANISATION_GUID)
            .pathParam("applicationManageId", applicationManageId)
            .get("/api/v1/invite/roles/{organizationGUID}/{applicationManageId}")
            .as(new TypeRef<>() {
            });

        assertEquals(1, inviteRoles.size());
        assertEquals("Test Role Profile", inviteRoles.getFirst().get("name"));
    }

    @SneakyThrows
    @Test
    void rolesPerOrganizationInviteApplicationSuperUser() {
        List<Map<String, Object>> roles = objectMapper.readValue(new ClassPathResource("/invite/roles.json").getInputStream(), new TypeReference<>() {
        });
        String rolesResult = objectMapper.writeValueAsString(roles);

        //Does not matter
        String applicationManageId = UUID.randomUUID().toString();

        stubFor(get(urlPathMatching("/api/external/v1/internal/invite/roles/" + ORGANISATION_GUID + "/" + applicationManageId)).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(rolesResult)));

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", SUPER_SUB);

        List<Map<String, Object>> inviteRoles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("organizationGUID", ORGANISATION_GUID)
            .pathParam("applicationManageId", applicationManageId)
            .get("/api/v1/invite/roles/{organizationGUID}/{applicationManageId}")
            .as(new TypeRef<>() {
            });

        assertEquals(1, inviteRoles.size());
        assertEquals("Test Role Profile", inviteRoles.getFirst().get("name"));
    }

    @SneakyThrows
    @Test
    void rolesPerOrganizationInviteApplicationSuperUserOrganizationGUIDFallBack() {
        List<Map<String, Object>> roles = objectMapper.readValue(new ClassPathResource("/invite/roles.json").getInputStream(), new TypeReference<>() {
        });
        String rolesResult = objectMapper.writeValueAsString(roles);

        //Does not matter
        String applicationManageId = UUID.randomUUID().toString();

        //See src/main/resources/manage/saml20_idp.json coin:institution_guid
        stubFor(get(urlPathMatching("/api/external/v1/internal/invite/roles/ad93daef-0911-e511-80d0-005056956c1a/" + applicationManageId)).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(rolesResult)));
        stubForIdentityProviderByEntityId("http://mock-idp");

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", SUPER_SUB);

        List<Map<String, Object>> inviteRoles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("applicationManageId", applicationManageId)
            .get("/api/v1/invite/roles/undefined/{applicationManageId}")
            .as(new TypeRef<>() {
            });

        assertEquals(1, inviteRoles.size());
        assertEquals("Test Role Profile", inviteRoles.getFirst().get("name"));
    }

    @SneakyThrows
    @Test
    void rolesPerOrganizationInviteApplicationSuperUserNoOrganizationGUID() {
        stubForIdentityProviderByEntityId("https://idp.diy.surfconext.nl/saml2/idp/metadata.php");

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", SUPER_SUB);

        List<Map<String, Object>> inviteRoles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("applicationManageId", "nope")
            .get("/api/v1/invite/roles/undefined/{applicationManageId}")
            .as(new TypeRef<>() {
            });

        assertEquals(0, inviteRoles.size());
    }

    @SneakyThrows
    @Test
    void rolesPerOrganizationInviteApplicationNotAllowed() {
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForGetChangeRequests(getChangeRequests());

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", "new_institution_admin",
            institutionalAdminEntitlementOperator(ORGANISATION_GUID));
        //This will create an institution admin with the ORGANISATION_GUID as organizationGUID
        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .get("/api/v1/users/me");

        //Does not matter
        String applicationManageId = UUID.randomUUID().toString();

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("organizationGUID", "nope")
            .pathParam("applicationManageId", applicationManageId)
            .get("/api/v1/invite/roles/{organizationGUID}/{applicationManageId}")
            .then()
            .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @SneakyThrows
    @Test
    void rolesPerOrganizationInviteApplicationServerSideRequestForgery() {
        //Not a valid UUID
        String applicationManageId = "nope";

        super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForGetChangeRequests(getChangeRequests());

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", "new_institution_admin",
            institutionalAdminEntitlementOperator(ORGANISATION_GUID));
        //This will create an institution admin with the ORGANISATION_GUID as organizationGUID
        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .get("/api/v1/users/me");

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("organizationGUID", ORGANISATION_GUID)
            .pathParam("applicationManageId", applicationManageId)
            .get("/api/v1/invite/roles/{organizationGUID}/{applicationManageId}")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @SneakyThrows
    @Test
    void rolesPerOrganizationApplicationIdInviteUnavailable() {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", SUPER_SUB);
        stubFor(get(urlPathMatching("/api/external/v1/internal/invite/roles/.*"))
            .willReturn(aResponse().withStatus(503)));

        List<Map<String, Object>> roles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .pathParam("organizationGUID", ORGANISATION_GUID)
            .pathParam("applicationManageId", "1")
            .get("/api/v1/invite/roles/{organizationGUID}/{applicationManageId}")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .as(new TypeRef<>() {
            });

        assertEquals(0, roles.size());
    }

    @SneakyThrows
    @Test
    void rolesSummary() {
        List<Map<String, Object>> rolesMock = objectMapper.readValue(new ClassPathResource("/invite/roles_summary.json").getInputStream(),
            new TypeReference<>() {
            });
        stubFor(get(urlPathMatching("/api/external/v1/internal/invite/roles-summary/" + ORGANISATION_GUID))
            .willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(rolesMock))));

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", SUPER_SUB);

        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();
        stubForGetProvider(EntityType.saml20_idp, organization.getManageIdentifier());
        List<Map<String, String>> roles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .queryParam("organizationId", organization.getId())
            .get("/api/v1/invite/roles-summary")
            .as(new TypeRef<>() {
            });

        assertEquals(2, roles.size());
    }

    @SneakyThrows
    @Test
    void rolesMine() {
        List<Map<String, Object>> rolesMock = objectMapper.readValue(new ClassPathResource("/invite/roles_mine.json").getInputStream(),
            new TypeReference<>() {
            });
        stubFor(get(urlPathMatching("/api/external/v1/internal/invite/roles-mine/.*"))
            .willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(rolesMock))));

        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", MANAGE_SUB);

        List<Map<String, Object>> roles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .get("/api/v1/invite/roles-mine")
            .as(new TypeRef<>() {
            });

        assertEquals(2, roles.size());
        assertEquals("Harderwijk", roles.get(0).get("name"));
        assertEquals(0, roles.get(0).get("userRoleCount"));
        //The application is not known in Manage, so there is no name to show
        List<Map<String, Object>> unknownApplications = (List<Map<String, Object>>) roles.get(0).get("applicationMaps");
        assertEquals(true, unknownApplications.getFirst().get("unknown"));
        assertNull(unknownApplications.getFirst().get("name:en"));

        assertEquals("Konijn", roles.get(1).get("name"));
        List<Map<String, Object>> applications = (List<Map<String, Object>>) roles.get(1).get("applicationMaps");
        assertEquals("Test", applications.getFirst().get("name:en"));
    }

    @SneakyThrows
    @Test
    void rolesMineSuperUser() {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", SUPER_SUB);

        List<Map<String, Object>> roles = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .get("/api/v1/invite/roles-mine")
            .as(new TypeRef<>() {
            });

        assertEquals(0, roles.size());
        //Super users have no roles of their own, so Invite is never called
        verify(0, getRequestedFor(urlPathMatching("/api/external/v1/internal/invite/roles-mine/.*")));
    }

}
