package access.api;

import access.AbstractTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

import static io.restassured.RestAssured.given;

@TestPropertySource(properties = "config.demo_login_only=true")
class DemoLoginOnlyTest extends AbstractTest {

    @Test
    void loginStartIsRejected() {
        given()
                .redirects().follow(false)
                .when()
                .get("/oauth2/authorization/oidcng")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void loginCallbackIsRejected() {
        given()
                .redirects().follow(false)
                .when()
                .get("/login/oauth2/code/oidcng?code=abc&state=xyz")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

}
