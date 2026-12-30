package com.queueless.auth;

import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.queueless.auth.domain.Totp;
import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Confirming an email address, and the second step at sign-in. */
class AccountProtectionIT extends IntegrationTest {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String TWO_FACTOR = "/api/v1/me/two-factor";

    private static String login(String email, String code) {
        return Json.of("email", email, "password", PASSWORD, "code", code);
    }

    private static String linkIn(String email, String page, String containing) throws Exception {
        Matcher matcher = Pattern.compile("https://queueless\\.test/" + page + "#token=(\\S+)")
                .matcher(emailTo(email, containing));
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private Browser register(String email) throws Exception {
        Browser browser = newBrowser();
        browser.post("/api/v1/auth/register", Json.of("email", email, "fullName", "Asha Rao", "password", PASSWORD))
                .expectStatus(201);
        return browser;
    }

    /** Turns it on and returns the secret. */
    private String protect(Browser browser) throws Exception {
        String secret = browser.post(TWO_FACTOR + "/setup", Json.of("password", PASSWORD)).expectStatus(200)
                .json("$.secret");
        browser.post(TWO_FACTOR + "/confirm", Json.of("code", Totp.code(secret, clock.instant()))).expectStatus(200);
        return secret;
    }

    @Test
    void emailIsConfirmedByTheLinkOnce() throws Exception {
        String email = uniqueEmail();
        Browser browser = register(email);
        assertThat(browser.get("/api/v1/me").<Boolean>json("$.emailVerified")).isFalse();
        String body = Json.of("token", linkIn(email, "confirm-email", "Confirm your email"));
        // Opened on another device, without a session.
        newBrowser().post("/api/v1/auth/email/confirm", body).expectStatus(204);
        assertThat(browser.get("/api/v1/me").<Boolean>json("$.emailVerified")).isTrue();
        newBrowser().post("/api/v1/auth/email/confirm", body).expectProblem(422, "VERIFY_LINK_INVALID");
    }

    @Test
    void anotherLinkCanBeAskedForAFewTimes() throws Exception {
        Browser browser = register(uniqueEmail());
        for (int i = 0; i < 3; i++) {
            browser.post("/api/v1/me/email-confirmation", null).expectStatus(202);
        }
        browser.post("/api/v1/me/email-confirmation", null).expectProblem(429, "TOO_MANY_ATTEMPTS");
    }

    /** Without this, a stranger could sign up with a doctor's address and wait for the hospital to add it. */
    @Test
    void accountOpenedByAStrangerIsHandedToTheOwnerOfTheAddress() throws Exception {
        String email = uniqueEmail();
        Browser stranger = register(email);
        Hospital hospital = hospital("Careful Hospital");
        hospital.as("HOSPITAL_ADMIN").post("/api/v1/staff", Json.of("email", email, "fullName", "Real Person",
                "role", "RECEPTIONIST", "branchId", hospital.branch, "canSetUrgency", false)).expectStatus(201);

        stranger.get("/api/v1/me").expectStatus(401);
        newBrowser().post(LOGIN, login(email, null)).expectProblem(401, "INVALID_CREDENTIALS");
        newBrowser().post("/api/v1/auth/password/reset", Json.of("token",
                linkIn(email, "reset-password", "has added you"), "password", "only the owner knows")).expectStatus(204);
        Browser owner = newBrowser();
        owner.post(LOGIN, Json.of("email", email, "password", "only the owner knows")).expectStatus(204);
        var me = owner.get("/api/v1/me");
        assertThat(me.<String>json("$.fullName")).isEqualTo("Real Person");
        assertThat(me.<Boolean>json("$.emailVerified")).isTrue();
        assertThat(me.<List<String>>json("$.contexts[*].role")).containsExactly("RECEPTIONIST");
    }

    @Test
    void signInAsksForACodeOnlyAfterTheRightPassword() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        String secret = protect(signedInAs(email));
        newBrowser().post(LOGIN, Json.of("email", email, "password", "not the password"))
                .expectProblem(401, "INVALID_CREDENTIALS");
        newBrowser().post(LOGIN, login(email, null)).expectProblem(401, "TWO_FACTOR_REQUIRED");
        newBrowser().post(LOGIN, login(email, "000000x")).expectProblem(422, "TWO_FACTOR_INVALID");

        clock.advance(java.time.Duration.ofSeconds(30));
        String code = Totp.code(secret, clock.instant());
        List<Integer> statuses = inParallel(3, i -> () -> newBrowser().post(LOGIN, login(email, code))
                .response().getStatus());
        assertThat(statuses).containsOnlyOnce(204).filteredOn(status -> status == 422).hasSize(2);
    }

