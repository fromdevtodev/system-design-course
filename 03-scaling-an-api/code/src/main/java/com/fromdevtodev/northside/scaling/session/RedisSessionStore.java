package com.fromdevtodev.northside.scaling.session;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * State kept in a shared store with an expiry time. Every instance reads and writes the same place,
 * so any instance can serve any request. The state did not disappear: it moved, and Redis is now a
 * piece that must be fast, available and safe.
 */
@Component
@Profile("redis")
public class RedisSessionStore implements SessionStore {

    private static final Duration TTL = Duration.ofMinutes(30);
    private static final String SEPARATOR = "|";

    private final StringRedisTemplate redis;

    public RedisSessionStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private static String key(String id) {
        return "session:" + id;
    }

    @Override
    public String create(String patient) {
        String id = UUID.randomUUID().toString();
        redis.opsForHash().putAll(key(id), Map.of("patient", patient, "cart", ""));
        redis.expire(key(id), TTL);
        return id;
    }

    @Override
    public Optional<PatientSession> find(String id) {
        Map<Object, Object> fields = redis.opsForHash().entries(key(id));
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        String cart = String.valueOf(fields.get("cart"));
        List<String> slots = cart.isEmpty() ? List.of() : List.of(cart.split("\\" + SEPARATOR));
        return Optional.of(new PatientSession(String.valueOf(fields.get("patient")), slots));
    }

    @Override
    public boolean addToCart(String id, String slot) {
        if (!Boolean.TRUE.equals(redis.hasKey(key(id)))) {
            return false;
        }
        List<String> slots = new ArrayList<>(find(id).map(PatientSession::cart).orElse(List.of()));
        slots.add(slot);
        redis.opsForHash().put(key(id), "cart", String.join(SEPARATOR, slots));
        redis.expire(key(id), TTL); // a session that is used stays alive
        return true;
    }
}
