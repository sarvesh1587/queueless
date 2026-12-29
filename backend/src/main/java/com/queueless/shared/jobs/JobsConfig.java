package com.queueless.shared.jobs;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

/** Timers can be switched off, for example in tests, which run each job themselves. */
@Configuration
@EnableScheduling
@ConditionalOnProperty("queueless.jobs.enabled")
class JobsConfig {

    /** More than one thread, so a slow job does not delay reminders. */
    @Bean
    ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("jobs-");
        return scheduler;
    }

    /** Removes bookkeeping that is no longer needed. */
    @Component
    static class Cleanup {

        private final JdbcClient jdbc;
        private final Clock clock;

        Cleanup(JdbcClient jdbc, Clock clock) {
            this.jdbc = jdbc;
            this.clock = clock;
        }

        @Scheduled(initialDelay = 60_000, fixedDelay = 3_600_000)
        void removeOldMessages() {
            delete("DELETE FROM outbox_event WHERE published_at < ?", Duration.ofDays(7));
            // Longer than any message can wait in a dead letter queue and still be worth replaying.
            delete("DELETE FROM processed_message WHERE processed_at < ?", Duration.ofDays(30));
        }

        private void delete(String sql, Duration age) {
            jdbc.sql(sql).param(clock.instant().minus(age).atOffset(ZoneOffset.UTC)).update();
        }
    }
}
