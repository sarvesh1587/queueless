package com.queueless.queue.application;

import java.util.UUID;

import com.queueless.branch.api.BranchDirectory;
import com.queueless.patient.api.PatientDirectory;
import com.queueless.queue.api.QueueWatch;
import com.queueless.queue.persistence.QueueDayRepository;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.queue.persistence.QueueTokenRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class QueueWatchers implements QueueWatch {

    private final QueueRepository queues;
    private final QueueDayRepository dayRows;
    private final QueueTokenRepository tokens;
    private final QueueDays days;
    private final QueueAccess access;
    private final PatientDirectory patients;
    private final BranchDirectory branches;
    private final DisplayService displays;

    QueueWatchers(QueueRepository queues, QueueDayRepository dayRows, QueueTokenRepository tokens, QueueDays days,
                  QueueAccess access, PatientDirectory patients, BranchDirectory branches, DisplayService displays) {
        this.queues = queues;
        this.dayRows = dayRows;
        this.tokens = tokens;
        this.days = days;
        this.access = access;
        this.patients = patients;
        this.branches = branches;
        this.displays = displays;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayWatchQueue(CurrentUser user, UUID queueId) {
        return queues.findInTenant(queueId).filter(queue -> {
            if (user.may("QUEUE_VIEW")) {
                return access.covers(user, access.doctorOf(user), queue);
            }
            return user.may("PATIENT_SELF") && patients.ofUser(user.userId())
                    .flatMap(patient -> dayRows.findByQueueIdAndServiceDate(queueId, days.today(queue))
                            .filter(day -> tokens.isInLine(day.getId(), patient.id(), TokenService.ACTIVE))).isPresent();
        }).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayWatchBranch(CurrentUser user, UUID branchId) {
        return user.may("QUEUE_VIEW") && branches.find(branchId).isPresent() && user.coversBranch(branchId);
    }

    @Override
    public boolean isDisplayOf(String displayKey, UUID branchId) {
        try {
            return displays.show(displayKey).branchId().equals(branchId);
        } catch (BusinessException ex) {
            return false;
        }
    }
}
