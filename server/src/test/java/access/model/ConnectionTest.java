package access.model;

import tools.jackson.databind.ObjectMapper;

import lombok.SneakyThrows;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionTest {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private Connection connection;

    @BeforeEach
    void setUp() {
        connection = new Connection();
    }

    @Test
    void isValid() {
        Connection connection = new Connection();
        assertFalse(connection.isValid());

        connection.setName("name");
        assertFalse(connection.isValid());

        //Need mutability
        HashMap<String, Object> metaData = new HashMap<>();
        metaData.put("entityID", "http://mock-rp");
        connection.setMetaData(metaData);
        assertFalse(connection.isValid());

        metaData.put("redirectUrls", List.of("http://redirect.org"));
        assertFalse(connection.isValid());

        metaData.put("grantTypes", List.of(GrantType.AUTHORIZATION_CODE));
        assertTrue(connection.isValid());

        connection.setProtocol(EntityType.saml20_sp);
        assertFalse(connection.isValid());

        metaData.put("acsLocations", List.of("http://accs.org"));
        assertTrue(connection.isValid());
    }

    @SneakyThrows
    @Test
    @SuppressWarnings("unchecked")
    void convertChangeRequests() {
        String json = IOUtils.toString(new ClassPathResource("/manage/change_request_large.json").getInputStream(), Charset.defaultCharset());
        Map<String,Object> manageChangeRequest = objectMapper.readValue(json, Map.class);
        Connection connection = new Connection();
        connection.convertChangeRequests(List.of(manageChangeRequest));
        Map<String, Object> changeRequest = connection.getChangeRequests().getFirst();

        json = IOUtils.toString(new ClassPathResource("/manage/converted_change_request.json").getInputStream(), Charset.defaultCharset());
        Map<String,Object> convertedChangeRequest = objectMapper.readValue(json, Map.class);
        //In case of failures, investigate and if needed, update converted_change_request.json
        //System.out.println(objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(changeRequest));

        assertEquals(changeRequest, convertedChangeRequest);
    }

    @Test
    void isProductionRequestTrueWhenPathUpdatesStateIsProdAccepted() {
        Map<String, Object> changeRequest = Map.of("pathUpdates", Map.of("state", State.prodaccepted.name()));

        assertTrue(connection.isProductionRequest(changeRequest));
    }

    @Test
    void isProductionRequestFalseWhenPathUpdatesStateIsNotProdAccepted() {
        Map<String, Object> changeRequest = Map.of("pathUpdates", Map.of("state", State.testaccepted.name()));

        assertFalse(connection.isProductionRequest(changeRequest));
    }

    @Test
    void isProductionRequestFalseWhenPathUpdatesHasNoState() {
        Map<String, Object> changeRequest = Map.of("pathUpdates", Map.of("metaDataFields.redirectUrls", List.of("https://red.com")));

        assertFalse(connection.isProductionRequest(changeRequest));
    }

    @Test
    void isProductionRequestFalseWhenPathUpdatesIsMissing() {
        Map<String, Object> changeRequest = Map.of("note", "no pathUpdates here");

        assertFalse(connection.isProductionRequest(changeRequest));
    }

    @SneakyThrows
    @Test
    @SuppressWarnings("unchecked")
    void convertChangeRequestsFiltersOutProductionRequests() {
        String json = IOUtils.toString(new ClassPathResource("/manage/change_request_large.json").getInputStream(), Charset.defaultCharset());
        Map<String, Object> regularChangeRequest = objectMapper.readValue(json, Map.class);
        Map<String, Object> productionChangeRequest = new HashMap<>(regularChangeRequest);
        productionChangeRequest.put("pathUpdates", Map.of("state", State.prodaccepted.name()));

        Connection connection = new Connection();
        connection.convertChangeRequests(List.of(regularChangeRequest, productionChangeRequest));

        assertEquals(1, connection.getChangeRequests().size());
    }
    // --- complete() ---

    @Test
    void mergeMetaDataDemotesProdReadyWhenManageStateIsTestAccepted() {
        Map<String, Object> provider = new HashMap<>();
        provider.put("id", "1");
        provider.put("version", 2);
        provider.put("type", "saml20_sp");
        provider.put("data", new HashMap<>(Map.of("eid", 1, "entityid", "https://sp", "state", "testaccepted",
            "metaDataFields", new HashMap<String, Object>())));
        Connection connection = new Connection();
        connection.setStatus(ConnectionStatus.PROD_READY);
        connection.setState(State.prodaccepted);
        assertTrue(connection.mergeMetaData(provider, false));
        assertEquals(ConnectionStatus.COMPLETE, connection.getStatus());
        assertEquals(State.testaccepted, connection.getState());
    }

    @Test
    void mergeMetaDataSyncsStateWhenManageVersionIsUnchanged() {
        Map<String, Object> provider = new HashMap<>();
        provider.put("id", "1");
        provider.put("version", 2);
        provider.put("type", "saml20_sp");
        provider.put("data", new HashMap<>(Map.of("eid", 1, "entityid", "https://sp", "state", "testaccepted",
            "metaDataFields", new HashMap<String, Object>())));
        Connection connection = new Connection();
        connection.setManageVersion(2);
        connection.setStatus(ConnectionStatus.PROD_READY);
        connection.setState(State.prodaccepted);
        assertTrue(connection.mergeMetaData(provider, false));
        assertEquals(ConnectionStatus.COMPLETE, connection.getStatus());
        assertEquals(State.testaccepted, connection.getState());
        assertFalse(connection.mergeMetaData(provider, false));
    }

    @Test
    void testCompleteOneSection() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );

        assertTrue(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL));
    }

    @Test
    void testCompleteMultipleSections() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION)
        );

        assertTrue(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL));
        assertTrue(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION));
        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TEST_CONNECTION));
    }

    @Test
    void testCompleteAlreadyCompletedSectionIsIdempotent() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );

        assertEquals(ConnectionSectionFlags.TECHNICAL.getValue(), connection.getSectionsComplete());
    }

    // --- uncomplete() ---

    @Test
    void testUncompleteOneSection() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.uncomplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );

        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL));
    }

    @Test
    void testUncompleteOneSectionLeavesOthersIntact() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.uncomplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );

        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL));
        assertTrue(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION));
    }

    @Test
    void testUncompleteAlreadyIncompleteSectionIsIdempotent() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.uncomplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );

        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL));
        assertEquals(0, connection.getSectionsComplete());
    }

    // --- isComplete() ---

    @Test
    void testIsCompleteReturnsFalseOnEmptyFlags() {
        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL));
        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION));
        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TEST_CONNECTION));
    }

    @Test
    void testIsCompleteDoesNotCrossContaminate() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );

        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION));
        assertFalse(ConnectionSectionFlags.isComplete(connection.getSectionsComplete(), ConnectionSectionFlags.TEST_CONNECTION));
    }

    // --- allComplete() ---

    @Test
    void testAllCompleteReturnsFalseWhenEmpty() {
        assertFalse(ConnectionSectionFlags.allComplete(connection.getSectionsComplete()));
    }

    @Test
    void testAllCompleteReturnsFalseWhenPartial() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION)
        );

        assertFalse(ConnectionSectionFlags.allComplete(connection.getSectionsComplete()));
    }

    @Test
    void testAllCompleteReturnsTrueWhenAllSet() {
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TECHNICAL)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.INFORMATION)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.TEST_CONNECTION)
        );
        connection.setSectionsComplete(
                ConnectionSectionFlags.complete(connection.getSectionsComplete(), ConnectionSectionFlags.PUBLISH)
        );

        assertTrue(ConnectionSectionFlags.allComplete(connection.getSectionsComplete()));
    }}