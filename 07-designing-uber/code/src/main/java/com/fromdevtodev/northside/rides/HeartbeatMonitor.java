package com.fromdevtodev.northside.rides;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Application-level heartbeat: every connection sends a small signal every few seconds.
 * When the signal stops for longer than the limit, the peer is considered lost.
 */
public final class HeartbeatMonitor {

    private final Duration limit;
    private final Map<String, Instant> lastSeen = new ConcurrentHashMap<>();

    public HeartbeatMonitor(Duration limit) {
        this.limit = limit;
    }

    public void beat(String peerId, Instant now) {
        lastSeen.put(peerId, now);
    }

    public boolean isLost(String peerId, Instant now) {
        Instant seen = lastSeen.get(peerId);
        return seen == null || Duration.between(seen, now).compareTo(limit) > 0;
    }

    public List<String> lostPeers(Instant now) {
        List<String> lost = new ArrayList<>();
        for (Map.Entry<String, Instant> e : lastSeen.entrySet()) {
            if (Duration.between(e.getValue(), now).compareTo(limit) > 0) {
                lost.add(e.getKey());
            }
        }
        return lost;
    }
}
