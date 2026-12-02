package com.fromdevtodev.northside.scaling.session;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * State kept in this instance's memory. Fast and simple, and invisible to every other instance:
 * behind a load balancer, a second request may land where this map is empty.
 */
@Component
@Profile("!redis")
public class InMemorySessionStore implements SessionStore {

    private record Entry(String patient, List<String> cart) {}

    private final Map<String, Entry> sessions = new ConcurrentHashMap<>();

    @Override
    public String create(String patient) {
        String id = UUID.randomUUID().toString();
        sessions.put(id, new Entry(patient, new CopyOnWriteArrayList<>()));
        return id;
    }

    @Override
    public Optional<PatientSession> find(String id) {
        Entry entry = sessions.get(id);
        return entry == null ? Optional.empty() : Optional.of(new PatientSession(entry.patient(), entry.cart()));
    }

    @Override
    public boolean addToCart(String id, String slot) {
        Entry entry = sessions.get(id);
        if (entry == null) {
            return false;
        }
        entry.cart().add(slot);
        return true;
    }
}
