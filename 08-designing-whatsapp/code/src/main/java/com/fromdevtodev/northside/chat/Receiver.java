package com.fromdevtodev.northside.chat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The receiving phone. It shows each message once and in order inside its conversation, and it
 * always returns the id to confirm, even for a message it has already seen.
 */
public final class Receiver {

    private final Set<String> seen = new HashSet<>();
    private final Map<String, Long> next = new HashMap<>();
    private final Map<String, TreeMap<Long, Envelope>> held = new HashMap<>();
    private final List<String> shown = new ArrayList<>();
    private int duplicates;

    /** Handles one delivery and returns the id to confirm to the server (never skipped). */
    public String onEnvelope(Envelope e) {
        String conv = e.message().conversation();
        String key = conv + "|" + e.message().id();
        if (!seen.add(key)) {
            duplicates++;
            return e.message().id();
        }
        held.computeIfAbsent(conv, k -> new TreeMap<>()).put(e.seq(), e);
        long expected = next.getOrDefault(conv, 1L);
        TreeMap<Long, Envelope> queue = held.get(conv);
        while (queue.containsKey(expected)) {
            Envelope ready = queue.remove(expected);
            shown.add(conv + " #" + ready.seq() + " " + ready.message().text());
            expected++;
        }
        next.put(conv, expected);
        return e.message().id();
    }

    /** What the person sees, in order. */
    public List<String> shown() {
        return List.copyOf(shown);
    }

    /** Messages held back because an earlier number has not arrived yet. */
    public int heldBack() {
        return held.values().stream().mapToInt(Map::size).sum();
    }

    public int duplicatesIgnored() {
        return duplicates;
    }
}