    @Test
    void wrongCodesLockTheAccountLikeWrongPasswords() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        protect(signedInAs(email));
        for (int i = 0; i < 5; i++) {
            newBrowser().post(LOGIN, login(email, "wrong")).expectProblem(422, "TWO_FACTOR_INVALID");
            redis.delete(redis.keys("rate:*"));
        }
        newBrowser().post(LOGIN, login(email, null)).expectProblem(429, "TOO_MANY_ATTEMPTS");
    }

    @Test
    void recoveryCodeWorksOnceAndTheSecretIsStoredEncrypted() throws Exception {
        String email = uniqueEmail();
        UUID user = createUser(email);
        Browser browser = signedInAs(email);
        String secret = browser.post(TWO_FACTOR + "/setup", Json.of("password", PASSWORD)).json("$.secret");
        List<String> codes = browser.post(TWO_FACTOR + "/confirm",
                Json.of("code", Totp.code(secret, clock.instant()))).expectStatus(200).json("$.recoveryCodes");
        assertThat(codes).hasSize(10).doesNotHaveDuplicates();
        assertThat(ownerDb.sql("SELECT secret FROM two_factor WHERE user_id = ?").param(user)
                .query(String.class).single()).startsWith("v1.").doesNotContain(secret);

        newBrowser().post(LOGIN, login(email, codes.getFirst().toLowerCase())).expectStatus(204);
        newBrowser().post(LOGIN, login(email, codes.getFirst())).expectProblem(422, "TWO_FACTOR_INVALID");
        assertThat(browser.get(TWO_FACTOR).<Integer>json("$.recoveryCodesLeft")).isEqualTo(9);
    }

    @Test
    void turningItOnOrOffNeedsThePassword() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        Browser browser = signedInAs(email);
        browser.post(TWO_FACTOR + "/setup", Json.of("password", "not the password"))
                .expectProblem(422, "PASSWORD_WRONG");
        String secret = protect(browser);
        browser.post(TWO_FACTOR + "/setup", Json.of("password", PASSWORD)).expectProblem(422, "RULE_VIOLATED");
        clock.advance(java.time.Duration.ofSeconds(30));
        String code = Totp.code(secret, clock.instant());
        browser.post(TWO_FACTOR + "/turn-off", Json.of("password", "not the password", "code", code))
                .expectProblem(422, "PASSWORD_WRONG");
        browser.post(TWO_FACTOR + "/turn-off", Json.of("password", PASSWORD, "code", code)).expectStatus(204);
        signedInAs(email);
    }

    @Test
    void halfFinishedSetupChangesNothingAndNeedsAConfirmedEmail() throws Exception {
        String email = uniqueEmail();
        createUser(email);
        signedInAs(email).post(TWO_FACTOR + "/setup", Json.of("password", PASSWORD)).expectStatus(200);
        signedInAs(email);
        register(uniqueEmail()).post(TWO_FACTOR + "/setup", Json.of("password", PASSWORD))
                .expectProblem(422, "RULE_VIOLATED");
    }

    @Test
    void platformAdministratorHelpsSomeoneWhoLostEverything() throws Exception {
        String email = uniqueEmail();
        UUID user = createUser(email);
        protect(signedInAs(email));
        String admin = uniqueEmail();
        assignRole(createUser(admin), "SUPER_ADMIN", null, null);
        Browser platform = signedInAs(admin);
        assertThat(platform.get("/api/v1/platform/users?email=" + email).<Boolean>json("$[0].twoFactor")).isTrue();
        platform.delete("/api/v1/platform/users/" + user + "/two-factor").expectStatus(204);
        signedInAs(email);
    }
}
