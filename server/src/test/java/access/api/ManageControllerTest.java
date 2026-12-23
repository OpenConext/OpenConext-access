package access.api;

import access.AbstractTest;
import access.AccessCookieFilter;
import access.manage.MFAType;
import access.manage.StepUpType;
import access.model.Application;
import access.model.EntityType;
import access.model.Organization;
import access.security.InstitutionAdmin;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import com.nimbusds.jose.util.IOUtils;
import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import io.restassured.http.Method;
import io.restassured.response.Response;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SuppressWarnings("unchecked")
class ManageControllerTest extends AbstractTest {

    @Test
    void parseForbidden() {
        given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("url", "https://engine.test.surfconext.nl/authentication/sp/metadata"))
                .post("/api/v1/manage/parse")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void parseURL() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);
        String xml = IOUtils.readInputStreamToString(new ClassPathResource("/metadata.xml").getInputStream());
        stubFor(get(urlPathMatching("/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "html/xml")
                        .withBody(xml)
                        .withStatus(200)));

        List<Map<String, Object>> metaDataList = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("url", "http://localhost:8081/metadata"))
                .post("/api/v1/manage/parse")
                .as(new TypeRef<>() {
                });
        assertEquals(1, metaDataList.size());
        Map<String, Object> metaData = metaDataList.getFirst();
        assertEquals("SURFconext TEST EngineBlock", metaData.get("name"));
    }

    @Test
    void parseURLTooLarge() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);
        // Test config overrides config.metadata_url_max_bytes to 15000, so a body just over
        // that fits comfortably in the WireMock stub body.
        String tooLarge = "a".repeat(20_000);
        stubFor(get(urlPathMatching("/metadata-too-large"))
                .willReturn(aResponse().withHeader("Content-Type", "html/xml")
                        .withBody(tooLarge)
                        .withStatus(200)));

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("url", "http://localhost:8081/metadata-too-large"))
                .post("/api/v1/manage/parse")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void parseURLTimeout() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);
        // Test config overrides config.metadata_url_read_timeout_ms to 1000, so a short delay is enough.
        stubFor(get(urlPathMatching("/metadata-slow"))
                .willReturn(aResponse().withHeader("Content-Type", "html/xml")
                        .withFixedDelay(2_000)
                        .withBody("<md:EntityDescriptor xmlns:md=\"urn:oasis:names:tc:SAML:2.0:metadata\" entityID=\"https://slow\"/>")
                        .withStatus(200)));

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("url", "http://localhost:8081/metadata-slow"))
                .post("/api/v1/manage/parse")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void parseXML() throws Exception {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        String xml = IOUtils.readInputStreamToString(new ClassPathResource("/metadata.xml").getInputStream());
        List<Map<String, Object>> metaDataList = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("xml", xml))
                .post("/api/v1/manage/parse")
                .as(new TypeRef<>() {
                });
        assertEquals(1, metaDataList.size());
        Map<String, Object> metaData = metaDataList.getFirst();
        assertEquals("SURFconext TEST EngineBlock", metaData.get("name"));
    }

    @Test
    void identityProviders() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        this.stubForIdentityProviders();
        List<Map<String, Object>> identityProviders = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/manage/identity-providers")
                .as(new TypeRef<>() {
                });
        assertEquals(3, identityProviders.size());
    }

    @Test
    void autoComplete() throws JacksonException {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(SUPER_SUB);
        Map<String, List<Map<String, Object>>> entities = localManage.autoCompleteEntities(EntityType.saml20_sp, "Wiki");
        String body = objectMapper.writeValueAsString(entities);
        stubFor(get(urlPathMatching("/manage/api/internal/autocomplete/saml20_sp"))
                .withQueryParam("query", matching("Wiki"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(body)
                        .withStatus(200)));

        List<Map<String, Object>> suggestions = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("type", EntityType.saml20_sp)
                .queryParam("query", "Wiki")
                .get("/api/v1/manage/autocomplete/{type}")
                .as(new TypeRef<>() {
                });
        assertEquals(1, suggestions.size());
    }

    @Test
    void autocompleteForbiddenForNonSuperUser() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("type", EntityType.saml20_sp)
                .queryParam("query", "Wiki")
                .get("/api/v1/manage/autocomplete/{type}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @SneakyThrows
    @Test
    void policyByServiceProvider() {
        Map<String, Object> identityProvider = super.stubForIdentityProviderByEntityId("http://mock-idp");
        AccessCookieFilter accessCookieFilter = mockLoginFlow(SUPER_SUB);

        String serviceProviderEntityId = "https://network";
        //Stub the actual call to fetch the policies for a SP
        this.stubForPolicyByServiceProvider("http://mock-idp", serviceProviderEntityId);
        //The IdP is fetched to check the allowed entities
        this.stubForGetProvider(EntityType.saml20_idp, "7");
        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        List<Map<String, Object>> policies = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("entityId", serviceProviderEntityId)
                .queryParam("organizationId", organization.getId())
                .get("/api/v1/manage/policies")
                .as(new TypeRef<>() {
                });
        assertEquals(1, policies.size());
    }

    @SneakyThrows
    @Test
    void policiesByApplication() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        stubForPoliciesByServiceProviders();

        List<Map<String, Object>> policies = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .pathParam("applicationId", seedIdentifiers.get(BUDDY_CHECK))
                .get("/api/v1/manage/policies/by-application/{applicationId}")
                .as(new TypeRef<>() {
                });
        assertEquals(1, policies.size());
        assertEquals(Set.of("identityProviderIds", "serviceProviderIds"), policies.getFirst().keySet());
        //The entityIDs are determined server side
        verify(postRequestedFor(urlPathEqualTo("/manage/api/internal/rawSearch/policy"))
                .withRequestBody(equalToJson("""
                        {"data.serviceProviderIds.name": {"$in": ["https://engine.test.surfconext.nl"]}}
                        """)));
    }

    @Test
    void policiesByApplicationAndConnection() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(EXTERNAL_USER_SUB);
        stubForPoliciesByServiceProviders();

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .pathParam("applicationId", seedIdentifiers.get(BUDDY_CHECK))
                .queryParam("connectionId", seedIdentifiers.get(BUDDY_CHECK_TEST))
                .get("/api/v1/manage/policies/by-application/{applicationId}")
                .then()
                .statusCode(HttpStatus.OK.value());
    }

    @Test
    void policiesByApplicationConnectionOfOtherApplication() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .pathParam("applicationId", seedIdentifiers.get(TECHNO))
                .queryParam("connectionId", seedIdentifiers.get(BUDDY_CHECK_TEST))
                .get("/api/v1/manage/policies/by-application/{applicationId}")
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    void policiesByApplicationForbidden() {
        //Member of another organization
        assertPoliciesByApplicationForbidden(GUEST_SUB, BUDDY_CHECK);
        //Guest of the organization, without a membership of the application
        assertPoliciesByApplicationForbidden(EXTERNAL_USER_SUB, TECHNO);
        verify(0, postRequestedFor(urlPathEqualTo("/manage/api/internal/rawSearch/policy")));
    }

    private void assertPoliciesByApplicationForbidden(String sub, String applicationName) {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(sub);
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .pathParam("applicationId", seedIdentifiers.get(applicationName))
                .get("/api/v1/manage/policies/by-application/{applicationId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @SneakyThrows
    @Test
    void policyByIdentityProvider() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);

        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        //Stub the actual call to fetch the policies for a IdP
        this.stubForGetProvider(EntityType.saml20_idp, "7");
        this.stubForPolicyByIdentityProvider("http://mock-idp");

        List<Map<String, Object>> policies = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", organization.getId())
                .get("/api/v1/manage/identity-provider/policies")
                .as(new TypeRef<>() {
                });
        assertEquals(1, policies.size());
    }

    @SneakyThrows
    @Test
    void policyByServiceProviderNotAllowed() {
        Map<String, Object> attributes = Map.of(
                "sub", INSTITUTION_ADMIN);
        AccessCookieFilter accessCookieFilter = mockLoginFlow(attributes);

        String serviceProviderEntityId = "nope";
        //The IdP is fetched to check the allowed entities
        this.stubForGetProvider(EntityType.saml20_idp, "7");
        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("entityId", serviceProviderEntityId)
                .queryParam("organizationId", organization.getId())
                .get("/api/v1/manage/policies")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @SneakyThrows
    @Test
    void uniqueEntityId() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        String entityID = "https://network";
        List<Map<String, Object>> providers = localManage.uniqueEntityId(EntityType.saml20_sp, entityID);
        String body = objectMapper.writeValueAsString(providers);
        stubFor(post(urlPathMatching("/manage/api/internal/uniqueEntityId/saml20_sp"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(body)
                        .withStatus(200)));
        List<Map<String, Object>> serviceProviders = given()
                .when()
                .header(csrfHeader(accessCookieFilter))
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("entityID", entityID))
                .post("/api/v1/manage/unique-entity-id")
                .as(new TypeRef<>() {
                });
        assertEquals(1, serviceProviders.size());
    }

    @Test
    void privacyInfo() {
        List<Map<String, Object>> privacyInfo = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/manage/privacy")
                .as(new TypeRef<>() {
                });
        assertEquals(8, privacyInfo.size());
    }

    @Test
    void arpInfo() {
        Map<String, Object> arpInfo = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/manage/arp")
                .as(new TypeRef<>() {
                });
        List<Map<String, Object>> profiles = (List<Map<String, Object>>) arpInfo.get("profiles");
        List<Map<String, Object>> attributes = (List<Map<String, Object>>) arpInfo.get("attributes");
        //Check if all the attributes and optionalAttributes in the profiles are present in the attribute list
        boolean allAttributesPresent = profiles.stream().allMatch(profile -> {
            List<String> profileAttributes = (List<String>) profile.get("attributes");
            List<String> optionalAttributes = (List<String>) profile.get("optionalAttributes");
            return profileAttributes.stream().allMatch(attribute -> attributePresent(attribute, attributes)) &&
                    optionalAttributes.stream().allMatch(attribute -> attributePresent(attribute, attributes));
        });
        assertTrue(allAttributesPresent);
    }

    @Test
    void allowedAttributes() throws JacksonException {
        List<Map<String, Object>> allowedAttributes = localManage.allowedAttributes();
        String body = objectMapper.writeValueAsString(allowedAttributes);
        stubFor(get("/manage/api/internal/protected/allowed-attributes")
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(body)
                        .withStatus(200)));

        allowedAttributes = given()
                .when()
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .get("/api/v1/manage/allowed-attributes")
                .as(new TypeRef<>() {
                });
        assertEquals(9, allowedAttributes.size());
    }

    @Test
    void createPolicy() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);
        String policy = IOUtils.readInputStreamToString(new ClassPathResource("/manage/new_policy.json").getInputStream());
        stubFor(post(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(policy)
                        .withStatus(201)));
        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        Map<String, Object> newPolicy = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", organization.getId())
                .body(policy)
                .post("/api/v1/manage/policies")
                .as(new TypeRef<>() {
                });
        Map<String, Object> expectedPolicy = objectMapper.readValue(policy, new TypeReference<>() {
        });
        assertEquals(expectedPolicy, newPolicy);
        assertAuditEvent(access.audit.AuditAction.POLICY_CREATED);
    }

    @Test
    void createPolicyWithCidrNotations() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);
        String policy = IOUtils.readInputStreamToString(new ClassPathResource("/manage/new_policy_cidr_notations.json").getInputStream());
        stubFor(post(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(policy)
                        .withStatus(201)));
        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        Map<String, Object> newPolicy = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", organization.getId())
                .body(policy)
                .post("/api/v1/manage/policies")
                .as(new TypeRef<>() {
                });
        Map<String, Object> expectedPolicy = objectMapper.readValue(policy, new TypeReference<>() {
        });
        assertEquals(expectedPolicy, newPolicy);
        //The IP ranges of a regular policy must be sent to Manage unchanged
        verify(postRequestedFor(urlPathMatching("/manage/api/internal/metadata"))
                .withRequestBody(matchingJsonPath("$.data.cidrNotations[0].ipAddress", equalTo("192.168.0.0")))
                .withRequestBody(matchingJsonPath("$.data.cidrNotations[0].prefix", equalTo("24")))
                .withRequestBody(matchingJsonPath("$.data.cidrNotations[1].ipAddress", equalTo("2001:db8::"))));
        assertAuditEvent(access.audit.AuditAction.POLICY_CREATED);
    }

    @Test
    void uniquePolicyName() {
        //Regular expression and JSON characters must be treated as plain text
        String name = ".*\"}, \"$where\": \"1";
        stubForUniquePolicyName(localManage.providers(EntityType.policy));

        List<Map<String, Object>> policies = uniquePolicyName(MANAGE_SUB, Map.of("name", name))
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .as(new TypeRef<>() {
                });
        //Only the existence is returned, not the policies
        assertEquals(List.of(Map.of("name", name), Map.of("name", name)), policies);

        Map<String, Object> query = Map.of("data.name", Map.of("$regex", "^\\Q" + name + "\\E$", "$options", "i"));
        verify(postRequestedFor(urlPathEqualTo("/manage/api/internal/rawSearch/policy"))
                .withRequestBody(equalToJson(objectMapper.writeValueAsString(query))));
    }

    @Test
    void uniquePolicyNameNotTaken() {
        stubForUniquePolicyName(List.of());

        List<Map<String, Object>> policies = uniquePolicyName(MANAGE_SUB, Map.of("name", "policyName"))
                .as(new TypeRef<>() {
                });
        assertEquals(0, policies.size());
    }

    @Test
    void uniquePolicyNameInvalid() {
        uniquePolicyName(MANAGE_SUB, Map.of("name", " "))
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
        uniquePolicyName(MANAGE_SUB, Map.of("name", Map.of("$ne", "nope")))
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
        verify(0, postRequestedFor(urlPathEqualTo("/manage/api/internal/rawSearch/policy")));
    }

    @Test
    void uniquePolicyNameForbidden() {
        //Member of another organization and guest of the organization
        List.of(GUEST_SUB, EXTERNAL_USER_SUB).forEach(sub ->
                uniquePolicyName(sub, Map.of("name", ".*"))
                        .then()
                        .statusCode(HttpStatus.FORBIDDEN.value()));
        verify(0, postRequestedFor(urlPathEqualTo("/manage/api/internal/rawSearch/policy")));
    }

    private void stubForUniquePolicyName(List<Map<String, Object>> policies) {
        stubFor(post(urlPathEqualTo("/manage/api/internal/rawSearch/policy"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(policies))
                        .withStatus(200)));
    }

    private Response uniquePolicyName(String sub, Map<String, Object> body) {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(sub);
        return given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", seedIdentifiers.get(SHARE_LOGICS))
                .body(body)
                .post("/api/v1/manage/unique-policy-name");
    }

    @Test
    void updatePolicy() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        Map<String, Object> policyFromDB = super.stubForGetProvider(EntityType.policy, "1");
        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();
        stubForGetProvider(EntityType.saml20_idp, organization.getManageIdentifier());

        stubFor(put(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(policyFromDB))
                        .withStatus(201)));

        Map<String, Object> updatedPolicy = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", organization.getId())
                .body(policyFromDB)
                .put("/api/v1/manage/policies")
                .as(new TypeRef<>() {
                });
        assertEquals(policyFromDB, updatedPolicy);
    }

    @Test
    void createPolicyInstitutionAdmin() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        Map<String, Object> policy = ownedPolicy();
        stubForSavePolicy(policy);
        //All but the data must be ignored
        policy.put("type", EntityType.saml20_idp.name());
        policy.put("id", "8");

        savePolicy(Method.POST, policy)
                .then()
                .statusCode(HttpStatus.OK.value());

        verify(postRequestedFor(urlPathEqualTo("/manage/api/internal/metadata"))
                .withRequestBody(matchingJsonPath("$.type", equalTo("policy")))
                .withRequestBody(matchingJsonPath("$.id", absent()))
                .withRequestBody(matchingJsonPath("$.version", absent())));
        assertAuditEvent(access.audit.AuditAction.POLICY_CREATED);
    }

    @Test
    void createPolicyForbiddenForOtherIdentityProvider() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        Map<String, Object> policy = ownedPolicy();
        ((Map<String, Object>) policy.get("data")).put("identityProviderIds", List.of(Map.of("name", "https://idp-uu")));

        savePolicy(Method.POST, policy)
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
        verify(0, postRequestedFor(urlPathEqualTo("/manage/api/internal/metadata")));
    }

    @Test
    void updatePolicyInstitutionAdmin() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        stubForExistingPolicy("1", ownedPolicy());
        Map<String, Object> policy = ownedPolicy();
        stubForSavePolicy(policy);
        //The identifiers and type are determined by Manage
        policy.put("type", EntityType.saml20_idp.name());
        policy.put("version", 3);
        policy.put("revision", Map.of("number", 99));
        Map<String, Object> data = (Map<String, Object>) policy.get("data");
        data.put("eid", 1);
        data.put("policyId", "urn:surfconext:xacml:policy:id:other");
        data.put("active", false);

        savePolicy(Method.PUT, policy)
                .then()
                .statusCode(HttpStatus.OK.value());

        verify(putRequestedFor(urlPathEqualTo("/manage/api/internal/metadata"))
                .withRequestBody(matchingJsonPath("$.id", equalTo("1")))
                .withRequestBody(matchingJsonPath("$.type", equalTo("policy")))
                .withRequestBody(matchingJsonPath("$.version", equalTo("3")))
                .withRequestBody(matchingJsonPath("$.revision.number", equalTo("0")))
                .withRequestBody(matchingJsonPath("$.data.eid", equalTo("88260")))
                .withRequestBody(matchingJsonPath("$.data.policyId",
                        equalTo("urn:surfconext:xacml:policy:id:regular_test_policy")))
                .withRequestBody(matchingJsonPath("$.data.active", equalTo("false"))));
        assertAuditEvent(access.audit.AuditAction.POLICY_UPDATED);
    }

    @Test
    void updatePolicyRemoveDisconnectedServiceProvider() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        Map<String, Object> existingPolicy = ownedPolicy();
        ((Map<String, Object>) existingPolicy.get("data"))
                .put("serviceProviderIds", List.of(Map.of("name", "https://network"), Map.of("name", "https://disconnected")));
        stubForExistingPolicy("1", existingPolicy);
        stubForSavePolicy(existingPolicy);

        savePolicy(Method.PUT, ownedPolicy())
                .then()
                .statusCode(HttpStatus.OK.value());
    }

    @Test
    void updatePolicyForbiddenForPolicyOfOtherOrganization() {
        //The policy is owned by the IdP of another organization
        assertUpdateExistingPolicyForbidden(List.of(Map.of("name", "https://idp-uu")));
        //The policy is shared with the IdP of another organization
        assertUpdateExistingPolicyForbidden(List.of(Map.of("name", "http://mock-idp"), Map.of("name", "https://idp-uu")));
        //The policy is applicable for all IdP's
        assertUpdateExistingPolicyForbidden(List.of());
    }

    private void assertUpdateExistingPolicyForbidden(List<Map<String, String>> identityProviderIds) {
        String policyId = "29d9c813-441e-4cb7-adda-7a8b03d0b50f";
        stubForGetProvider(EntityType.saml20_idp, "7");
        Map<String, Object> existingPolicy = ownedPolicy();
        existingPolicy.put("id", policyId);
        ((Map<String, Object>) existingPolicy.get("data")).put("identityProviderIds", identityProviderIds);
        stubForExistingPolicy(policyId, existingPolicy);

        //The data itself is allowed, but the id is of a policy that is not owned
        Map<String, Object> policy = ownedPolicy();
        policy.put("id", policyId);
        savePolicy(Method.PUT, policy)
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());

        verify(0, putRequestedFor(urlPathEqualTo("/manage/api/internal/metadata")));
        assertNoAuditEvent(access.audit.AuditAction.POLICY_UPDATED);
    }

    @Test
    void updatePolicyInvalidId() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        for (Object id : new Object[]{null, 1, "", "../saml20_idp/7", "1?a=b", "{id}"}) {
            Map<String, Object> policy = ownedPolicy();
            policy.put("id", id);
            savePolicy(Method.PUT, policy)
                    .then()
                    .statusCode(HttpStatus.BAD_REQUEST.value());
        }
        verify(0, putRequestedFor(urlPathEqualTo("/manage/api/internal/metadata")));
    }

    private Map<String, Object> ownedPolicy() {
        //Deep copy, see server/src/main/resources/manage/policy.json
        return objectMapper.readValue(
                objectMapper.writeValueAsString(localManage.providerByManageIdentifier(EntityType.policy, "1")),
                new TypeReference<>() {
                });
    }

    private void stubForExistingPolicy(String policyId, Map<String, Object> policy) {
        stubFor(get(urlPathEqualTo("/manage/api/internal/metadata/policy/" + policyId))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(policy))
                        .withStatus(200)));
    }

    private void stubForSavePolicy(Map<String, Object> policy) {
        stubFor(any(urlPathEqualTo("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(policy))
                        .withStatus(200)));
    }

    private Response savePolicy(Method method, Map<String, Object> policy) {
        //MANAGE_SUB is an admin of ShareLogics and - unlike ADMIN_SUB - not a super user
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        return given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", seedIdentifiers.get(SHARE_LOGICS))
                .body(policy)
                .request(method, "/api/v1/manage/policies");
    }

    @Test
    void deletePolicyInstitutionAdmin() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        stubForExistingPolicy("1", ownedPolicy());
        stubFor(delete(urlPathEqualTo("/manage/api/internal/metadata/policy/1"))
                .willReturn(aResponse().withStatus(204)));

        deletePolicy("1")
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());
    }

    @Test
    void deletePolicyForbiddenForPolicyOfOtherOrganization() {
        stubForGetProvider(EntityType.saml20_idp, "7");
        Map<String, Object> policy = ownedPolicy();
        ((Map<String, Object>) policy.get("data")).put("identityProviderIds", List.of(Map.of("name", "https://idp-uu")));
        stubForExistingPolicy("1", policy);

        deletePolicy("1")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
        verify(0, deleteRequestedFor(urlPathEqualTo("/manage/api/internal/metadata/policy/1")));
    }

    private Response deletePolicy(String policyId) {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        return given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .queryParam("organizationId", seedIdentifiers.get(SHARE_LOGICS))
                .pathParam("policyId", policyId)
                .delete("/api/v1/manage/policies/{policyId}");
    }

    @Test
    void deletePolicy() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);
        // See server/src/main/resources/manage/policy.json
        String manageIdentifier = "1";
        super.stubForGetProvider(EntityType.policy, "1");
        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();
        stubForGetProvider(EntityType.saml20_idp, organization.getManageIdentifier());

        String url = String.format("/manage/api/internal/metadata/%s/%s",
                EntityType.policy.name(), manageIdentifier);
        stubFor(delete(urlPathMatching(url))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withStatus(204)));

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .queryParam("organizationId", organization.getId())
                .pathParam("policyId", manageIdentifier)
                .delete("/api/v1/manage/policies/{policyId}")
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());
        assertAuditEvent(access.audit.AuditAction.POLICY_DELETED);
    }

    @Test
    void rejectChangeRequest() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(ADMIN_SUB);
        stubFor(put(urlPathMatching("/manage/api/internal/change-requests/reject"))
                .willReturn(aResponse().withStatus(200)));
        stubForGetChangeRequests(List.of());

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(accessCookieFilter.csrfToken().getHeaderName(), accessCookieFilter.csrfToken().getToken())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(Map.of("id", "id", "type", EntityType.oidc10_rp.name(), "metaDataId", "MANAGE_IDENTIFIER"))
                .put("/api/v1/manage/reject-change-request")
                .then()
                .statusCode(200);

    }

    private boolean attributePresent(String attribute, List<Map<String, Object>> attributes) {
        return attributes.stream().anyMatch(attr -> attr.get("name").equals(attribute));
    }

    @Test
    void updateMetaDataConsent() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        Map<String, Object> identityProvider = stubForGetProvider(EntityType.saml20_idp, "7");
        stubFor(put(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(identityProvider))
                        .withStatus(200)));

        Map<String, Object> consent = Map.of(
                "identityProviderId", "7",
                "name", "https://wiki",
                "type", "no_consent",
                "explanation:en", "Test EN",
                "explanation:nl", "Test NL"
        );
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(consent)
                .put("/api/v1/manage/update/consent")
                .then()
                .statusCode(HttpStatus.CREATED.value());
    }

    @Test
    void updateMetaDataConsentForbiddenForGuest() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", GUEST_SUB);

        Map<String, Object> consent = Map.of(
                "identityProviderId", "7",
                "name", "https://wiki",
                "type", "no_consent",
                "explanation:en", "Test EN",
                "explanation:nl", "Test NL"
        );
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(consent)
                .put("/api/v1/manage/update/consent")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void updateMetaDataAssurance() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        Map<String, Object> identityProvider = stubForGetProvider(EntityType.saml20_idp, "7");
        stubFor(put(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(identityProvider))
                        .withStatus(200)));

        Map<String, Object> assurance = Map.of(
                "identityProviderId", "7",
                "mfaEntity", Map.of("name", "https://wiki", "level", MFAType.transparentAuthnContext.getValue()),
                "stepupEntity", Map.of("name", "https://wiki", "level", "http://test2.surfconext.nl/assurance/loa1.5")
        );
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.CREATED.value());
    }

    @Test
    void updateMetaDataAssuranceStepUpLoaTooLow() throws Exception {
        // ADMIN_SUB has no acr claim → loaLevel defaults to 1; loa2 requires loaLevel 2 → 403
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        stubForGetProvider(EntityType.saml20_idp, "7");

        Map<String, Object> assurance = Map.of(
                "identityProviderId", "7",
                "mfaEntity", Map.of("name", "https://wiki", "level", MFAType.transparentAuthnContext.getValue()),
                "stepupEntity", Map.of("name", "https://wiki", "level", "http://test2.surfconext.nl/assurance/loa2")
        );
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void updateMetaDataAssuranceMfaLoaTooLow() throws Exception {
        // ADMIN_SUB has no acr claim → loaLevel defaults to 1; loa2 requires loaLevel 2 → 403
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        stubForGetProvider(EntityType.saml20_idp, "7");


        Map<String, Object> stepupEntity = new HashMap<>();
        stepupEntity.put("name", "https://wiki");
        stepupEntity.put("level", null);
        Map<String, Object> assurance = Map.of(
                "identityProviderId", "7",
                "mfaEntity", Map.of("name", "https://wiki", "level", MFAType.mfa.getValue()),
                "stepupEntity", stepupEntity);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void updateMetaDataAssuranceWithSufficientLoaLevel() throws Exception {
        // Inject acr claim so loaLevel is resolved to 2, allowing loa2 step-up
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB,
                userInfo -> {
                    userInfo.put("acr", "http://test2.surfconext.nl/assurance/loa2");
                    return userInfo;
                });

        Map<String, Object> identityProvider = stubForGetProvider(EntityType.saml20_idp, "7");
        stubFor(put(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(identityProvider))
                        .withStatus(200)));

        Map<String, Object> assurance = Map.of(
                "identityProviderId", "7",
                "mfaEntity", Map.of("name", "https://wiki", "level", "https://refeds.org/profile/mfa"),
                "stepupEntity", Map.of("name", "https://wiki", "level", "http://test2.surfconext.nl/assurance/loa2")
        );
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.CREATED.value());
    }

    @Test
    void updateMetaDataAssuranceForbiddenForGuest() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", GUEST_SUB);

        Map<String, Object> assurance = Map.of(
                "identityProviderId", "7",
                "mfaEntity", Map.of("name", "https://wiki", "level", "http://schemas.microsoft.com/claims/multipleauthn"),
                "stepupEntity", Map.of("name", "https://wiki", "level", "http://test2.surfconext.nl/assurance/loa1.5")
        );
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void updateMetaDataAssuranceClearsMfaAndStepup() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        Map<String, Object> identityProvider = stubForGetProvider(EntityType.saml20_idp, "7");
        stubFor(put(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(identityProvider))
                        .withStatus(200)));

        // Sending null levels signals "clear this entry"
        Map<String, Object> assurance = new java.util.HashMap<>();
        assurance.put("identityProviderId", "7");
        Map<String, Object> mfaEntity = new java.util.HashMap<>();
        mfaEntity.put("name", "https://wiki");
        mfaEntity.put("level", null);
        assurance.put("mfaEntity", mfaEntity);
        Map<String, Object> stepupEntity = new java.util.HashMap<>();
        stepupEntity.put("name", "https://wiki");
        stepupEntity.put("level", null);
        assurance.put("stepupEntity", stepupEntity);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.CREATED.value());
    }

    @Test
    void updateMetaDataAssuranceNullStepupSkipsLoaCheck() throws Exception {
        // ADMIN_SUB has loaLevel=1; loa2 would normally be blocked, but null stepup skips the LoA check
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        Map<String, Object> identityProvider = stubForGetProvider(EntityType.saml20_idp, "7");
        stubFor(put(urlPathMatching("/manage/api/internal/metadata"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(identityProvider))
                        .withStatus(200)));

        Map<String, Object> assurance = new java.util.HashMap<>();
        assurance.put("identityProviderId", "7");
        Map<String, Object> mfaEntity = new java.util.HashMap<>();
        mfaEntity.put("name", "https://wiki");
        mfaEntity.put("level", MFAType.transparentAuthnContext.getValue());
        assurance.put("mfaEntity", mfaEntity);
        Map<String, Object> stepupEntity = new java.util.HashMap<>();
        stepupEntity.put("name", "https://wiki");
        stepupEntity.put("level", null);
        assurance.put("stepupEntity", stepupEntity);

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .body(assurance)
                .put("/api/v1/manage/update/assurance")
                .then()
                .statusCode(HttpStatus.CREATED.value());
    }

    @Test
    void serviceProviders() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", ADMIN_SUB);

        // ShareLogics org has manageIdentifier="7"; seed IdP has explicit allowedEntities, not allowedall
        stubForGetProvider(EntityType.saml20_idp, "7");
        // serviceProvidersByEntityID posts to both saml20_sp and oidc10_rp search endpoints
        stubForServiceProviders();

        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        List<Map<String, Object>> serviceProviders = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("organizationId", organization.getId())
                .get("/api/v1/manage/allowed-service-providers/{organizationId}")
                .as(new TypeRef<>() {
                });
        assertTrue(serviceProviders.size() > 0);
    }

    @Test
    void serviceProvidersForbiddenForGuest() throws Exception {
        AccessCookieFilter accessCookieFilter = openIDConnectFlow("/api/v1/users/me", GUEST_SUB);

        Organization organization = organizationRepository.findById(seedIdentifiers.get(SHARE_LOGICS)).get();

        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .header(csrfHeader(accessCookieFilter))
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("organizationId", organization.getId())
                .get("/api/v1/manage/allowed-service-providers/{organizationId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void identityProvidersActivatedBy() throws Exception {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(ADMIN_SUB);
        Application buddyCheck = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();

        //Both connections of BuddyCheck have the same entityID, the IdP allows it
        Map<String, Object> idp = objectMapper.readValue(
                objectMapper.writeValueAsString(localManage.providers(EntityType.saml20_idp).getFirst()), Map.class);
        ((List<Map<String, String>>) ((Map<String, Object>) idp.get("data")).get("allowedEntities"))
                .add(Map.of("name", "https://engine.test.surfconext.nl"));
        stubFor(post(urlPathMatching("/manage/api/internal/rawSearch/saml20_idp"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(List.of(idp)))
                        .withStatus(200)));

        List<Map<String, Object>> identityProviders = given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("applicationId", buddyCheck.getId())
                .get("/api/v1/manage/identity-providers-activated-by/{applicationId}")
                .as(new TypeRef<>() {
                });
        assertEquals(1, identityProviders.size());
        assertEquals("http://mock-idp", identityProviders.getFirst().get("entityid"));
        List<String> connections = (List<String>) identityProviders.getFirst().get("connections");
        assertEquals(2, connections.size());
    }

    @Test
    void identityProvidersActivatedByForbiddenForOtherOrganization() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(GUEST_SUB);
        Application buddyCheck = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        given()
                .when()
                .filter(accessCookieFilter.cookieFilter())
                .accept(ContentType.JSON)
                .contentType(ContentType.JSON)
                .pathParam("applicationId", buddyCheck.getId())
                .get("/api/v1/manage/identity-providers-activated-by/{applicationId}")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

}
