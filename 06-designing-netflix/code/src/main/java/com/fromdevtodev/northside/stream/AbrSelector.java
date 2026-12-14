package com.fromdevtodev.northside.stream;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;

/**
 * The player-side decision: which quality for the NEXT segment?
 *
 * Two inputs, as in the video: the throughput measured on the last segment and
 * how much video is already buffered. The rule is deliberately simple:
 * - if the buffer is nearly empty, take the lowest quality (degrade, do not stop);
 * - otherwise take the best quality whose bandwidth fits inside a safety share
 *   of the measured throughput.
 * Real players are more sophisticated; this is the idea, not a product.
 */
public final class AbrSelector {

    private final List<Rendition> ladder;
    private final double safety;
    private final Duration lowBuffer;

    public AbrSelector(List<Rendition> ladder, double safety, Duration lowBuffer) {
        if (ladder == null || ladder.isEmpty()) {
            throw new IllegalArgumentException("the ladder needs at least one rendition");
        }
        if (safety <= 0 || safety > 1) {
            throw new IllegalArgumentException("safety must be in (0, 1]");
        }
        this.ladder = ladder.stream().sorted(Comparator.comparingLong(Rendition::bandwidthBps)).toList();
        this.safety = safety;
        this.lowBuffer = lowBuffer;
    }

    public Rendition next(long measuredThroughputBps, Duration buffered) {
        Rendition lowest = ladder.get(0);
        if (buffered.compareTo(lowBuffer) < 0) {
            return lowest;
        }
        double budget = measuredThroughputBps * safety;
        Rendition best = lowest;
        for (Rendition r : ladder) {
            if (r.bandwidthBps() <= budget) {
                best = r;
            }
        }
        return best;
    }
}
