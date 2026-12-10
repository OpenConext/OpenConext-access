package access.api;

import access.AbstractTest;
import access.AccessCookieFilter;
import access.manage.ManageData;
import access.model.Application;
import access.model.Connection;
import access.model.ConnectionStatus;
import access.model.EntityType;
import access.model.GrantType;
import access.model.State;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import lombok.SneakyThrows;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;

import com.github.tomakehurst.wiremock.verification.LoggedRequest;

import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings({"unchecked", "unsafe"})
class ConnectionControllerTest extends AbstractTest {

    @SneakyThrows
    private void stubForUniqueEntityId(List<Map<String, Object>> providers) {
        stubFor(post(urlPathMatching("/manage/api/internal/uniqueEntityId/saml20_sp"))
            .willReturn(aResponse().withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(providers))));
    }

    private Map<String, Object> newConnectionData(Application application, Map<String, Object> extra) {
        Map<String, Object> metaData = Map.of(
            "entityID", "https://new.entity.id",
            "redirectUrls", List.of("https://redirect.url"),
            "grantTypes", List.of("authorization_code")
        );
        Connection connection = new Connection("New Connection", application, metaData, EntityType.oidc10_rp);
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", application.getId()));
        connectionData.putAll(extra);
        return connectionData;
    }

    private io.restassured.response.ValidatableResponse postConnection(AccessCookieFilter accessCookieFilter, Map<String, Object> body) {
        return given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(body)
            .post("/api/v1/connections")
            .then();
    }

    @Test
    void createIgnoresClientControlledManageFields() {
        //Security regression: a client-supplied manageIdentifier would make saveProvider PUT over an entity of
        //another organization, a client-supplied state would skip the production change request process
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application application = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        stubForUniqueEntityId(List.of());

        Map<String, Object> body = newConnectionData(application, Map.of(
            "manageIdentifier", "5",
            "manageVersion", 42,
            "manageEid", 43,
            "state", State.prodaccepted.name(),
            "secretSet", true,
            "testIdpInitialized", true));
        Long id = postConnection(accessCookieFilter, body)
            .statusCode(HttpStatus.CREATED.value())
            .extract().jsonPath().getLong("id");

        Connection connectionFromDB = connectionRepository.findById(id).get();
        assertNull(connectionFromDB.getManageIdentifier());
        assertNull(connectionFromDB.getManageVersion());
        assertNull(connectionFromDB.getManageEid());
        assertEquals(State.testaccepted, connectionFromDB.getState());
        assertFalse(connectionFromDB.isSecretSet());
        assertFalse(connectionFromDB.isTestIdpInitialized());
        //Nothing is pushed to Manage for a connection with status OPEN
        assertTrue(findAll(putRequestedFor(urlPathMatching("/manage/api/internal/metadata"))).isEmpty());
    }

    @Test
    void createRejectsEntityIDAlreadyInManage() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application application = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        stubForUniqueEntityId(List.of(Map.of("_id", "5", "type", "oidc10_rp")));

        postConnection(accessCookieFilter, newConnectionData(application, Map.of()))
            .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void createRejectsServerOwnedStatus() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application application = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        stubForUniqueEntityId(List.of());

        postConnection(accessCookieFilter, newConnectionData(application, Map.of("status", ConnectionStatus.PROD_READY.name())))
            .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void create() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        stubForUniqueEntityId(List.of());
        Application application = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        Map<String, Object> metaData = Map.of(
            "entityID", "https://engine.test",
            "redirectUrls", List.of("https://redirect.url"),
            "grantTypes", List.of("authorization_code")
        );

        Connection connection = new Connection("New Connection", application, metaData, EntityType.oidc10_rp);
        //Otherwise rest-assured does not deserialize the Application
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", application.getId()));

        Connection savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .post("/api/v1/connections")
            .as(Connection.class);

        Connection connectionFromDB = connectionRepository.findById(savedConnection.getId()).get();
        assertEquals(connection.getName(), connectionFromDB.getName());
        assertEquals(metaData, connectionFromDB.getMetaData());
        assertAuditEvent(access.audit.AuditAction.CONNECTION_CREATED);
    }

    @Test
    void createInvalid() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application application = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        Map<String, Object> metaData = Map.of(
            "entityID", "https://engine.test",
            "grants", List.of("authorization_code")
        );

        Connection connection = new Connection("New Connection", application, metaData, EntityType.oidc10_rp);
        //Otherwise rest-assured does not deserialize the Application
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", application.getId()));

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .post("/api/v1/connections")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void update() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findById(seedIdentifiers.get(BUDDY_CHECK_TEST)).get();
        connection.setName("Changed");
        //Otherwise rest-assured does not deserialize the Application
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));

        Connection savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(Connection.class);

        Connection connectionFromDB = connectionRepository.findById(savedConnection.getId()).get();
        assertEquals(connection.getName(), connectionFromDB.getName());
        //A connection that is not production ready is saved continuously, that is not recorded
        assertNoAuditEvent(access.audit.AuditAction.CONNECTION_UPDATED);
    }

    @Test
    void updateProductionReady() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_TEST)).get();
        //PROD_READY can only be set by the server, so the connection must already be production ready
        connection.setStatus(ConnectionStatus.PROD_READY);
        connectionRepository.save(connection);
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));

        super.stubForSaveProvider(connection);
        Map<String, Object> idp = super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForSaveIdentityProvider(idp);
        super.stubForGetProvider(EntityType.saml20_idp, "7");

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .then()
            .statusCode(201);

        assertAuditEvent(access.audit.AuditAction.CONNECTION_UPDATED);
    }

    @Test
    void updateAndComplete() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_TEST)).get();
        connection.setStatus(ConnectionStatus.COMPLETE);
        //Otherwise rest-assured does not deserialize the Application
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));

        super.stubForSaveProvider(connection);
        Map<String, Object> idp = super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForSaveIdentityProvider(idp);
        super.stubForGetProvider(EntityType.saml20_idp, "7");

        Map<String, Object> savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(new TypeRef<>() {
            });
        String manageIdentifier = (String) savedConnection.get("manageIdentifier");
        assertNotNull(manageIdentifier);
        assertEquals(0, savedConnection.get("manageVersion"));
        assertEquals(ConnectionStatus.COMPLETE.name(), savedConnection.get("status"));

        //Now do a find, which needs stubbing for getProvider
        connection.setManageIdentifier(manageIdentifier);
        stubForGetProvider(connection);
        Connection connectionFromFind = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", connection.getId())
            .get("/api/v1/connections/{connectionId}")
            .as(new TypeRef<>() {
            });
        assertEquals(manageIdentifier, connectionFromFind.getManageIdentifier());
        assertEquals("https://engine.test.surfconext.nl", connectionFromFind.getMetaData().get("entityID"));
    }

    @SneakyThrows
    @Test
    void updateAndCreateChangeRequest() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();
        //See server/src/main/resources/manage/oidc10_rp.json
        connection.setManageIdentifier("5");
        connection.setStatus(ConnectionStatus.PROD_READY);
        connectionRepository.save(connection);

        Map<String, Object> metaData = connection.getMetaData();
        List<String> grantTypes = (List<String>) metaData.get("grantTypes");
        grantTypes.add(GrantType.DEVICE_CODE.name().toLowerCase());
        List<String> redirectUrls = (List<String>) metaData.get("redirectUrls");
        redirectUrls.add("https://redirect.nl");
        metaData.put("claimsInIdToken", true);

        Map<String, Object> provider = localManage.providerByManageIdentifier(EntityType.oidc10_rp, "10");
        metaData.put("arp", ManageData.getData(provider).get("arp"));

        //Otherwise rest-assured does not deserialize the Application
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));

        //Now stub all interaction with Manage (getProvider, saveChangeRequests, getChangeRequests)
        super.stubForGetProvider(connection);
        //Stubs the eduID identity provider lookup / change-requests check triggered for every PROD_READY connection
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        Map<String, String> manageResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));
        stubFor(put(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));

        List<Map<String, Object>> existingChangeRequests = getChangeRequests();
        Map<String, Object> existingChangeRequest = existingChangeRequests.getFirst();
        Map<String, Object> pathUpdates = (Map<String, Object>) existingChangeRequest.get("pathUpdates");
        pathUpdates.put("arp", ManageData.getData(provider).get("arp"));

        super.stubForGetChangeRequests(existingChangeRequests);

        Map<String, Object> savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(new TypeRef<>() {
            });
        String manageIdentifier = (String) savedConnection.get("manageIdentifier");
        assertNotNull(manageIdentifier);
        assertEquals(1, savedConnection.get("manageVersion"));
        assertEquals(ConnectionStatus.PROD_READY.name(), savedConnection.get("status"));

        //Assert the changeRequests
        List<Map<String, Object>> changeRequests = (List<Map<String, Object>>) savedConnection.get("changeRequests");
        assertEquals(2, changeRequests.size());
    }

    @SneakyThrows
    @Test
    void updateNameWithStaleLocalStateCreatesChangeRequest() {
        //The local state is only synced when the Manage version changes, so it can still be testaccepted for a
        //connection that is prodaccepted in Manage. The change must still end up as a (visible) change request
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();
        //See server/src/main/resources/manage/oidc10_rp.json
        connection.setManageIdentifier("5");
        connection.setStatus(ConnectionStatus.PROD_READY);
        connection.setState(State.testaccepted);
        connectionRepository.save(connection);

        Map<String, Object> provider = localManage.providerByManageIdentifier(EntityType.oidc10_rp, "10");
        connection.getMetaData().put("arp", ManageData.getData(provider).get("arp"));
        connection.setName("A new name");

        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));

        super.stubForGetProvider(connection);
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        Map<String, String> manageResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));
        stubFor(put(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));
        List<Map<String, Object>> changeRequests = getChangeRequests();
        ((Map<String, Object>) changeRequests.getFirst().get("pathUpdates")).put("metaDataFields.name:en", "A new name");
        super.stubForGetChangeRequests(changeRequests);

        Map<String, Object> savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(new TypeRef<>() {
            });
        assertNotEquals("A new name", savedConnection.get("name"));
        assertFalse(((List<?>) savedConnection.get("changeRequests")).isEmpty());
        //The change request was created instead of syncing the new name to Manage directly
        verify(1, putRequestedFor(urlPathMatching("/manage/api/internal/change-requests")));
        verify(0, putRequestedFor(urlPathEqualTo("/manage/api/internal/metadata")));
    }

    @SneakyThrows
    @Test
    void updateAndCreateChangeRequestWithArp() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();
        //See server/src/main/resources/manage/oidc10_rp.json
        connection.setManageIdentifier("10");
        connection.setStatus(ConnectionStatus.PROD_READY);
        connectionRepository.save(connection);

        Map<String, Object> metaData = connection.getMetaData();
        List<String> grantTypes = (List<String>) metaData.get("grantTypes");
        grantTypes.add(GrantType.DEVICE_CODE.name().toLowerCase());
        List<String> redirectUrls = (List<String>) metaData.get("redirectUrls");
        redirectUrls.add("https://redirect.nl");
        metaData.put("claimsInIdToken", true);

        Map<String, Object> provider = localManage.providerByManageIdentifier(EntityType.oidc10_rp, "10");
        metaData.put("arp", ManageData.getData(provider).get("arp"));

        //Otherwise rest-assured does not deserialize the Application
        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));

        //Now stub all interaction with Manage (getProvider, saveChangeRequests, getChangeRequests)
        super.stubForGetProvider(connection);
        //Stubs the eduID identity provider lookup / change-requests check triggered for every PROD_READY connection
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        Map<String, String> manageResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));
        stubFor(put(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));
        //This ensures a new change request is created
        super.stubForGetChangeRequests(List.of());

        Map<String, Object> savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(new TypeRef<>() {
            });
        String manageIdentifier = (String) savedConnection.get("manageIdentifier");
        assertNotNull(manageIdentifier);
        assertEquals(1, savedConnection.get("manageVersion"));
        assertEquals(ConnectionStatus.PROD_READY.name(), savedConnection.get("status"));
    }

    @SneakyThrows
    @Test
    void updateEduIdAccessRequestsChangeRequestAndJiraTicket() {
        //Toggling eduID access on a PROD_READY connection must not sync Manage directly (see
        //ConnectionController#eduIdAccessChangeRequest): a ChangeRequest per configured eduID identity provider
        //(see application.yml eduid-idp-entity-id) must be created instead, tied to one Jira ticket
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();
        //See server/src/main/resources/manage/oidc10_rp.json
        connection.setManageIdentifier("5");
        connection.setStatus(ConnectionStatus.PROD_READY);
        connection.setEduIdAccessEnabled(false);
        connectionRepository.save(connection);

        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));
        connectionData.put("eduIdAccessEnabled", true);

        super.stubForGetProvider(connection);
        //Both configured eduID identity providers resolve to this same stub - see application.yml eduid-idp-entity-id
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        //No pre-existing change requests for the connection's own metadata, nor for the eduID identity providers
        stubFor(get(urlPathMatching("/manage/api/internal/change-requests/oidc10_rp/.*")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("[]")));
        stubFor(get(urlPathMatching("/manage/api/internal/change-requests/saml20_idp/.*")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("[]")));

        Map<String, String> manageResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));

        Map<String, Object> savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(new TypeRef<>() {
            });
        assertEquals(ConnectionStatus.PROD_READY.name(), savedConnection.get("status"));

        //One eduID access change request is created per configured eduID identity provider (jira.enabled=false in
        //tests, so JiraClient#create returns a synthetic ticket key without an actual HTTP call to Jira)
        verify(2, postRequestedFor(urlPathMatching("/manage/api/internal/change-requests"))
            .withRequestBody(containing("EduIDAccessRequest")));
        assertEquals(2, auditEventRepository.findAll().stream()
            .filter(event -> event.getAction().equals(access.audit.AuditAction.CHANGE_REQUEST_SUBMITTED)
                && "EduIDAccessRequest".equals(event.getRequestType())
                && event.getStatus().equals(access.audit.AuditStatus.PENDING)).count());

        //The requested state is stored locally, even though Manage itself is not updated until the change request is approved
        Connection connectionFromDB = connectionRepository.findById(connection.getId()).get();
        assertTrue(connectionFromDB.isEduIdAccessEnabled());
    }

    @SneakyThrows
    @Test
    void updateEduIdAccessDoesNotDuplicateOutstandingChangeRequest() {
        //If an identical change request is already outstanding in Manage, no new ChangeRequest may be created
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();
        connection.setManageIdentifier("5");
        connection.setStatus(ConnectionStatus.PROD_READY);
        connection.setEduIdAccessEnabled(false);
        connectionRepository.save(connection);
        //See server/src/main/resources/manage/oidc10_rp.json - manageIdentifier "5" resolves to this entityid,
        //which is what ConnectionController#doUpdateConnection looks up via manage.providerByConnection
        String entityId = "https://calendar";

        Map<String, Object> connectionData = objectMapper.convertValue(connection, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", seedIdentifiers.get(BUDDY_CHECK)));
        connectionData.put("eduIdAccessEnabled", true);

        super.stubForGetProvider(connection);
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        stubFor(get(urlPathMatching("/manage/api/internal/change-requests/oidc10_rp/.*")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("[]")));
        //An identical ADDITION change request for this entityId is already outstanding for the eduID identity provider
        Map<String, Object> outstandingChangeRequest = Map.of(
            "type", "saml20_idp",
            "pathUpdateType", "ADDITION",
            "requestType", "EduIDAccessRequest",
            "pathUpdates", Map.of("allowedEntities", Map.of("name", entityId))
        );
        stubFor(get(urlPathMatching("/manage/api/internal/change-requests/saml20_idp/.*")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(List.of(outstandingChangeRequest)))));
        Map<String, String> manageResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));

        Map<String, Object> savedConnection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .as(new TypeRef<>() {
            });
        assertEquals(ConnectionStatus.PROD_READY.name(), savedConnection.get("status"));

        //No new eduID access change request is created since an identical one is already outstanding
        verify(0, postRequestedFor(urlPathMatching("/manage/api/internal/change-requests"))
            .withRequestBody(containing("EduIDAccessRequest")));

        Connection connectionFromDB = connectionRepository.findById(connection.getId()).get();
        assertTrue(connectionFromDB.isEduIdAccessEnabled());
    }

    @SneakyThrows
    @Test
    void findConnectionShowsOutstandingEduIdAccessChangeRequest() {
        //The publish section in the client shows a warning when an eduID access change request is outstanding,
        //driven by Connection#eduIdAccessChangeRequestPending as populated by ConnectionController#find
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();
        connection.setManageIdentifier("5");
        connection.setStatus(ConnectionStatus.PROD_READY);
        connectionRepository.save(connection);
        String entityId = (String) connection.getMetaData().get("entityID");

        super.stubForGetProvider(connection);
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        stubFor(get(urlPathMatching("/manage/api/internal/change-requests/oidc10_rp/.*")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("[]")));
        Map<String, Object> outstandingChangeRequest = Map.of(
            "type", "saml20_idp",
            "pathUpdateType", "ADDITION",
            "requestType", "EduIDAccessRequest",
            "pathUpdates", Map.of("allowedEntities", Map.of("name", entityId))
        );
        stubFor(get(urlPathMatching("/manage/api/internal/change-requests/saml20_idp/.*")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(List.of(outstandingChangeRequest)))));

        Map<String, Object> connectionFromApi = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", connection.getId())
            .get("/api/v1/connections/{connectionId}")
            .as(new TypeRef<>() {
            });

        assertEquals(true, connectionFromApi.get("eduIdAccessChangeRequestPending"));
    }

    @Test
    void find() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Connection connection = connectionRepository.findById(seedIdentifiers.get(BUDDY_CHECK_PROD)).get();

        Map<String, Map<String, Object>> data = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("manageType", connection.getProtocol())
            .pathParam("manageIdentifier", connection.getManageIdentifier())
            .get("/api/v1/connections/{manageType}/{manageIdentifier}")
            .as(new TypeRef<>() {
            });

        assertEquals(connection.getId().intValue(), data.get("connection").get("id"));
    }

    @Test
    void find404() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("manageType", EntityType.oidc10_rp)
            .pathParam("manageIdentifier", "nope")
            .get("/api/v1/connections/{manageType}/{manageIdentifier}")
            .then()
            .statusCode(HttpStatus.NOT_FOUND.value());

    }

    @Test
    void findRelyingParties() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(ADMIN_SUB);

        super.stubForGetProvider(EntityType.oidc10_rp, MANAGE_IDENTIFIER, "5");

        List<Map<String, Object>> connections = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("organizationId", seedIdentifiers.get(SHARE_LOGICS))
            .get("/api/v1/connections/relying-parties/{organizationId}")
            .as(new TypeRef<>() {
            });
        assertEquals(2, connections.size());
    }

    @SneakyThrows
    @Test
    void findAndSyncWithManage() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);

        String provider = IOUtils.toString(new ClassPathResource("/manage/playground_rp.json").getInputStream(), Charset.defaultCharset());
        stubFor(get(urlPathMatching("/manage/api/internal/metadata/oidc10_rp/" + MANAGE_IDENTIFIER)).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(provider)));
        stubForGetChangeRequests(getChangeRequests());
        //Stubs the eduID identity provider lookup / change-requests check triggered for every PROD_READY connection
        super.stubForIdentityProviderByEntityId("http://mock-idp");

        Map<String, Object> connection = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", seedIdentifiers.get(BUDDY_CHECK_PROD))
            .get("/api/v1/connections/{connectionId}")
            .as(new TypeRef<>() {
            });
        //See /manage/playground_rp.json
        assertEquals(244, connection.get("manageVersion"));
        assertEquals(ConnectionStatus.PROD_READY.name(), connection.get("status"));
        assertEquals(2, ((List) connection.get("changeRequests")).size());
        assertEquals(false, connection.get("eduIdAccessChangeRequestPending"));
    }

    @SneakyThrows
    @Test
    void findChangeRequests() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);

        String body = IOUtils.toString(new ClassPathResource("/manage/change_requests.json").getInputStream(), Charset.defaultCharset());
        String url = String.format("/manage/api/internal/change-requests/%s/%s", EntityType.oidc10_rp, MANAGE_IDENTIFIER);
        stubFor(get(urlPathMatching(url)).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(body)));

        List<Map<String, Object>> changeRequests = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", seedIdentifiers.get(BUDDY_CHECK_PROD))
            .get("/api/v1/connections/change-requests/{connectionId}")
            .as(new TypeRef<>() {
            });
        assertEquals(2, changeRequests.size());
    }

    @Test
    void resetSecret() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Map<String, String> newSecret = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", seedIdentifiers.get(BUDDY_CHECK_TEST))
            .put("/api/v1/connections/reset-secret/{connectionId}")
            .as(new TypeRef<>() {
            });
        Connection connection = connectionRepository.findDetailsById(seedIdentifiers.get(BUDDY_CHECK_TEST)).get();
        assertEquals(newSecret.get("secret"), connection.getMetaData().get("secret"));
    }

    @Test
    void deleteConnection() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Long connectionId = seedIdentifiers.get(BUDDY_CHECK_TEST);

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", connectionId)
            .delete("/api/v1/connections/{connectionId}")
            .then()
            .statusCode(204);

        Optional<Connection> optionalConnection = connectionRepository.findById(connectionId);
        assertFalse(optionalConnection.isPresent());
    }

    @Test
    void deleteConnectionWithManageProvider() {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Long connectionId = seedIdentifiers.get(BUDDY_CHECK_PROD);

        super.stubForDeleteProvider(EntityType.oidc10_rp, MANAGE_IDENTIFIER);

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", connectionId)
            .delete("/api/v1/connections/{connectionId}")
            .then()
            .statusCode(HttpStatus.NO_CONTENT.value());

        Optional<Connection> optionalConnection = connectionRepository.findById(connectionId);
        assertFalse(optionalConnection.isPresent());
    }

    @SneakyThrows
    @Test
    void updateConnectionRequestProductionStatus() {
        //We can't run transactional here, so we need to manually set references to avoid lazy loading exceptions
        Connection connection = connectionRepository.findById(seedIdentifiers.get(BUDDY_CHECK_TEST)).get();

        Map<String, String> jiraResponse = Map.of("key", "CTX-1000");
        stubFor(post(urlPathMatching("/issue")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(jiraResponse))));

        Map<String, String> manageResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageResponse))));

        stubFor(get(urlPathMatching("/manage/api/internal/metadata/oidc10_rp/null")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(Map.of("data", Map.of("entityid", "https://mock-rp"))))));
        stubForGetProvider(EntityType.saml20_idp, "7");
        Map<String, Object> postManageResponse = Map.of(
            "id", UUID.randomUUID().toString(),
            "version", 1,
            "data", Map.of(
                "eid", 9L,
                "state", State.prodaccepted.name(),
                "metaDataFields", Map.of("secret", "secret")));
        stubFor(post(urlPathMatching("/manage/api/internal/metadata")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(postManageResponse))));
        Map<String, Object> idp = super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForSaveIdentityProvider(idp);

        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        String jiraKey = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connection)
            .put("/api/v1/connections/update-request-production-status")
            .then()
            .statusCode(HttpStatus.CREATED.value())
            .extract()
            .path("jiraKey");

        Connection connectionFromDB = connectionRepository.findById(connection.getId()).get();
        assertEquals(State.prodaccepted, connectionFromDB.getState());
        assertEquals(ConnectionStatus.PENDING_PROD, connectionFromDB.getStatus());
        //The Jira key must survive a reload of the connection, so it is stored with the connection
        assertEquals(jiraKey, connectionFromDB.getTicketKey());
    }

    @SneakyThrows
    @Test
    void updateResourceServerSyncsAllowedResourceServersEvenWhenProductionReady() {
        //Regression test: for a production-ready (state=prodaccepted) resource server, #doUpdateConnection routes
        //through #productionReadyChangeRequests, which calls Connection#mergeMetaData - this rebuilds metaData
        //from Manage's current data and never repopulates "allowedResourceServers", so reading the submitted
        //customers from connection#getMetaData() *after* that call always returned an empty list. The fix captures
        //the submitted names right after Connection#merge(), before that happens.
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application buddyCheck = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();

        //See server/src/main/resources/manage/oauth20_rs.json - manageIdentifier "5" resolves to this entityid
        String resourceServerEntityId = "eduid.demo.eduid.nl";
        Connection resourceServer = new Connection("RS Test", buddyCheck, Map.of(
            "entityID", resourceServerEntityId,
            "scopes", List.of(Map.of("value", "openid", "label", "openid")),
            "secret", "secret"),
            EntityType.oauth20_rs);
        resourceServer.setManageIdentifier("5");
        resourceServer.setManageVersion(1);
        resourceServer.setState(State.prodaccepted);
        resourceServer.setStatus(ConnectionStatus.PROD_READY);
        resourceServer.setSecretSet(true);
        connectionRepository.save(resourceServer);

        //Only relying parties of the same organization may be synced
        registerRelyingParties(buddyCheck, "https://calendar", "https://cloud");

        //Ground truth in Manage (see oidc10_rp.json): "https://calendar" is already an allowed customer of this
        //resource server, "https://cloud" is not
        super.stubForGetProvider(resourceServer);
        super.stubForGetChangeRequests(List.of());
        Map<String, String> manageChangeRequestResponse = Map.of("id", "1");
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(manageChangeRequestResponse))));
        stubFor(post(urlPathMatching("/manage/api/internal/rawSearch/oidc10_rp")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(
                localManage.relyingPartiesByAllowedResourceServer(resourceServerEntityId)))));
        stubFor(post(urlPathMatching("/manage/api/internal/search/oidc10_rp")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(
                localManage.relyingPartiesByEntityID(List.of("https://calendar", "https://cloud"))))));
        stubFor(put(urlPathMatching("/manage/api/internal/metadata")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("{}")));

        //The admin picks "https://cloud" as the only customer, dropping "https://calendar"
        Map<String, Object> connectionData = objectMapper.convertValue(resourceServer, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", buddyCheck.getId()));
        ((Map<String, Object>) connectionData.get("metaData"))
            .put("allowedResourceServers", List.of(Map.of("name", "https://cloud")));

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .then()
            .statusCode(HttpStatus.CREATED.value());

        List<LoggedRequest> metaDataUpdates = findAll(putRequestedFor(urlPathMatching("/manage/api/internal/metadata")));
        Map<String, Map<String, Object>> updatedDataByEntityId = metaDataUpdates.stream()
            .map(request -> (Map<String, Object>) objectMapper.readValue(request.getBodyAsString(), new TypeReference<Map<String, Object>>() {
            }).get("data"))
            .collect(java.util.stream.Collectors.toMap(data -> (String) data.get("entityid"), data -> data));
        assertEquals(2, updatedDataByEntityId.size(), "Both the newly added and the removed customer must be synced to Manage");

        List<Map<String, String>> cloudAllowedResourceServers = (List<Map<String, String>>) updatedDataByEntityId
            .get("https://cloud").getOrDefault("allowedResourceServers", List.of());
        assertTrue(cloudAllowedResourceServers.stream().anyMatch(rs -> resourceServerEntityId.equals(rs.get("name"))),
            "The newly selected customer must be granted access to the resource server");

        List<Map<String, String>> calendarAllowedResourceServers = (List<Map<String, String>>) updatedDataByEntityId
            .get("https://calendar").getOrDefault("allowedResourceServers", List.of());
        assertTrue(calendarAllowedResourceServers.stream().noneMatch(rs -> resourceServerEntityId.equals(rs.get("name"))),
            "The deselected customer must have its access to the resource server revoked");
    }

    @SuppressWarnings("unchecked")
    @SneakyThrows
    @Test
    void findResourceServerPopulatesAllowedResourceServersFromManage() {
        //Regression test: a resource server's own metaData never stores its allowed customers directly in Manage -
        //the ground truth lives on each relying party's own allowedResourceServers - yet nothing re-derived this
        //for display, so the customers multi-select in the client appeared empty both right after saving and after
        //a hard refresh, even though Manage itself was updated correctly. This asserts both read paths the client
        //relies on (the single connection endpoint and the application endpoint used to render the Connections tab)
        //now populate metaData#allowedResourceServers from Manage.
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application buddyCheck = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();

        //See server/src/main/resources/manage/oauth20_rs.json - manageIdentifier "5" resolves to this entityid
        String resourceServerEntityId = "eduid.demo.eduid.nl";
        //Note the local metaData deliberately has no "allowedResourceServers" key - mirroring the persisted state
        //left behind by Connection#mergeMetaData, which never repopulates it
        Connection resourceServer = new Connection("RS Test", buddyCheck, Map.of(
            "entityID", resourceServerEntityId,
            "scopes", List.of(Map.of("value", "openid", "label", "openid")),
            "secret", "secret"),
            EntityType.oauth20_rs);
        resourceServer.setManageIdentifier("5");
        resourceServer.setManageVersion(1);
        resourceServer.setState(State.prodaccepted);
        resourceServer.setStatus(ConnectionStatus.PROD_READY);
        resourceServer.setSecretSet(true);
        connectionRepository.save(resourceServer);

        //Ground truth in Manage (see oidc10_rp.json): "https://calendar" is an allowed customer of this resource server
        super.stubForGetProvider(resourceServer);
        super.stubForGetChangeRequests(List.of());
        stubFor(post(urlPathMatching("/manage/api/internal/rawSearch/oidc10_rp")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(
                localManage.relyingPartiesByAllowedResourceServer(resourceServerEntityId)))));

        Map<String, Object> connectionFromFind = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .get("/api/v1/connections/{id}", resourceServer.getId())
            .as(new TypeRef<>() {
            });
        List<Map<String, String>> allowedResourceServersFromFind = (List<Map<String, String>>)
            ((Map<String, Object>) connectionFromFind.get("metaData")).get("allowedResourceServers");
        assertNotNull(allowedResourceServersFromFind, "GET /connections/{id} must populate allowedResourceServers from Manage");
        assertTrue(allowedResourceServersFromFind.stream().anyMatch(rs -> "https://calendar".equals(rs.get("name"))));

        //The existing BUDDY_CHECK_PROD connection is also fetched as part of the application - it needs its own provider stub
        super.stubForGetProvider(EntityType.oidc10_rp, MANAGE_IDENTIFIER, "5");
        //The unchanged-version sync now promotes this PENDING_PROD connection to PROD_READY, which resolves eduID change requests
        super.stubForIdentityProviderByEntityId("http://mock-idp");
        super.stubForGetChangeRequests(List.of());

        Map<String, Object> application = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .get("/api/v1/applications/{id}", buddyCheck.getId())
            .as(new TypeRef<>() {
            });
        List<Map<String, Object>> connections = (List<Map<String, Object>>) application.get("connections");
        Map<String, Object> resourceServerFromApplication = connections.stream()
            .filter(connection -> resourceServer.getId().equals(((Number) connection.get("id")).longValue()))
            .findFirst()
            .orElseThrow();
        List<Map<String, String>> allowedResourceServersFromApplication = (List<Map<String, String>>)
            ((Map<String, Object>) resourceServerFromApplication.get("metaData")).get("allowedResourceServers");
        assertNotNull(allowedResourceServersFromApplication,
            "GET /applications/{id} (used to render the Connections tab) must populate allowedResourceServers from Manage");
        assertTrue(allowedResourceServersFromApplication.stream().anyMatch(rs -> "https://calendar".equals(rs.get("name"))));
    }

    @Test
    void identityProvidersByAllowedConnections() throws JacksonException {
        AccessCookieFilter accessCookieFilter = mockLoginFlow(SUPER_SUB);
        Long connectionId = seedIdentifiers.get(BUDDY_CHECK_PROD);

        List<Connection> connections = List.of(
            connection(EntityType.saml20_sp, "4"),
            connection(EntityType.oidc10_rp, "5")
        );
        List<Map<String, Object>> identityProviders = localManage.identityProvidersByAllowedConnections(connections);
        String body = objectMapper.writeValueAsString(identityProviders);
        stubFor(post(urlEqualTo("/manage/api/internal/delete-consequences")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(body)));

        List<Map<String, Object>> providers = given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .pathParam("connectionId", connectionId)
            .get("/api/v1/connections/identity-providers-allowed-connections/{connectionId}")
            .as(new TypeRef<>() {
            });

        assertEquals(2, providers.size());
    }

    private void registerRelyingParties(Application application, String... entityIds) {
        List<Map<String, Object>> providers = localManage.relyingPartiesByEntityID(List.of(entityIds));
        providers.forEach(provider -> {
            Connection rp = new Connection((String) ((Map<String, Object>) ((Map<String, Object>) provider.get("data"))
                .get("metaDataFields")).getOrDefault("name:en", "rp"), application, Map.of(), EntityType.oidc10_rp);
            rp.setManageIdentifier((String) provider.get("id"));
            rp.setManageVersion(1);
            connectionRepository.save(rp);
        });
    }

    @SneakyThrows
    @Test
    void updateResourceServerDoesNotSyncRelyingPartiesOfOtherOrganizations() {
        //Security regression: the relying parties come from the (client supplied) allowedResourceServers and are
        //looked up in Manage by entityID, which must not allow modifying relying parties of other organizations
        AccessCookieFilter accessCookieFilter = mockLoginFlow(MANAGE_SUB);
        Application buddyCheck = applicationRepository.findById(seedIdentifiers.get(BUDDY_CHECK)).get();
        String resourceServerEntityId = "eduid.demo.eduid.nl";
        Connection resourceServer = new Connection("RS Test", buddyCheck, Map.of(
            "entityID", resourceServerEntityId,
            "scopes", List.of(Map.of("value", "openid", "label", "openid")),
            "secret", "secret"),
            EntityType.oauth20_rs);
        resourceServer.setManageIdentifier("5");
        resourceServer.setManageVersion(1);
        resourceServer.setState(State.prodaccepted);
        resourceServer.setStatus(ConnectionStatus.PROD_READY);
        resourceServer.setSecretSet(true);
        connectionRepository.save(resourceServer);
        //No Connection for "https://calendar" and "https://cloud" in this organization (or any organization)

        super.stubForGetProvider(resourceServer);
        super.stubForGetChangeRequests(List.of());
        stubFor(post(urlPathMatching("/manage/api/internal/change-requests")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(Map.of("id", "1")))));
        stubFor(post(urlPathMatching("/manage/api/internal/rawSearch/oidc10_rp")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(
                localManage.relyingPartiesByAllowedResourceServer(resourceServerEntityId)))));
        stubFor(post(urlPathMatching("/manage/api/internal/search/oidc10_rp")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(
                localManage.relyingPartiesByEntityID(List.of("https://calendar", "https://cloud"))))));
        stubFor(put(urlPathMatching("/manage/api/internal/metadata")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("{}")));

        Map<String, Object> connectionData = objectMapper.convertValue(resourceServer, new TypeReference<>() {
        });
        connectionData.put("application", Map.of("id", buddyCheck.getId()));
        ((Map<String, Object>) connectionData.get("metaData"))
            .put("allowedResourceServers", List.of(Map.of("name", "https://cloud")));

        given()
            .when()
            .filter(accessCookieFilter.cookieFilter())
            .header(csrfHeader(accessCookieFilter))
            .accept(ContentType.JSON)
            .contentType(ContentType.JSON)
            .body(connectionData)
            .put("/api/v1/connections")
            .then()
            .statusCode(HttpStatus.CREATED.value());

        assertTrue(findAll(putRequestedFor(urlPathMatching("/manage/api/internal/metadata"))).isEmpty(),
            "Relying parties that do not belong to the organization must not be changed in Manage");
    }

}
