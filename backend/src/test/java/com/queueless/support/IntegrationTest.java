package com.queueless.support;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import com.queueless.shared.security.AccessTokens;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Runs against real PostgreSQL and Redis containers, shared by the whole test run. The database roles come from the
 * same script as in Docker Compose, so tests hit row-level security exactly as the deployed application does.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(IntegrationTest.ClockConfiguration.class)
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

    protected static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.4");

    private static final Path MAIL = Path.of("target/test-mail");

    static {
        Startables.deepStart(POSTGRES, REDIS, RABBIT).join();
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
        registry.add("RABBITMQ_HOST", RABBIT::getHost);
        registry.add("RABBITMQ_PORT", RABBIT::getAmqpPort);
        registry.add("RABBITMQ_USER", RABBIT::getAdminUsername);
        registry.add("RABBITMQ_PASSWORD", RABBIT::getAdminPassword);
        registry.add("queueless.messaging.retry-delays", () -> "100ms, 100ms");
        // Tests start each job themselves.
        registry.add("JOBS_ENABLED", () -> "false");
        registry.add("JWT_SECRET", () -> "test-only-secret-that-is-long-enough-for-hs256");
        registry.add("DATA_ENCRYPTION_KEY", () -> "test-only-encryption-key-that-is-long-enough");
        registry.add("MANAGEMENT_PORT", () -> "0");
        registry.add("PUBLIC_URL", () -> "https://queueless.test");
        registry.add("MAIL_CAPTURE_DIR", MAIL::toString);
        registry.add("API_DOCS_ENABLED", () -> "true");
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }

        @Bean
        FlakyConsumer flakyConsumer() {
            return new FlakyConsumer();
        }
    }

    @Autowired
    protected TestClock clock;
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

    @BeforeEach
    void useRealTime() {
        clock.reset();
    }

    protected Hospital hospital(String name) {
        return new Hospital(this, ownerDb, name);
    }

    /** Runs the work on many threads that all start together. */
    protected static <T> List<T> inParallel(int times, IntFunction<Callable<T>> work) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(times)) {
            List<Future<T>> results = IntStream.range(0, times).mapToObj(i -> pool.submit(() -> {
                start.await();
                return work.apply(i).call();
            })).toList();
            start.countDown();
            List<T> values = new ArrayList<>();
            for (Future<T> result : results) {
                values.add(result.get());
            }
            return values;
        }
    }

    /** The text of the newest captured email to someone. Mail leaves on another thread, so this waits for it. */
    protected static String emailTo(String address, String containing) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            if (Files.isDirectory(MAIL)) {
                try (var files = Files.list(MAIL)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                        String text = Files.readString(file);
                        if (text.contains("To: " + address) && text.contains(containing)) {
                            return text;
                        }
                    }
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError("No such email was captured");
    }

    /** Repeats a check until it passes, for work that happens after the response. */
    protected static void eventually(ThrowingRunnable check) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (true) {
            try {
                check.run();
                return;
            } catch (AssertionError | RuntimeException ex) {
                if (System.nanoTime() > deadline) {
                    throw ex;
                }
                Thread.sleep(50);
            }
        }
    }

    protected interface ThrowingRunnable {
        void run() throws Exception;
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

    public UUID createUser(String email) {
        return ownerDb.sql("INSERT INTO app_user (email, full_name, password_hash, email_verified_at) "
                        + "VALUES (?, 'Test Person', ?, now()) RETURNING id")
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

    public UUID assignRole(UUID userId, String role, UUID organizationId, UUID branchId) {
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
