package com.queueless.auth;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.queueless.support.Browser;
import com.queueless.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuthFlowIT extends IntegrationTest {

    private static String credentials(String email, String password) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }

    private static String registration(String email) {
        return "{\"email\":\"%s\",\"fullName\":\"Asha Rao\",\"password\":\"%s\"}".formatted(email, PASSWORD);
    }

    @Test
    void registrationSignsInWithoutGivingAnyRole() throws Exception {
        Browser browser = newBrowser();
        browser.post("/api/v1/auth/register", registration("  " + uniqueEmail().toUpperCase())).expectStatus(400);
        String email = uniqueEmail();
        browser.post("/api/v1/auth/register", registration(email.toUpperCase())).expectStatus(201);

        var me = browser.get("/api/v1/me").expectStatus(200);
        assertThat(me.<String>json("$.email")).isEqualTo(email);
        assertThat(me.<List<?>>json("$.contexts")).isEmpty();
        assertThat(me.<List<?>>json("$.permissions")).isEmpty();
        browser.get("/api/v1/branches").expectProblem(403, "ACCESS_DENIED");
    }

    @Test
    void parallelRegistrationsWithOneEmailCreateOneAccount() throws Exception {
        String email = uniqueEmail();
        List<Integer> statuses = inParallel(4, () -> newBrowser()
                .post("/api/v1/auth/register", registration(email)).response().getStatus());
        assertThat(statuses).containsOnlyOnce(201).filteredOn(status -> status == 409).hasSize(3);
    }

    @Test
    void sessionCookiesAreOutOfReachOfScriptsAndPlainHttp() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = newBrowser();
        var login = browser.post("/api/v1/auth/login", credentials(email, PASSWORD)).expectStatus(204);
        List<String> headers = login.response().getHeaders("Set-Cookie").stream()
                .filter(header -> header.startsWith("ql_")).toList();
        assertThat(headers).hasSize(2).allSatisfy(header ->
                assertThat(header).contains("HttpOnly").contains("Secure").contains("SameSite=Lax"));
        assertThat(login.response().getContentAsString()).isEmpty();
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSame() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        var wrong = newBrowser().post("/api/v1/auth/login", credentials(email, "not the password"));
        var unknown = newBrowser().post("/api/v1/auth/login", credentials(uniqueEmail(), "not the password"));
        wrong.expectProblem(401, "INVALID_CREDENTIALS");
        unknown.expectProblem(401, "INVALID_CREDENTIALS");
        assertThat(wrong.<String>json("$.detail")).isEqualTo(unknown.<String>json("$.detail"));
    }

    @Test
    void accountLocksInPostgresEvenWhenRedisForgetsTheAttempts() throws Exception {
        String email = uniqueEmail();
        UUID user = createUser(email);
        for (int i = 0; i < 5; i++) {
            newBrowser().post("/api/v1/auth/login", credentials(email, "wrong password")).expectStatus(401);
            redis.delete(redis.keys("rate:*"));
        }
        newBrowser().post("/api/v1/auth/login", credentials(email, PASSWORD)).expectProblem(429, "TOO_MANY_ATTEMPTS");

        ownerDb.sql("UPDATE app_user SET locked_until = now() - interval '1 second' WHERE id = ?").param(user).update();
        signedInAs(email);
        assertThat(ownerDb.sql("SELECT failed_attempts FROM app_user WHERE id = ?").param(user)
                .query(Integer.class).single()).isZero();
    }

    @Test
    void repeatedGuessesAreRefusedForUnknownEmailsToo() throws Exception {
        String email = uniqueEmail();
        for (int i = 0; i < 5; i++) {
            newBrowser().post("/api/v1/auth/login", credentials(email, "wrong password")).expectStatus(401);
        }
        newBrowser().post("/api/v1/auth/login", credentials(email, "wrong password"))
                .expectProblem(429, "TOO_MANY_ATTEMPTS");
    }

    @Test
    void successfulSignInsDoNotUseUpTheSharedAddressLimit() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        for (int i = 0; i < 22; i++) {
            signedInAs(email);
        }
    }

    @Test
    void changesNeedTheCsrfToken() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        newBrowser().postWithoutCsrf("/api/v1/auth/login", credentials(email, PASSWORD))
                .expectProblem(403, "CSRF_REJECTED");
        // The case that matters most: a cross-site request arrives with a valid session cookie.
        signedInAs(email).postWithoutCsrf("/api/v1/me/context", "{\"assignmentId\":\"%s\"}".formatted(UUID.randomUUID()))
                .expectProblem(403, "CSRF_REJECTED");
    }

    @Test
    void signOutEndsTheAccessTokenAtOnce() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = signedInAs(email);
        String stolenAccess = browser.cookie("ql_access");
        String stolenRefresh = browser.cookie("ql_refresh");
        browser.post("/api/v1/auth/logout", null).expectStatus(204);
        assertThat(browser.cookie("ql_access")).isNull();

        Browser thief = newBrowser();
        thief.setCookie("ql_access", stolenAccess);
        thief.setCookie("ql_refresh", stolenRefresh);
        thief.get("/api/v1/me").expectProblem(401, "NOT_AUTHENTICATED");
        thief.post("/api/v1/auth/refresh", null).expectProblem(401, "SESSION_EXPIRED");
    }

    @Test
    void refreshRotatesTheToken() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = signedInAs(email);
        String first = browser.cookie("ql_refresh");
        browser.post("/api/v1/auth/refresh", null).expectStatus(204);
        assertThat(browser.cookie("ql_refresh")).isNotEqualTo(first);
        browser.get("/api/v1/me").expectStatus(200);
    }

    @Test
    void twoTabsMayRefreshTogether() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = signedInAs(email);
        String shared = browser.cookie("ql_refresh");
        List<Integer> statuses = inParallel(4, () -> {
            Browser tab = newBrowser();
            tab.setCookie("ql_refresh", shared);
            return tab.post("/api/v1/auth/refresh", null).response().getStatus();
        });
        assertThat(statuses).containsOnly(204);
    }

    @Test
    void replayingAnOldRefreshTokenEndsTheWholeSession() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser owner = signedInAs(email);
        String old = owner.cookie("ql_refresh");
        owner.post("/api/v1/auth/refresh", null).expectStatus(204);
        ownerDb.sql("UPDATE refresh_token SET used_at = used_at - interval '11 seconds' WHERE used_at IS NOT NULL")
                .update();

        Browser thief = newBrowser();
        thief.setCookie("ql_refresh", old);
        thief.post("/api/v1/auth/refresh", null).expectProblem(401, "SESSION_EXPIRED");
        owner.get("/api/v1/me").expectStatus(401);
        owner.post("/api/v1/auth/refresh", null).expectStatus(401);
    }

    @Test
    void forgedAndExpiredTokensAreIgnored() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = signedInAs(email);
        String[] parts = browser.cookie("ql_access").split("\\.");
        String unsignedHeader = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes());
        for (String forged : List.of("junk", unsignedHeader + "." + parts[1] + ".",
                parts[0] + "." + parts[1] + ".AAAA")) {
            browser.setCookie("ql_access", forged);
            browser.get("/api/v1/me").expectProblem(401, "NOT_AUTHENTICATED");
        }
    }

    @Test
    void disablingAnAccountEndsItsSessions() throws Exception {
        String email = uniqueEmail();
        UUID user = createUser(email);
        Browser browser = signedInAs(email);
        ownerDb.sql("UPDATE app_user SET status = 'DISABLED' WHERE id = ?").param(user).update();
        browser.get("/api/v1/me").expectStatus(401);
        browser.post("/api/v1/auth/refresh", null).expectStatus(401);
        newBrowser().post("/api/v1/auth/login", credentials(email, PASSWORD)).expectProblem(401, "INVALID_CREDENTIALS");
    }

    @Test
    void passwordResetWorksOnceAndSignsOutEverywhere() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser elsewhere = signedInAs(email);
        newBrowser().post("/api/v1/auth/password/forgot", "{\"email\":\"%s\"}".formatted(email)).expectStatus(202);
        String token = resetTokenSentTo(email);
        String body = "{\"token\":\"%s\",\"password\":\"a brand new password\"}".formatted(token);

        List<Integer> statuses = inParallel(3, () -> newBrowser()
                .post("/api/v1/auth/password/reset", body).response().getStatus());
        assertThat(statuses).containsOnlyOnce(204).filteredOn(status -> status == 422).hasSize(2);

        elsewhere.get("/api/v1/me").expectStatus(401);
        newBrowser().post("/api/v1/auth/login", credentials(email, PASSWORD)).expectStatus(401);
        newBrowser().post("/api/v1/auth/login", credentials(email, "a brand new password")).expectStatus(204);
    }

    @Test
    void forgotPasswordDoesNotRevealWhetherAnAccountExists() throws Exception {
        String email = uniqueEmail();
        var result = newBrowser().post("/api/v1/auth/password/forgot", "{\"email\":\"%s\"}".formatted(email));
        result.expectStatus(202);
        assertThat(result.response().getContentAsString()).isEmpty();
        assertThat(ownerDb.sql("SELECT count(*) FROM password_reset_token t JOIN app_user u ON u.id = t.user_id WHERE u.email = ?")
                .param(email).query(Long.class).single()).isZero();
    }

    @Test
    void personWithTwoHospitalsSwitchesBetweenThem() throws Exception {
        String email = uniqueEmail();
        UUID user = createUser(email);
        UUID first = createOrganization("First Hospital");
        UUID second = createOrganization("Second Hospital");
        UUID firstBranch = createBranch(first, "ONE");
        createBranch(second, "TWO");
        assignRole(user, "BRANCH_MANAGER", first, firstBranch);
        UUID secondRole = assignRole(user, "HOSPITAL_ADMIN", second, null);

        Browser browser = signedInAs(email);
        var me = browser.get("/api/v1/me").expectStatus(200);
        assertThat(me.<List<String>>json("$.contexts[*].organizationName"))
                .containsExactly("First Hospital", "Second Hospital");
        assertThat(me.<String>json("$.contexts[0].branchName")).isEqualTo("Branch ONE");
        assertThat(browser.get("/api/v1/branches").<List<String>>json("$[*].code")).containsExactly("ONE");

        browser.post("/api/v1/me/context", "{\"assignmentId\":\"%s\"}".formatted(secondRole)).expectStatus(204);
        assertThat(browser.get("/api/v1/branches").<List<String>>json("$[*].code")).containsExactly("TWO");
        browser.post("/api/v1/auth/refresh", null).expectStatus(204);
        assertThat(browser.get("/api/v1/me").<String>json("$.activeAssignmentId")).isEqualTo(secondRole.toString());
    }

    @Test
    void nobodyCanSwitchIntoSomeoneElsesRole() throws Exception {
        UUID organization = createOrganization("Private Hospital");
        UUID theirs = assignRole(createUser(uniqueEmail()), "HOSPITAL_ADMIN", organization, null);
        String email = uniqueEmail();
        createUser(email);
        signedInAs(email).post("/api/v1/me/context", "{\"assignmentId\":\"%s\"}".formatted(theirs))
                .expectProblem(404, "NOT_FOUND");
    }

    @Test
    void suspendingAHospitalStopsWorkThereAtOnce() throws Exception {
        String email = uniqueEmail();
        UUID organization = createOrganization("Suspended Hospital");
        assignRole(createUser(email), "HOSPITAL_ADMIN", organization, null);
        Browser browser = signedInAs(email);
        browser.get("/api/v1/branches").expectStatus(200);
        ownerDb.sql("UPDATE organization SET status = 'SUSPENDED' WHERE id = ?").param(organization).update();
        browser.get("/api/v1/branches").expectProblem(403, "ACCESS_DENIED");
        assertThat(browser.get("/api/v1/me").<List<?>>json("$.contexts")).isEmpty();
    }

    @Test
    void profileEditsRefuseAStaleVersion() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = signedInAs(email);
        int version = browser.get("/api/v1/me").json("$.version");
        String edit = "{\"fullName\":\"New Name\",\"phone\":\"+919812345678\",\"version\":%d}".formatted(version);
        assertThat(browser.patch("/api/v1/me", edit).expectStatus(200).<String>json("$.fullName")).isEqualTo("New Name");
        browser.patch("/api/v1/me", edit).expectProblem(409, "STALE_VERSION");
    }

    private static String resetTokenSentTo(String email) throws Exception {
        Pattern link = Pattern.compile("https://queueless\\.test/reset-password#token=(\\S+)");
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            if (Files.isDirectory(Path.of("target/test-mail"))) {
                try (var files = Files.list(Path.of("target/test-mail"))) {
                    for (Path file : files.toList()) {
                        String text = Files.readString(file);
                        Matcher matcher = link.matcher(text);
                        if (text.contains("To: " + email) && matcher.find()) {
                            return matcher.group(1);
                        }
                    }
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError("No reset email was captured");
    }

    private static <T> List<T> inParallel(int times, Callable<T> work) throws Exception {
        try (var pool = Executors.newFixedThreadPool(times)) {
            List<Future<T>> results = pool.invokeAll(IntStream.range(0, times).mapToObj(i -> work).toList());
            List<T> values = new java.util.ArrayList<>();
            for (Future<T> result : results) {
                values.add(result.get());
            }
            return values;
        }
    }
}
