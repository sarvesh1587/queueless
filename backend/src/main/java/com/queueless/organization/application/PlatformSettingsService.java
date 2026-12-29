package com.queueless.organization.application;

import com.queueless.audit.api.AuditRecorder;
import com.queueless.organization.api.PlatformSettings;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlatformSettingsService implements PlatformSettings {

    private final JdbcClient jdbc;
    private final AuditRecorder audit;

    PlatformSettingsService(JdbcClient jdbc, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public Values current() {
        return jdbc.sql("""
                SELECT applications_open, booking_horizon_days, reminder_lead_hours, offer_minutes, version
                FROM platform_settings
                """).query(Values.class).single();
    }

    @Transactional
    @PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
    public Values update(CurrentUser user, Values wanted) {
        int changed = jdbc.sql("""
                UPDATE platform_settings SET applications_open = ?, booking_horizon_days = ?, reminder_lead_hours = ?,
                       offer_minutes = ?, version = version + 1, updated_at = now()
                WHERE version = ?
                """).params(wanted.applicationsOpen(), wanted.bookingHorizonDays(), wanted.reminderLeadHours(),
                wanted.offerMinutes(), wanted.version()).update();
        if (changed == 0) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        audit.record(user.userId(), "PLATFORM_SETTINGS_CHANGED", "PLATFORM", null);
        return current();
    }
}
