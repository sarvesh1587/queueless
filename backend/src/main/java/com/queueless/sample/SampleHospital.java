package com.queueless.sample;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.queueless.shared.tenancy.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fills an empty installation with one invented hospital, so that every screen has something to show. Runs only when
 * SAMPLE_DATA_PASSWORD is set, only once, and says "sample" in the hospital's name. Nothing here is a real person.
 *
 * <p>It writes to the tables directly, because the past cannot be entered through the services: they always use the
 * present time.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@ConditionalOnExpression("!'${queueless.sample-data.password:}'.isBlank()")
class SampleHospital implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SampleHospital.class);

    static final String SLUG = "sample-city-hospital";
    static final String DOMAIN = "@sample.queueless.local";
    private static final int PAST_DAYS = 30;
    private static final int PATIENTS = 160;
    private static final LocalTime OPENS = LocalTime.of(9, 0);
    private static final LocalTime CLOSES = LocalTime.of(20, 0);

    private static final List<String> FIRST = List.of("Aarav", "Sunita", "Harish", "Imran", "Kavya", "Joseph", "Geeta",
            "Leela", "Aman", "Ritu", "Mohan", "Zoya", "Omkar", "Diya", "Vihaan", "Rohan", "Neha", "Farhan", "Pooja", "Tara");
    private static final List<String> LAST = List.of("Pawar", "Nair", "Shaikh", "Menon", "Dsouza", "Verma", "Thomas",
            "Gill", "Saxena", "Das", "Ali", "Patil", "Bose", "Rao", "Deshmukh", "Jain", "Kulkarni", "Reddy");

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final PasswordEncoder passwords;
    private final String password;
    private final ZoneId zone;
    private final Clock clock;
    private final Random random = new Random(17);

    SampleHospital(JdbcClient jdbc, TransactionTemplate transaction, PasswordEncoder passwords,
                   @Value("${queueless.sample-data.password}") String password,
                   @Value("${queueless.sample-data.timezone}") ZoneId zone, Clock clock) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.passwords = passwords;
        this.password = password;
        this.zone = zone;
        this.clock = clock;
    }

    private record DoctorLine(UUID doctor, UUID queue, String code, UUID branch, UUID department, UUID firstVisit,
                              UUID followUp, UUID room, int minutes, int perDay) {
    }

    @Override
    public void run(ApplicationArguments args) {
        if (password.length() < 10) {
            throw new IllegalStateException("SAMPLE_DATA_PASSWORD needs at least 10 characters");
        }
        UUID hospital = transaction.execute(status -> jdbc.sql("""
                INSERT INTO organization (name, slug, status) VALUES ('Sample City Hospital', ?, 'ACTIVE')
                ON CONFLICT (slug) DO NOTHING RETURNING id
                """).param(SLUG).query(UUID.class).optional().orElse(null));
        if (hospital == null) {
            // Created before addresses had to be confirmed. Nobody can open mail for these invented ones.
            transaction.executeWithoutResult(status -> jdbc.sql("""
                    UPDATE app_user SET email_verified_at = now() WHERE email LIKE ? AND email_verified_at IS NULL
                    """).param("%" + DOMAIN).update());
            return;
        }
        TenantContext.callAs(hospital, () -> transaction.execute(status -> {
            fill(hospital);
            return hospital;
        }));
        log.info("Created the sample hospital. Its people sign in with addresses ending in {}", DOMAIN);
    }

    private void fill(UUID org) {
        String hash = passwords.encode(password);
        UUID andheri = branch(org, "Andheri", "AND", "Veera Desai Road, Andheri West, Mumbai");
        UUID bandra = branch(org, "Bandra", "BAN", "Hill Road, Bandra West, Mumbai");
        person(org, hash, "admin", "Anita Deshpande", "HOSPITAL_ADMIN", null);
        person(org, hash, "manager", "Vikram Joshi", "BRANCH_MANAGER", andheri);
        person(org, hash, "reception", "Priya Kale", "RECEPTIONIST", andheri);
        List<UUID> patients = patients(org, hash);
        UUID general = department(org, andheri, "General Medicine", "GEN");
        UUID bones = department(org, andheri, "Orthopaedics", "ORTH");
        UUID children = department(org, andheri, "Paediatrics", "PAED");
        UUID skin = department(org, bandra, "Dermatology", "DERM");
        List<DoctorLine> lines = List.of(
                doctor(org, hash, "meera", "Dr Meera Iyer", andheri, general, "A", "Room 4", 12, 32),
                doctor(org, hash, "kabir", "Dr Kabir Sethi", andheri, bones, "B", "Room 7", 17, 24),
                doctor(org, hash, "farah", "Dr Farah Khan", andheri, children, "C", "Room 2", 13, 28),
                doctor(org, hash, "nikhil", "Dr Nikhil Rane", bandra, skin, "D", "Room 1", 11, 26));
        LocalDate today = LocalDate.now(clock.withZone(zone));
        for (DoctorLine line : lines) {
            for (int ago = PAST_DAYS; ago >= 0; ago--) {
                LocalDate date = today.minusDays(ago);
                if (ago == 0 || date.getDayOfWeek().getValue() < 7) {
                    day(org, line, date, patients, ago == 0);
                }
            }
            comingVisits(org, line, today, patients);
            jdbc.sql("""
                    INSERT INTO service_time_stat
                        (organization_id, doctor_id, consultation_type_id, average_seconds, samples)
                    VALUES (?, ?, ?, ?, 200), (?, ?, ?, ?, 120)
                    """).params(org, line.doctor(), line.firstVisit(), line.minutes() * 70.0,
                    org, line.doctor(), line.followUp(), line.minutes() * 50.0).update();
        }
        jdbc.sql("""
                INSERT INTO announcement (organization_id, branch_id, message, ends_at)
                VALUES (?, ?, 'Free blood pressure check in Room 9 today.', now() + interval '12 hours')
                """).params(org, andheri).update();
    }

    private UUID insert(String sql, Object... values) {
        return jdbc.sql(sql + " RETURNING id").params(values).query(UUID.class).single();
    }

    private UUID branch(UUID org, String name, String code, String address) {
        UUID id = insert("INSERT INTO branch (organization_id, name, code, timezone, address) VALUES (?, ?, ?, ?, ?)",
                org, name, code, zone.getId(), address);
        jdbc.sql("""
                INSERT INTO branch_hours (organization_id, branch_id, weekday, opens, closes)
                SELECT ?, ?, d, ?, ? FROM generate_series(1, 7) d
                """).params(org, id, OPENS, CLOSES).update();
        return id;
    }

    private UUID account(String hash, String login, String name) {
        return insert("INSERT INTO app_user (email, full_name, password_hash, email_verified_at) VALUES (?, ?, ?, now())",
                login + DOMAIN, name, hash);
    }

    private UUID person(UUID org, String hash, String login, String name, String role, UUID branch) {
        UUID user = account(hash, login, name);
        insert("INSERT INTO role_assignment (user_id, role_code, organization_id, branch_id) VALUES (?, ?, ?, ?)",
                user, role, org, branch);
        return user;
    }

    private List<UUID> patients(UUID org, String hash) {
        List<UUID> ids = new ArrayList<>();
        UUID login = person(org, hash, "patient", "Rohan Deshmukh", "PATIENT", null);
        for (int n = 1; n <= PATIENTS; n++) {
            String name = n == 1 ? "Rohan Deshmukh" : pick(FIRST) + " " + pick(LAST);
            ids.add(insert("""
                    INSERT INTO patient (organization_id, patient_number, user_id, full_name, birth_year)
                    VALUES (?, ?, ?, ?, ?)
                    """, org, "P%06d".formatted(n), n == 1 ? login : null, name, 1945 + random.nextInt(75)));
        }
        jdbc.sql("INSERT INTO patient_counter (organization_id, last_number) VALUES (?, ?)").params(org, PATIENTS).update();
        return ids;
    }

    private UUID department(UUID org, UUID branch, String name, String code) {
        return insert("INSERT INTO department (organization_id, branch_id, name, code) VALUES (?, ?, ?, ?)",
                org, branch, name, code);
    }

    private DoctorLine doctor(UUID org, String hash, String login, String name, UUID branch, UUID department,
                              String code, String room, int minutes, int perDay) {
        UUID user = person(org, hash, login, name.substring(3), "DOCTOR", branch);
        UUID doctor = insert("INSERT INTO doctor (organization_id, user_id, department_id, display_name) VALUES (?, ?, ?, ?)",
                org, user, department, name);
        jdbc.sql("""
                INSERT INTO doctor_schedule (organization_id, doctor_id, weekday, starts, ends, walk_in_share)
                SELECT ?, ?, d, ?, ?, 40 FROM generate_series(1, 7) d
                """).params(org, doctor, OPENS, CLOSES).update();
        String type = "INSERT INTO consultation_type (organization_id, department_id, name, duration_minutes) VALUES (?, ?, ?, ?)";
        UUID first = insert(type, org, department, "First visit", 20);
        UUID followUp = insert(type, org, department, "Follow-up", 10);
        UUID queue = insert("""
                INSERT INTO queue (organization_id, branch_id, department_id, doctor_id, name, code, allows_remote_join)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, org, branch, department, doctor, name, code, !code.equals("B"));
        jdbc.sql("INSERT INTO queue_policy (queue_id, organization_id) VALUES (?, ?)").params(queue, org).update();
        UUID counter = insert("INSERT INTO service_counter (organization_id, branch_id, name, current_doctor_id) VALUES (?, ?, ?, ?)",
                org, branch, room, doctor);
        return new DoctorLine(doctor, queue, code, branch, department, first, followUp, counter, minutes, perDay);
    }

    /** Plays one day of one doctor. For today it stops at the present moment, so the rest are still waiting. */
    private void day(UUID org, DoctorLine line, LocalDate date, List<UUID> patients, boolean today) {
        Instant opens = at(date, OPENS);
        Instant now = clock.instant();
        Instant first = today && now.isAfter(opens.plus(Duration.ofHours(2))) ? now.minus(Duration.ofHours(2)) : opens;
        UUID dayId = insert("INSERT INTO queue_day (organization_id, queue_id, service_date, status) VALUES (?, ?, ?, ?)",
                org, line.queue(), date, today ? "OPEN" : "CLOSED");
        int people = today ? 5 + 120 / line.minutes() : line.perDay() + random.nextInt(9) - 4;
        double gap = today ? 115.0 / people : line.minutes() * 0.96;
        Instant free = first.plusSeconds(180);
        Instant arrival = first;
        int number = 0;
        for (int i = 0; i < people; i++) {
            arrival = arrival.plusSeconds((long) (gap * 60 * (0.4 + random.nextDouble() * 1.2)));
            if (today && (arrival.isAfter(now) || !now.isBefore(at(date, CLOSES)))) {
                break;
            }
            number++;
            boolean missed = random.nextInt(16) == 0;
            boolean booked = random.nextInt(5) < 2;
            boolean followUp = random.nextInt(5) < 2;
            Instant called = free.isAfter(arrival) ? free : arrival.plusSeconds(60);
            Instant started = called.plusSeconds(40 + random.nextInt(60));
            long visit = (long) (line.minutes() * 60 * (followUp ? 0.7 : 1.1) * (0.6 + random.nextDouble() * 0.8));
            Instant ended = started.plusSeconds(visit);
            free = missed ? called.plusSeconds(120) : ended.plusSeconds(30);
            String status = !called.isBefore(now) ? "WAITING" : missed ? "NO_SHOW"
                    : started.isAfter(now) ? "CALLED" : ended.isAfter(now) ? "IN_SERVICE" : "COMPLETED";
            // The patient with the sample login waits in the first queue today, and nowhere else.
            UUID patient = today && line.code().equals("A") && i == people - 3 ? patients.getFirst()
                    : patients.get(1 + (number * 7 + date.getDayOfMonth() * 13 + line.code().charAt(0) * 31) % (PATIENTS - 1));
            token(org, line, dayId, date, number, patient, booked, followUp, status, arrival, called, started, ended, visit);
        }
        jdbc.sql("UPDATE queue_day SET last_number = ?, revision = ? WHERE id = ?").params(number, number, dayId).update();
    }

    private void token(UUID org, DoctorLine line, UUID dayId, LocalDate date, int number, UUID patient, boolean booked,
                       boolean followUp, String status, Instant arrival, Instant called, Instant started, Instant ended,
                       long visit) {
        boolean waiting = status.equals("WAITING");
        boolean done = status.equals("COMPLETED");
        boolean inRoom = done || status.equals("IN_SERVICE");
        UUID type = followUp ? line.followUp() : line.firstVisit();
        UUID appointment = booked ? visit(org, line, patient, type, at(date, OPENS).plus(Duration.ofMinutes(10L * number)),
                done || status.equals("NO_SHOW") ? status : "CHECKED_IN", arrival) : null;
        String urgency = random.nextInt(12) == 0 ? "PRIORITY" : "ROUTINE";
        UUID id = insert("""
                INSERT INTO queue_token (organization_id, issued_queue_day_id, queue_day_id, service_date, number, code,
                    lane, status, urgency, patient_id, appointment_id, on_time, consultation_type_id, serving_doctor_id,
                    counter_id, wait_starts_at, queued_at, first_called_at, called_at, started_at, completed_at,
                    service_seconds, first_eta_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, org, dayId, dayId, date, number, "%s-%02d".formatted(line.code(), number),
                appointment == null ? "WALK_IN" : "APPOINTMENT", status, urgency, patient, appointment,
                appointment != null, type, waiting ? null : line.doctor(), waiting ? null : line.room(), utc(arrival),
                utc(arrival), waiting ? null : utc(called), waiting ? null : utc(called), inRoom ? utc(started) : null,
                done || status.equals("NO_SHOW") ? utc(done ? ended : called.plusSeconds(120)) : null, done ? visit : 0,
                utc(called.plusSeconds(random.nextInt(900) - 450)));
        event(org, id, "ISSUED", null, "WAITING", arrival);
        if (!waiting) {
            event(org, id, "CALLED", "WAITING", "CALLED", called);
        }
        if (inRoom) {
            event(org, id, "STARTED", "CALLED", "IN_SERVICE", started);
        }
        if (done) {
            event(org, id, "COMPLETED", "IN_SERVICE", "COMPLETED", ended);
            if (random.nextInt(3) == 0) {
                insert("INSERT INTO feedback (organization_id, token_id, patient_id, rating) VALUES (?, ?, ?, ?)",
                        org, id, patient, Math.min(5, 3 + random.nextInt(4)));
            }
        }
    }

    private void event(UUID org, UUID token, String type, String from, String to, Instant at) {
        insert("INSERT INTO queue_event (organization_id, token_id, type, from_status, to_status, occurred_at) VALUES (?, ?, ?, ?, ?, ?)",
                org, token, type, from, to, utc(at));
    }

    private UUID visit(UUID org, DoctorLine line, UUID patient, UUID type, Instant start, String status, Instant arrival) {
        return insert("""
                INSERT INTO appointment (organization_id, branch_id, department_id, doctor_id, patient_id,
                    consultation_type_id, starts_at, ends_at, status, checked_in_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, org, line.branch(), line.department(), line.doctor(), patient, type, utc(start),
                utc(start.plus(Duration.ofMinutes(10))), status, arrival == null ? null : utc(arrival));
    }

    private void comingVisits(UUID org, DoctorLine line, LocalDate today, List<UUID> patients) {
        for (int ahead = 1; ahead <= 7; ahead++) {
            for (int i = 0; i < 6; i++) {
                boolean own = line.code().equals("B") && ahead == 3 && i == 2;
                visit(org, line, own ? patients.getFirst() : patients.get(1 + ahead * 20 + i * 2 + line.code().charAt(0) % 2),
                        line.followUp(), at(today.plusDays(ahead), OPENS.plusMinutes(30L * i + line.code().charAt(0) % 4 * 5)),
                        i % 3 == 0 ? "CONFIRMED" : "BOOKED", null);
            }
        }
    }

    private <T> T pick(List<T> from) {
        return from.get(random.nextInt(from.size()));
    }

    private Instant at(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(zone).toInstant();
    }

    private static Object utc(Instant at) {
        return at.atOffset(ZoneOffset.UTC);
    }
}
