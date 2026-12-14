package com.fromdevtodev.northside.stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class EdgeCacheTest {

    private static final int VIEWERS = 200;

    /** A slow origin: the delay is what lets many viewers pile up on the same cold segment. */
    private static byte[] slowOrigin(String segment) {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return segment.getBytes();
    }

    /** All viewers ask for the same segment at the same instant. Returns the origin fetch count. */
    private static long premiere(EdgeCache cache) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(VIEWERS);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<byte[]>> results = new ArrayList<>();
        for (int i = 0; i < VIEWERS; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return cache.get("seg-001.ts");
            }));
        }
        go.countDown();
        for (Future<byte[]> f : results) {
            assertEquals("seg-001.ts", new String(f.get(10, TimeUnit.SECONDS)));
        }
        pool.shutdown();
        return cache.originFetches();
    }

    @Test
    void withoutCollapsingTheColdSegmentStormsTheOrigin() throws Exception {
        long fetches = premiere(new EdgeCache(EdgeCacheTest::slowOrigin, false));
        assertTrue(fetches > VIEWERS / 2, "expected a herd, got " + fetches + " origin fetches");
    }

    @Test
    void withCollapsingTheOriginIsAskedOnce() throws Exception {
        long fetches = premiere(new EdgeCache(EdgeCacheTest::slowOrigin, true));
        assertEquals(1, fetches);
    }

    @Test
    void secondRoundIsAllHits() throws Exception {
        EdgeCache cache = new EdgeCache(EdgeCacheTest::slowOrigin, true);
        cache.get("seg-001.ts");
        for (int i = 0; i < 99; i++) {
            cache.get("seg-001.ts");
        }
        assertEquals(1, cache.originFetches());
        assertEquals(0.99, cache.hitRatio(), 1e-9);
    }
}
