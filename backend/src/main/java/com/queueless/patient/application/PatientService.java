package com.queueless.patient.application;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.auth.api.Accounts;
import com.queueless.organization.api.OrganizationDirectory;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.patient.domain.Patient;
import com.queueless.patient.persistence.PatientRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import com.queueless.shared.security.RateLimiter;
import com.queueless.shared.security.Sha256;
import com.queueless.shared.tenancy.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PatientService implements PatientDirectory {

    private static final Duration LINK_CODE_TTL = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PatientRepository patients;
    private final Accounts accounts;
    private final OrganizationDirectory organizations;
    private final AuditRecorder audit;
    private final RateLimiter limiter;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PatientService(PatientRepository patients, Accounts accounts, OrganizationDirectory organizations,
                   AuditRecorder audit, RateLimiter limiter, JdbcClient jdbc, TransactionTemplate transaction,
                   Clock clock) {
        this.patients = patients;
        this.accounts = accounts;
        this.organizations = organizations;
        this.audit = audit;
        this.limiter = limiter;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public Page<Patient> search(CurrentUser user, String query, Pageable page) {
        String text = query.strip().toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_");
        String digits = query.replaceAll("[^0-9]", "");
        audit.record(user.userId(), "PATIENTS_SEARCHED", "PATIENT", null);
        // Three digits or fewer would match almost everyone.
        return patients.search(text, digits.length() >= 4 ? digits : "", page);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public Patient open(CurrentUser user, UUID id) {
        Patient patient = patients.findInTenant(id).orElseThrow(PatientService::notFound);
        audit.record(user.userId(), "PATIENT_VIEWED", "PATIENT", id);
        return patient;
    }

    @Transactional
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public Patient register(CurrentUser user, String fullName, String phone, Integer birthYear, Patient.Sex sex) {
        Patient saved = patients.saveAndFlush(
                new Patient(nextNumber(user.organizationId()), null, fullName, phone, birthYear, sex));
        audit.record(user.userId(), "PATIENT_REGISTERED", "PATIENT", saved.getId());
        return saved;
    }

    @Transactional
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public Patient update(CurrentUser user, UUID id, String fullName, String phone, Integer birthYear, Patient.Sex sex,
                          int version) {
        Patient patient = patients.findInTenant(id).orElseThrow(PatientService::notFound);
        if (patient.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        patient.edit(fullName, phone, birthYear, sex);
        audit.record(user.userId(), "PATIENT_CHANGED", "PATIENT", id);
        return patients.saveAndFlush(patient);
    }

    /** A person starts using a hospital: they get a record there and the patient role that goes with it. */
    public void joinHospital(CurrentUser user, UUID organizationId) {
        requireActive(organizationId);
        TenantContext.callAs(organizationId, () -> transaction.execute(status -> {
            if (patients.findByUserId(user.userId()).isEmpty()) {
                Accounts.Person person = accounts.people(List.of(user.userId())).get(user.userId());
                Patient saved = patients.saveAndFlush(new Patient(nextNumber(organizationId), user.userId(),
                        person.fullName(), person.phone(), null, null));
                audit.record(user.userId(), "PATIENT_REGISTERED", "PATIENT", saved.getId());
            }
            accounts.grant(user.userId(), "PATIENT", organizationId, null);
            return null;
        }));
    }

    /** Read out at the desk to a person who has shown who they are. A matching phone number alone proves nothing. */
    @Transactional
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public String issueLinkCode(CurrentUser user, UUID id) {
        Patient patient = patients.findInTenant(id).orElseThrow(PatientService::notFound);
        if (patient.getUserId() != null) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED, "This record is already connected to a login.");
        }
        jdbc.sql("UPDATE patient_link_code SET used_at = now() WHERE patient_id = ? AND used_at IS NULL")
                .param(id).update();
        String code = "%08d".formatted(RANDOM.nextInt(100_000_000));
        jdbc.sql("""
                INSERT INTO patient_link_code (organization_id, patient_id, code_hash, expires_at) VALUES (?, ?, ?, ?)
                """).params(user.organizationId(), id, Sha256.hex(code),
                clock.instant().plus(LINK_CODE_TTL).atOffset(ZoneOffset.UTC)).update();
        audit.record(user.userId(), "PATIENT_LINK_CODE_ISSUED", "PATIENT", id);
        return code;
    }

    public void redeemLinkCode(CurrentUser user, UUID organizationId, String code) {
        // Eight digits, five tries an hour: guessing one of the few live codes is hopeless.
        limiter.acquire("patient-link:" + user.userId(), 5, Duration.ofHours(1));
        requireActive(organizationId);
        TenantContext.callAs(organizationId, () -> transaction.execute(status -> {
            Instant now = clock.instant();
            UUID patientId = jdbc.sql("""
                    UPDATE patient_link_code SET used_at = :now
                    WHERE code_hash = :hash AND used_at IS NULL AND expires_at > :now RETURNING patient_id
                    """).param("now", now.atOffset(ZoneOffset.UTC)).param("hash", Sha256.hex(code.strip()))
                    .query(UUID.class).optional()
                    .orElseThrow(() -> new BusinessException(ErrorCode.LINK_CODE_INVALID));
            if (patients.findByUserId(user.userId()).isPresent()) {
                throw new BusinessException(ErrorCode.RULE_VIOLATED,
                        "Your login already has a patient record at this hospital. Ask reception to help.");
            }
            Patient patient = patients.findInTenant(patientId).orElseThrow();
            patient.linkTo(user.userId());
            patients.saveAndFlush(patient);
            accounts.grant(user.userId(), "PATIENT", organizationId, null);
            audit.record(user.userId(), "PATIENT_LINKED", "PATIENT", patientId);
            return null;
        }));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientInfo> find(UUID patientId) {
        return patients.findInTenant(patientId).map(PatientService::info);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientInfo> ofUser(UUID userId) {
        return patients.findByUserId(userId).map(PatientService::info);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, PatientInfo> findAll(Collection<UUID> patientIds) {
        return patients.findByIdIn(patientIds).stream()
                .collect(Collectors.toMap(Patient::getId, PatientService::info));
    }

    private String nextNumber(UUID organizationId) {
        int number = jdbc.sql("""
                INSERT INTO patient_counter (organization_id, last_number) VALUES (?, 1)
                ON CONFLICT (organization_id) DO UPDATE SET last_number = patient_counter.last_number + 1
                RETURNING last_number
                """).param(organizationId).query(Integer.class).single();
        return "P%06d".formatted(number);
    }

    private void requireActive(UUID organizationId) {
        if (!organizations.activeNames(List.of(organizationId)).containsKey(organizationId)) {
            throw notFound();
        }
    }

    private static PatientInfo info(Patient p) {
        return new PatientInfo(p.getId(), p.getPatientNumber(), p.getFullName(), p.getPhone(), p.getUserId());
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
