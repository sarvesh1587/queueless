package com.queueless.scheduling.api;

/**
 * Learns how long consultations take, as an exponentially weighted moving average: recent visits count more, and one
 * number per doctor and visit type is all that has to be stored.
 */
public final class ServiceTimes {

    /** Weight of the newest consultation. */
    private static final double ALPHA = 0.2;
    /** The configured duration counts as this many consultations, so a new doctor's estimate starts out sensible. */
    private static final int PRIOR_SAMPLES = 5;
    /** A consultation that was left open by mistake must not distort the average. */
    private static final int CLIP = 3;

    private ServiceTimes() {
    }

    public static double updated(double average, int samples, double observedSeconds, double configuredSeconds) {
        double clipped = Math.max(1, Math.min(observedSeconds, CLIP * configuredSeconds));
        return samples == 0 ? clipped : ALPHA * clipped + (1 - ALPHA) * average;
    }

    public static double expected(double average, int samples, double configuredSeconds) {
        return (samples * average + PRIOR_SAMPLES * configuredSeconds) / (samples + PRIOR_SAMPLES);
    }
}
