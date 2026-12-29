package com.queueless.appointment.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.queueless.appointment.domain.Appointment;
import com.queueless.appointment.persistence.AppointmentRepository;
import com.queueless.queue.api.ExpectedArrivals;
import com.queueless.queue.api.VisitEnded;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Keeps booked visits and their tokens in step. */
@Component
class QueueLink implements ExpectedArrivals {

    private final AppointmentRepository appointments;

    QueueLink(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    @Override
    public List<Arrival> between(Collection<UUID> doctorIds, Instant from, Instant to) {
        return doctorIds.isEmpty() ? List.of() : appointments.findExpected(doctorIds, from, to).stream()
                .map(a -> new Arrival(a.getId(), a.getConsultationTypeId(), a.getStartsAt())).toList();
    }

    /** Runs inside the transaction that ends the token. */
    @EventListener
    void visitEnded(VisitEnded event) {
        Appointment appointment = appointments.findForUpdate(event.appointmentId()).orElseThrow();
        switch (event.outcome()) {
            case COMPLETED -> appointment.complete();
            case CANCELLED -> appointment.cancel("Token cancelled");
            case NO_SHOW -> appointment.markNoShow();
        }
        appointments.saveAndFlush(appointment);
    }
}
