package com.queueless.queue.application;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.queueless.doctor.api.DoctorDirectory;
import com.queueless.doctor.api.DoctorDirectory.DoctorInfo;
import com.queueless.queue.domain.Queue;
import com.queueless.queue.domain.QueueDay;
import com.queueless.queue.domain.QueueToken;
import com.queueless.queue.domain.TokenAction;
import com.queueless.queue.domain.TokenStatus;
import com.queueless.queue.persistence.QueueRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.stereotype.Component;

/** Who may see a queue and what they may do with a token in it. Buttons and endpoints ask the same questions here. */
@Component
class QueueAccess {

    private final QueueRepository queues;
    private final DoctorDirectory doctors;

    QueueAccess(QueueRepository queues, DoctorDirectory doctors) {
        this.queues = queues;
        this.doctors = doctors;
    }

    /** The doctor behind the account, or null for everyone else. */
    DoctorInfo doctorOf(CurrentUser user) {
        return "DOCTOR".equals(user.role()) ? doctors.ofUser(user.userId()).orElseThrow(QueueAccess::notFound) : null;
    }

    /** Staff see the queues of their branch. A doctor sees their own and the shared ones of their department. */
    boolean covers(CurrentUser user, DoctorInfo self, Queue queue) {
        if (!user.coversBranch(queue.getBranchId())) {
            return false;
        }
        return self == null || self.id().equals(queue.getDoctorId())
                || (queue.getDoctorId() == null && self.departmentId().equals(queue.getDepartmentId()));
    }

    Queue open(CurrentUser user, UUID queueId) {
        return queues.findInTenant(queueId).filter(queue -> covers(user, doctorOf(user), queue))
                .orElseThrow(QueueAccess::notFound);
    }

    List<TokenAction> allowed(CurrentUser user, DoctorInfo self, QueueDay day, QueueToken token) {
        List<TokenAction> allowed = new ArrayList<>();
        if (day.getStatus() == QueueDay.Status.CLOSED) {
            return allowed;
        }
        for (TokenAction action : TokenAction.values()) {
            boolean waits = action == TokenAction.CALL && day.getStatus() == QueueDay.Status.PAUSED;
            if (!waits && user.may(action.permission()) && action.fits(token.getStatus())
                    && (!action.needsServingDoctor(token.getStatus()) || isServing(self, token))) {
                allowed.add(action);
            }
        }
        return allowed;
    }

    void require(CurrentUser user, QueueToken token, TokenAction action) {
        TokenStatus status = token.getStatus();
        if (!user.may(action.permission())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        if (!action.fits(status)) {
            throw new BusinessException(ErrorCode.INVALID_TRANSITION, "Token " + token.getCode() + " is "
                    + status.name().toLowerCase().replace('_', ' ') + ", so this is not possible.");
        }
        if (action.needsServingDoctor(status) && !isServing(doctorOf(user), token)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "Only the doctor seeing this patient can do this.");
        }
    }

    private static boolean isServing(DoctorInfo self, QueueToken token) {
        return self != null && self.id().equals(token.getServingDoctorId());
    }

    static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
