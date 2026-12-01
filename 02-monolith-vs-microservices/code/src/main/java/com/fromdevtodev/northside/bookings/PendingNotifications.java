package com.fromdevtodev.northside.bookings;

import com.fromdevtodev.northside.notifications.Notification;
import java.util.ArrayList;
import java.util.List;

/**
 * Confirmations that could not be sent yet. In production this would be a table (an outbox)
 * or a queue; here it is in memory so the example stays small.
 */
class PendingNotifications {

    private final List<Notification> pending = new ArrayList<>();

    synchronized void add(Notification n) {
        pending.add(n);
    }

    synchronized List<Notification> snapshot() {
        return List.copyOf(pending);
    }

    synchronized void remove(Notification n) {
        pending.remove(n);
    }

    synchronized int size() {
        return pending.size();
    }
}
