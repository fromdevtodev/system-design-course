package com.fromdevtodev.northside.market.payment;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The idea of an idempotency key: the same key returns the saved result of the first request instead of
 * charging again. This is an in-memory illustration; a real system stores the result durably, expires keys,
 * and rejects a key reused with different parameters. The full treatment is a later episode.
 */
public final class IdempotentCharges {

    private final ConcurrentHashMap<String, String> results = new ConcurrentHashMap<>();

    /** Runs {@code charge} at most once per key (even with concurrent calls) and returns its saved result. */
    public String charge(String idempotencyKey, Supplier<String> charge) {
        return results.computeIfAbsent(idempotencyKey, k -> charge.get());
    }
}
