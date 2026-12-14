package com.fromdevtodev.northside.stream;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * A toy edge cache for video segments.
 *
 * - hit: the segment is already stored, the origin is never asked;
 * - miss: ask the origin once and store the answer;
 * - collapsing (optional): while one fetch for a segment is in flight, every other
 *   request for the same segment waits for that fetch instead of starting its own.
 *
 * Without collapsing, a thousand viewers asking for the same cold segment at the same
 * instant produce a thousand origin fetches (the thundering herd).
 */
public final class EdgeCache {

    private final Function<String, byte[]> origin;
    private final boolean collapsing;
    private final ConcurrentHashMap<String, byte[]> stored = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CompletableFuture<byte[]>> inFlight = new ConcurrentHashMap<>();
    private final AtomicLong originFetches = new AtomicLong();
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong requests = new AtomicLong();

    public EdgeCache(Function<String, byte[]> origin, boolean collapsing) {
        this.origin = origin;
        this.collapsing = collapsing;
    }

    public byte[] get(String segment) {
        requests.incrementAndGet();
        byte[] cached = stored.get(segment);
        if (cached != null) {
            hits.incrementAndGet();
            return cached;
        }
        if (!collapsing) {
            return fetchAndStore(segment);
        }
        CompletableFuture<byte[]> mine = new CompletableFuture<>();
        CompletableFuture<byte[]> existing = inFlight.putIfAbsent(segment, mine);
        if (existing != null) {
            return existing.join();                    // wait for the fetch already in flight
        }
        try {
            byte[] late = stored.get(segment);         // a fetch may have finished between my check and my claim
            if (late != null) {
                hits.incrementAndGet();
                mine.complete(late);
                return late;
            }
            byte[] bytes = fetchAndStore(segment);     // I am the one who asks the origin
            mine.complete(bytes);
            return bytes;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(segment, mine);
        }
    }

    private byte[] fetchAndStore(String segment) {
        originFetches.incrementAndGet();
        byte[] bytes = origin.apply(segment);
        stored.put(segment, bytes);
        return bytes;
    }

    public long originFetches() {
        return originFetches.get();
    }

    /** Share of requests answered without asking the origin, between 0 and 1. */
    public double hitRatio() {
        long total = requests.get();
        return total == 0 ? 0.0 : (double) hits.get() / total;
    }
}
