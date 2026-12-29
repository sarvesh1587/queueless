package com.queueless.queue.application;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.scheduling.api.ServiceTimes;
import com.queueless.shared.tenancy.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Remembers how long each doctor really takes for each visit type. */
@Component
class ServiceTimeStats {

    private static final UUID NO_TYPE = new UUID(0, 0);

    private final JdbcClient jdbc;

    ServiceTimeStats(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private record Key(UUID doctorId, UUID typeId) {
    }

    private record Row(UUID doctorId, UUID consultationTypeId, double averageSeconds, int samples) {
    }

    /** All averages of the hospital, read once for a whole estimate. */
    final class Averages {
        private final Map<Key, Row> rows;

        private Averages(Map<Key, Row> rows) {
            this.rows = rows;
        }

        double expectedSeconds(UUID doctorId, UUID typeId, int plannedMinutes) {
            Row row = rows.get(new Key(doctorId, typeId == null ? NO_TYPE : typeId));
            return ServiceTimes.expected(row == null ? 0 : row.averageSeconds(), row == null ? 0 : row.samples(),
                    plannedMinutes * 60.0);
        }
    }

    Averages load() {
        return new Averages(jdbc.sql("""
                SELECT doctor_id, consultation_type_id, average_seconds, samples FROM service_time_stat
                WHERE organization_id = ?
                """).param(TenantContext.get()).query(Row.class).stream()
                .collect(Collectors.toMap(row -> new Key(row.doctorId(), row.consultationTypeId()), row -> row)));
    }

    void learn(UUID doctorId, UUID typeId, int seconds, int plannedMinutes) {
        UUID type = typeId == null ? NO_TYPE : typeId;
        Row old = jdbc.sql("""
                SELECT doctor_id, consultation_type_id, average_seconds, samples FROM service_time_stat
                WHERE doctor_id = ? AND consultation_type_id = ? FOR UPDATE
                """).params(doctorId, type).query(Row.class).optional().orElse(new Row(doctorId, type, 0, 0));
        double average = ServiceTimes.updated(old.averageSeconds(), old.samples(), seconds, plannedMinutes * 60.0);
        jdbc.sql("""
                INSERT INTO service_time_stat (organization_id, doctor_id, consultation_type_id, average_seconds, samples)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (doctor_id, consultation_type_id) DO UPDATE
                SET average_seconds = excluded.average_seconds, samples = excluded.samples, updated_at = now()
                """).params(TenantContext.get(), doctorId, type, average, old.samples() + 1).update();
    }
}
