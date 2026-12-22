package access.jira;

import access.AbstractMailTest;
import access.exception.JiraUnavailableException;
import access.model.EntityType;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.client.HttpClientErrorException;

import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "oidcng.introspect-url=http://localhost:8081/introspect",
                "spring.security.oauth2.client.provider.oidcng.authorization-uri=http://localhost:8081/authorization",
                "spring.security.oauth2.client.provider.oidcng.token-uri=http://localhost:8081/token",
                "spring.security.oauth2.client.provider.oidcng.user-info-uri=http://localhost:8081/user-info",
                "spring.security.oauth2.client.provider.oidcng.jwk-set-uri=http://localhost:8081/jwk-set",
                "manage.enabled=false",
                "jira.enabled=true",
                "jira.base-url=http://localhost:8081"
        })
class JiraClientTest extends AbstractMailTest {

    @Autowired
    private JiraClient jiraClient;

    @SneakyThrows
    @Test
    void create() {
        Map<String, String> response = Map.of("key", "CTX-1000");
        stubFor(post(urlPathMatching("/issue")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(response))));

        JiraClient.JiraCreateResult result = jiraClient.create(new JiraIssue(
                "serviceProviderEntityID",
                "identityProviderEntityID",
                "description",
                "summary",
                EntityType.saml20_sp,
                "mail@to.org",
                null,
                null), false);
        assertEquals("CTX-1000", result.key());
        assertEquals("CTX-1000", result.keyOrPlaceholder());
    }

    @SneakyThrows
    @Test
    void createQTC() {
        Map<String, String> response = Map.of("key", "QTC-1000");
        stubFor(post(urlPathMatching("/issue")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(objectMapper.writeValueAsString(response))));

        JiraClient.JiraCreateResult result = jiraClient.create(new JiraIssue(
            null,
            null,
            "description",
            "summary",
            null,
            "mail@to.org",
            null,
            null), true);
        assertEquals("QTC-1000", result.key());
        assertEquals("QTC-1000", result.keyOrPlaceholder());
    }
    @SneakyThrows
    @Test
    void createWithManageIdentifierAddsAccessCatalogusAppURL() {
        Map<String, String> response = Map.of("key", "CTX-1000");
        stubFor(post(urlPathMatching("/issue")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(response))));

        jiraClient.create(new JiraIssue(
                "serviceProviderEntityID",
                "identityProviderEntityID",
                "description",
                "summary",
                EntityType.saml20_sp,
                "mail@to.org",
                "manage-identifier-123",
                null), false);

        verify(postRequestedFor(urlPathMatching("/issue"))
                .withRequestBody(matchingJsonPath("$.fields.customfield_13804",
                        equalTo("http://localhost:3002/application-detail/saml20_sp/manage-identifier-123"))));
        verify(postRequestedFor(urlPathMatching("/issue"))
                .withRequestBody(notMatching(".*customfield_19100.*")));
    }

    @SneakyThrows
    @Test
    void createSendsTicketType() {
        stubFor(post(urlPathMatching("/issue")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(objectMapper.writeValueAsString(Map.of("key", "CTX-1000")))));

        jiraClient.create(new JiraIssue(
                "serviceProviderEntityID",
                "identityProviderEntityID",
                "description",
                "summary",
                EntityType.saml20_sp,
                "mail@to.org",
                null,
                JiraTicketType.CHANGE_REQUEST), false);

        verify(postRequestedFor(urlPathMatching("/issue"))
                .withRequestBody(matchingJsonPath("$.fields.issuetype.id", equalTo("11300")))
                .withRequestBody(matchingJsonPath("$.fields.customfield_19100", equalTo("SAD ChangeRequest"))));
    }

    @Test
    void comment() {
        String jiraKey = "CTX-1000";
        stubFor(post(urlPathMatching("/issue/" + jiraKey + "/comment")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withStatus(200)
                .withBody("{\"body\":\"Comment\"}")));

        jiraClient.comment(jiraKey, "Comment");
    }

    @SneakyThrows
    @Test
    void createSendsErrorMail() {
        stubFor(post(urlPathMatching("/issue")).willReturn(aResponse()
                .withStatus(400)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"errorMessages\":[\"Invalid field\"]}")));

        //create() no longer throws directly - a Jira outage must not abort the caller before it can persist the
        //change request/entity the ticket was meant to accompany - it returns the failure as a value instead
        JiraClient.JiraCreateResult result = jiraClient.create(new JiraIssue(
                "serviceProviderEntityID",
                "identityProviderEntityID",
                "description",
                "summary",
                EntityType.saml20_sp,
                "mail@to.org",
                null,
                null),false);

        assertTrue(result.error() instanceof HttpClientErrorException);
        assertEquals("JIRA-DOWN", result.keyOrPlaceholder());
        //...and only throws once the caller explicitly asks it to, after that persist has happened
        JiraUnavailableException thrown = assertThrows(JiraUnavailableException.class, result::throwIfFailed);
        assertEquals(result.error(), thrown.getCause());

        var mail = mailMessage();
        assertTrue(mail.getHtmlContent().contains("create"));
        assertTrue(mail.getHtmlContent().contains("Invalid field"));
    }

    @Test
    void commentSendsErrorMail() {
        String jiraKey = "CTX-1000";
        stubFor(post(urlPathMatching("/issue/" + jiraKey + "/comment")).willReturn(aResponse()
                .withStatus(400)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"errorMessages\":[\"Comment error\"]}")));

        assertThrows(HttpClientErrorException.class, () -> jiraClient.comment(jiraKey, "Comment"));

        var mail = mailMessage();
        assertTrue(mail.getHtmlContent().contains("comment"));
        assertTrue(mail.getHtmlContent().contains("Comment error"));
    }
}
