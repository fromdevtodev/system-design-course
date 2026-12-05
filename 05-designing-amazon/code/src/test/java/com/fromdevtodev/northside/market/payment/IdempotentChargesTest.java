package com.fromdevtodev.northside.market.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class IdempotentChargesTest {

    @Test
    void theSameKeyChargesOnlyOnce() throws Exception {
        IdempotentCharges charges = new IdempotentCharges();
        AtomicInteger realCharges = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < 8; i++) { // the shopper presses Pay again and again
            results.add(pool.submit(() -> charges.charge("order-42-attempt-1", () -> "charge-" + realCharges.incrementAndGet())));
        }
        for (Future<String> r : results) {
            assertEquals("charge-1", r.get());
        }
        pool.shutdown();
        assertEquals(1, realCharges.get());
    }

    @Test
    void differentKeysChargeSeparately() {
        IdempotentCharges charges = new IdempotentCharges();
        AtomicInteger n = new AtomicInteger();
        charges.charge("a", () -> "x" + n.incrementAndGet());
        charges.charge("b", () -> "x" + n.incrementAndGet());
        assertEquals(2, n.get());
    }
}
