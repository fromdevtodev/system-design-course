package com.fromdevtodev.northside.chat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mailbox of one user: messages stay here until the phone confirms them.
 * It is in memory in this chapter. A real one must be durable (see section 7 of the README).
 */
final class Mailbox {

    private final Map<String, Envelope> waiting = new LinkedHashMap<>();

    private static String key(String conversation, String messageId) {
        return conversation + "|" + messageId;
    }

    synchronized void add(Envelope envelope) {
        waiting.putIfAbsent(key(envelope.message().conversation(), envelope.message().id()), envelope);
    }

    synchronized boolean remove(String conversation, String messageId) {
        return waiting.remove(key(conversation, messageId)) != null;
    }

    /** Everything not yet confirmed, ordered by conversation and then by number. */
    synchronized List<Envelope> pending() {
        List<Envelope> out = new ArrayList<>(waiting.values());
        out.sort(Comparator.comparing((Envelope e) -> e.message().conversation()).thenComparingLong(Envelope::seq));
        return out;
    }

    synchronized int size() {
        return waiting.size();
    }
}
