package com.queueless.appointment.domain;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.persistence.EditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.TenantId;

import static com.queueless.appointment.domain.Appointment.Status.BOOKED;
import static com.queueless.appointment.domain.Appointment.Status.CANCELLED;
import static com.queueless.appointment.domain.Appointment.Status.CHECKED_IN;
import static com.queueless.appointment.domain.Appointment.Status.COMPLETED;
import static com.queueless.appointment.domain.Appointment.Status.CONFIRMED;
import static com.queueless.appointment.domain.Appointment.Status.NO_SHOW;
import static com.queueless.appointment.domain.Appointment.Status.OFFERED;
import static com.queueless.appointment.domain.Appointment.Status.RESCHEDULED;

@Entity
public class Appointment extends EditableEntity {

    public enum Status { OFFERED, BOOKED, CONFIRMED, CHECKED_IN, COMPLETED, CANCELLED, RESCHEDULED, NO_SHOW }

    /** The whole life of an appointment. Statuses missing here are final. */
    private static final Map<Status, Set<Status>> NEXT = Map.of(
            OFFERED, Set.of(BOOKED, CANCELLED),
            BOOKED, Set.of(CONFIRMED, CHECKED_IN, CANCELLED, RESCHEDULED, NO_SHOW),
            CONFIRMED, Set.of(CHECKED_IN, CANCELLED, RESCHEDULED, NO_SHOW),
            CHECKED_IN, Set.of(COMPLETED, CANCELLED, NO_SHOW));

    @TenantId
    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    private UUID branchId;

    private UUID departmentId;

    private UUID doctorId;

    private UUID patientId;

    private UUID consultationTypeId;

    private Instant startsAt;

    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    private Status status;

    private Instant offerExpiresAt;

    private UUID rescheduledFromId;

    private String cancelReason;

    private Instant checkedInAt;

    private Instant reminderSentAt;

    private UUID bookedBy;

    protected Appointment() {
    }

    public record Place(UUID branchId, UUID departmentId, UUID doctorId) {
    }

    public Appointment(Place place, UUID patientId, UUID consultationTypeId, Instant startsAt, Instant endsAt,
                       UUID bookedBy) {
        this.branchId = place.branchId();
        this.departmentId = place.departmentId();
        this.doctorId = place.doctorId();
        this.patientId = patientId;
        this.consultationTypeId = consultationTypeId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.bookedBy = bookedBy;
        this.status = BOOKED;
    }

    /** Holds the slot for one patient on the waitlist. It turns into a booking only if they accept in time. */
    public static Appointment offer(Place place, UUID patientId, UUID consultationTypeId, Instant startsAt,
                                    Instant endsAt, Instant offerExpiresAt) {
        Appointment offer = new Appointment(place, patientId, consultationTypeId, startsAt, endsAt, null);
        offer.status = OFFERED;
        offer.offerExpiresAt = offerExpiresAt;
        return offer;
    }

    public boolean canBecome(Status next) {
        return NEXT.getOrDefault(status, Set.of()).contains(next);
    }

    private void become(Status next) {
        if (!canBecome(next)) {
            throw new BusinessException(ErrorCode.RULE_VIOLATED,
                    "This appointment is already " + status.name().toLowerCase().replace('_', ' ') + ".");
        }
        status = next;
    }

    public void confirm() {
        become(CONFIRMED);
    }

    public void acceptOffer(UUID userId) {
        become(BOOKED);
        bookedBy = userId;
    }

    public void cancel(String reason) {
        become(CANCELLED);
        cancelReason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    /** Ends this appointment and returns its replacement. */
    public Appointment moveTo(Place place, Instant newStart, Instant newEnd, UUID userId) {
        become(RESCHEDULED);
        Appointment replacement = new Appointment(place, patientId, consultationTypeId, newStart, newEnd, userId);
        replacement.rescheduledFromId = getId();
        return replacement;
    }

    public void checkIn(Instant now) {
        become(CHECKED_IN);
        checkedInAt = now;
    }

    public void complete() {
        become(COMPLETED);
    }

    public void markNoShow() {
        become(NO_SHOW);
    }

    public void reminded(Instant now) {
        reminderSentAt = now;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public UUID getDoctorId() {
        return doctorId;
    }

    public UUID getPatientId() {
        return patientId;
    }

    public UUID getConsultationTypeId() {
        return consultationTypeId;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getOfferExpiresAt() {
        return offerExpiresAt;
    }

    public Instant getCheckedInAt() {
        return checkedInAt;
    }
}
