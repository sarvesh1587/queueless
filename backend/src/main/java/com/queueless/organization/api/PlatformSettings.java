package com.queueless.organization.api;

import java.time.Duration;

public interface PlatformSettings {

    Values current();

    record Values(boolean applicationsOpen, int bookingHorizonDays, int reminderLeadHours, int offerMinutes,
                  int version) {

        public Duration reminderLead() {
            return Duration.ofHours(reminderLeadHours);
        }

        public Duration offerTime() {
            return Duration.ofMinutes(offerMinutes);
        }
    }
}
