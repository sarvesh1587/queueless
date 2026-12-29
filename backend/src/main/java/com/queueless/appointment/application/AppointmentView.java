package com.queueless.appointment.application;

import java.util.List;

import com.queueless.appointment.domain.Appointment;
import com.queueless.patient.api.PatientDirectory.PatientInfo;

/** An appointment with the names a screen needs, and what the person looking at it may do. */
public record AppointmentView(Appointment appointment, PatientInfo patient, String doctorName, String departmentName,
                              String branchName, String timezone, String visitType, boolean doctorAway,
                              List<Action> actions) {

    public enum Action { CONFIRM, CANCEL, RESCHEDULE, CHECK_IN, ACCEPT_OFFER, DECLINE_OFFER }
}
