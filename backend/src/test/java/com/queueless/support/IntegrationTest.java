package com.queueless.support;

import java.nio.file.Path;
import java.util.UUID;

import com.queueless.shared.security.AccessTokens;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Runs against real PostgreSQL and Redis containers, shared by the whole test run. The database roles come from the
 * same script as in Docker Compose, so tests hit row-level security exactly as the deployed application does.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class IntegrationTest {

    protected static final String PASSWORD = "correct horse battery";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18")
            .withEnv("DB_OWNER_USER", "ql_owner").withEnv("DB_OWNER_PASSWORD", "owner-test-password")
            .withEnv("DB_APP_USER", "ql_app").withEnv("DB_APP_PASSWORD", "app-test-password")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("../infra/postgres/10-roles.sh"), 0755),
                    "/docker-entrypoint-initdb.d/10-roles.sh");
    @SuppressWarnings("resource") // Stopped by Testcontainers when the run ends.
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8")
            .withExposedPorts(6379).waitingFor(Wait.forListeningPort());

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void environment(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_APP_USER", () -> "ql_app");
        registry.add("DB_APP_PASSWORD", () -> "app-test-password");
        registry.add("DB_OWNER_USER", () -> "ql_owner");
        registry.add("DB_OWNER_PASSWORD", () -> "owner-test-password");
        registry.add("REDIS_HOST", REDIS::getHost);
        registry.add("REDIS_PORT", () -> REDIS.getMappedPort(6379));
        registry.add("JWT_SECRET", () -> "test-only-secret-that-is-long-enough-for-hs256");
        registry.add("PUBLIC_URL", () -> "https://queueless.test");
        registry.add("MAIL_CAPTURE_DIR", () -> "target/test-mail");
        registry.add("API_DOCS_ENABLED", () -> "true");
    }

    @Autowired
    protected MockMvc mvc;
    /** Connects as the restricted application role, like the application does. */
    @Autowired
    protected JdbcClient appDb;
    @Autowired
    protected StringRedisTemplate redis;
    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected AccessTokens accessTokens;

    /** Connects as the table owner, to arrange data and to look past the tenant filter. */
    protected final JdbcClient ownerDb = JdbcClient.create(ownerDataSource());

    protected static DriverManagerDataSource ownerDataSource() {
        return new DriverManagerDataSource(POSTGRES.getJdbcUrl(), "ql_owner", "owner-test-password");
    }

    @BeforeEach
    void clearRateLimits() {
        redis.execute((org.springframework.data.redis.core.RedisCallback<Void>) connection -> {
            connection.serverCommands().flushAll();
            return null;
        });
    }

    protected Browser newBrowser() {
        return new Browser(mvc);
    }

    protected Browser signedInAs(String email) throws Exception {
        Browser browser = newBrowser();
        browser.post("/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD))
                .expectStatus(204);
        return browser;
    }

    protected static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    protected UUID createUser(String email) {
        return ownerDb.sql("INSERT INTO app_user (email, full_name, password_hash) VALUES (?, 'Test Person', ?) RETURNING id")
                .params(email, SharedHash.get(passwordEncoder)).query(UUID.class).single();
    }

    protected UUID createOrganization(String name) {
        return ownerDb.sql("INSERT INTO organization (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id")
                .params(name, "org-" + UUID.randomUUID()).query(UUID.class).single();
    }

    protected UUID createBranch(UUID organizationId, String code) {
        return ownerDb.sql("INSERT INTO branch (organization_id, name, code) VALUES (?, ?, ?) RETURNING id")
                .params(organizationId, "Branch " + code, code).query(UUID.class).single();
    }

    protected UUID assignRole(UUID userId, String role, UUID organizationId, UUID branchId) {
        return ownerDb.sql("""
                INSERT INTO role_assignment (user_id, role_code, organization_id, branch_id)
                VALUES (?, ?, ?, ?) RETURNING id
                """).params(userId, role, organizationId, branchId).query(UUID.class).single();
    }

    /** BCrypt at strength 12 is slow on purpose, so the shared test password is hashed once. */
    private static final class SharedHash {
        private static String value;

        static synchronized String get(PasswordEncoder encoder) {
            if (value == null) {
                value = encoder.encode(PASSWORD);
            }
            return value;
        }
    }
}
