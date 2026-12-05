package com.fromdevtodev.northside.market.order;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fromdevtodev.northside.market.payment.PaymentStatus;

import org.junit.jupiter.api.Test;

class ReconcilerTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:30:00Z");

    private static Order pending(long id, int minutesOld) {
        return new Order(id, OrderStatus.PENDING_PAYMENT, NOW.minus(Duration.ofMinutes(minutesOld)));
    }

    @Test
    void settlesOldPendingOrdersAccordingToTheProvider() {
        Order paid = pending(1, 20);
        Order failed = pending(2, 20);
        Order slow = pending(3, 20);
        Order young = pending(4, 1);
        List<Long> released = new ArrayList<>();
        Map<Long, PaymentStatus> answers = Map.of(1L, PaymentStatus.SUCCEEDED, 2L, PaymentStatus.FAILED,
                3L, PaymentStatus.PROCESSING, 4L, PaymentStatus.SUCCEEDED);
        Reconciler reconciler = new Reconciler(id -> answers.get(id), Duration.ofMinutes(10), released::add);

        int changed = reconciler.run(List.of(paid, failed, slow, young), NOW);

        assertEquals(2, changed);
        assertEquals(OrderStatus.PAID, paid.status());
        assertEquals(OrderStatus.CANCELLED, failed.status());
        assertEquals(List.of(2L), released);                 // only the cancelled order gives its stock back
        assertEquals(OrderStatus.PENDING_PAYMENT, slow.status());   // still processing: leave it
        assertEquals(OrderStatus.PENDING_PAYMENT, young.status());  // too young: the provider may be slow
    }

    @Test
    void runningTwiceChangesNothingTheSecondTime() {
        Order order = pending(1, 20);
        List<Long> released = new ArrayList<>();
        Reconciler reconciler = new Reconciler(id -> PaymentStatus.FAILED, Duration.ofMinutes(10), released::add);
        assertEquals(1, reconciler.run(List.of(order), NOW));
        assertEquals(0, reconciler.run(List.of(order), NOW.plusSeconds(60)));
        assertEquals(List.of(1L), released);                 // released once, not twice
    }

    @Test
    void unknownAnswerLeavesTheOrderForAHuman() {
        Order order = pending(1, 120);
        Reconciler reconciler = new Reconciler(id -> PaymentStatus.UNKNOWN, Duration.ofMinutes(10), id -> { });
        assertEquals(0, reconciler.run(List.of(order), NOW));
        assertEquals(OrderStatus.PENDING_PAYMENT, order.status());
    }
}
