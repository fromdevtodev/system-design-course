package com.fromdevtodev.northside.chat;

import java.time.Duration;
import java.util.random.RandomGenerator;

/** Waiting time before retry number {@code attempt} (0, 1, 2, ...). */
public final class Backoff {

    private Backoff() {
    }

    /** base * 2^attempt, never above cap. No randomness: every client waits the same time. */
    public static Duration exponential(int attempt, Duration base, Duration cap) {
        long millis = base.toMillis() << Math.min(attempt, 30);
        return Duration.ofMillis(Math.min(millis, cap.toMillis()));
    }

    /** "Full jitter": a random time between zero and the exponential value. */
    public static Duration fullJitter(int attempt, Duration base, Duration cap, RandomGenerator random) {
        long top = exponential(attempt, base, cap).toMillis();
        return Duration.ofMillis(top == 0 ? 0 : random.nextLong(top + 1));
    }
}
