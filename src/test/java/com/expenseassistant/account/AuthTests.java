package com.expenseassistant.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.expenseassistant.TestcontainersConfiguration;
import com.expenseassistant.dev.DevMailbox;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Uses real HTTP with cookies, like a browser. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthTests {

    private static final String PASSWORD = "correct horse";

    @LocalServerPort
    private int port;
    @Autowired
    private DevMailbox mailbox;
    @Autowired
    private JdbcClient jdbcClient;

    private Browser browser;
    private String email;

    @BeforeEach
    void setUp() throws Exception {
        browser = new Browser();
        email = UUID.randomUUID() + "@example.com";
    }

    @Test
    void registersVerifiesAndSignsIn() throws Exception {
        assertThat(browser.post("/api/auth/register", credentials(PASSWORD)).statusCode()).isEqualTo(202);
        HttpResponse<String> early = browser.post("/api/auth/login", credentials(PASSWORD));
        assertThat(early.statusCode()).isEqualTo(403);
        assertThat(early.body()).contains("EMAIL_NOT_VERIFIED");

        String token = "{\"token\": \"" + tokenFromMail(1) + "\"}";
        assertThat(browser.post("/api/auth/verify-email", token).statusCode()).isEqualTo(204);
        assertThat(browser.post("/api/auth/verify-email", token).body()).contains("TOKEN_INVALID");

        String anonymousSession = browser.cookie("SESSION");
        HttpResponse<String> login = browser.post("/api/auth/login", credentials(PASSWORD));
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.body()).contains(email, "\"role\":\"USER\"").doesNotContain("password");
        assertThat(browser.cookie("SESSION")).isNotNull().isNotEqualTo(anonymousSession);
        assertThat(browser.get("/api/me").statusCode()).isEqualTo(200);
        assertThat(browser.get("/api/categories").body()).contains("Ăn uống");
    }

    @Test
    void signedOutSessionIsRejected() throws Exception {
        registerAndVerify();
        browser.post("/api/auth/login", credentials(PASSWORD));
        String session = browser.cookie("SESSION");
        assertThat(browser.post("/api/auth/logout", "").statusCode()).isEqualTo(204);

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/api/categories")).header("Cookie", "SESSION=" + session).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("UNAUTHENTICATED");
    }

    @Test
    void rejectsRequestWithoutCsrfHeader() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/api/auth/register"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(credentials(PASSWORD))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567", "", "1234567890123456789012345678901234567890123456789012345678901234567890123"})
    void rejectsBadPassword(String password) throws Exception {
        HttpResponse<String> response = browser.post("/api/auth/register", credentials(password));
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("VALIDATION", "\"field\":\"password\"");
    }

    @Test
    void locksAfterFiveWrongPasswordsAlsoForUnknownEmail() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(browser.post("/api/auth/login", credentials("wrong password")).statusCode()).isEqualTo(401);
        }
        HttpResponse<String> locked = browser.post("/api/auth/login", credentials("wrong password"));
        assertThat(locked.statusCode()).isEqualTo(423);
        assertThat(locked.body()).contains("ACCOUNT_LOCKED", "retryAfterSeconds");

        jdbcClient.sql("UPDATE login_attempts SET locked_until = now() WHERE email = :email")
                .param("email", email).update();
        assertThat(browser.post("/api/auth/login", credentials("wrong password")).statusCode()).isEqualTo(401);
        assertThat(browser.post("/api/auth/login", credentials("wrong password")).statusCode()).isEqualTo(401);
    }

    @Test
    void lockAlsoRefusesTheRightPassword() throws Exception {
        registerAndVerify();
        for (int i = 0; i < 5; i++) {
            browser.post("/api/auth/login", credentials("wrong password"));
        }
        assertThat(browser.post("/api/auth/login", credentials(PASSWORD)).statusCode()).isEqualTo(423);
    }

    @Test
    void doesNotTellThatAnEmailIsRegistered() throws Exception {
        registerAndVerify();
        HttpResponse<String> again = browser.post("/api/auth/register", credentials("another password"));
        assertThat(again.statusCode()).isEqualTo(202);
        await().atMost(Duration.ofSeconds(5)).until(() -> mailsTo(email) == 2);
        assertThat(mailbox.list().getFirst().text()).contains("đã có tài khoản").doesNotContain("token=");
        assertThat(browser.post("/api/auth/login", credentials(PASSWORD)).statusCode()).isEqualTo(200);
    }

    @Test
    void resetsPasswordOnceAndSignsOutEverywhere() throws Exception {
        registerAndVerify();
        browser.post("/api/auth/login", credentials(PASSWORD));
        Browser second = new Browser();
        assertThat(second.post("/api/auth/forgot-password", "{\"email\": \"" + email + "\"}").statusCode())
                .isEqualTo(202);
        String reset = "{\"token\": \"" + tokenFromMail(2) + "\", \"newPassword\": \"brand new password\"}";
        assertThat(second.post("/api/auth/reset-password", reset).statusCode()).isEqualTo(204);
        assertThat(second.post("/api/auth/reset-password", reset).body()).contains("TOKEN_INVALID");

        assertThat(browser.get("/api/me").statusCode()).isEqualTo(401);
        assertThat(second.post("/api/auth/login", credentials(PASSWORD)).statusCode()).isEqualTo(401);
        assertThat(second.post("/api/auth/login", credentials("brand new password")).statusCode()).isEqualTo(200);
    }

    @Test
    void expiredResetLinkIsRejected() throws Exception {
        registerAndVerify();
        browser.post("/api/auth/forgot-password", "{\"email\": \"" + email + "\"}");
        String token = tokenFromMail(2);
        jdbcClient.sql("UPDATE account_tokens SET expires_at = now() WHERE purpose = 'RESET_PASSWORD'").update();
        assertThat(browser.post("/api/auth/reset-password",
                "{\"token\": \"" + token + "\", \"newPassword\": \"brand new password\"}").statusCode()).isEqualTo(400);
    }

    @Test
    void userCannotOpenAdminPages() throws Exception {
        registerAndVerify();
        browser.post("/api/auth/login", credentials(PASSWORD));
        assertThat(browser.get("/api/admin/overview").statusCode()).isEqualTo(403);
    }

    private void registerAndVerify() throws Exception {
        browser.post("/api/auth/register", credentials(PASSWORD));
        browser.post("/api/auth/verify-email", "{\"token\": \"" + tokenFromMail(1) + "\"}");
    }

    private String credentials(String password) {
        return "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}";
    }

    private String tokenFromMail(int expectedMails) {
        await().atMost(Duration.ofSeconds(5)).until(() -> mailsTo(email) == expectedMails);
        String text = mailbox.list().stream().filter(mail -> mail.to().equals(email)).findFirst().orElseThrow().text();
        var matcher = Pattern.compile("token=(\\S+)").matcher(text);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private long mailsTo(String address) {
        return mailbox.list().stream().filter(mail -> mail.to().equals(address)).count();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private class Browser {

        private final CookieManager cookies = new CookieManager();
        private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

        private Browser() throws Exception {
            assertThat(get("/api/auth/csrf").statusCode()).isEqualTo(204);
            assertThat(cookie("XSRF-TOKEN")).isNotBlank();
        }

        private HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(uri(path)).build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> post(String path, String json) throws Exception {
            return client.send(HttpRequest.newBuilder(uri(path))
                    .header("Content-Type", "application/json")
                    .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"))
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        }

        private String cookie(String name) {
            return cookies.getCookieStore().getCookies().stream()
                    .filter(cookie -> cookie.getName().equals(name))
                    .map(HttpCookie::getValue).findFirst().orElse(null);
        }
    }
}
