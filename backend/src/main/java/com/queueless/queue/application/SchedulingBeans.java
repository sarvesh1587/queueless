package com.queueless.queue.application;

import com.queueless.scheduling.api.ReplayWaitTimeEstimator;
import com.queueless.scheduling.api.WaitTimeEstimator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class SchedulingBeans {

    /** The one place that chooses how waiting times are predicted. */
    @Bean
    WaitTimeEstimator waitTimeEstimator() {
        return new ReplayWaitTimeEstimator();
    }
}
