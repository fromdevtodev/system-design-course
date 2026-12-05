package com.fromdevtodev.northside.market.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.EnumSet;

import org.junit.jupiter.api.Test;

class OrderStatusTest {

    private static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");

    @Test
    void forwardPathIsAllowed() {
        assertTrue(OrderStatus.CREATED.canMoveTo(OrderStatus.PENDING_PAYMENT));
        assertTrue(OrderStatus.PENDING_PAYMENT.canMoveTo(OrderStatus.PAID));
        assertTrue(OrderStatus.PAID.canMoveTo(OrderStatus.PREPARED));
        assertTrue(OrderStatus.PREPARED.canMoveTo(OrderStatus.SHIPPED));
    }

    @Test
    void cancellationIsPossibleUntilShipped() {
        for (OrderStatus s : EnumSet.of(OrderStatus.CREATED, OrderStatus.PENDING_PAYMENT, OrderStatus.PAID, OrderStatus.PREPARED)) {
            assertTrue(s.canMoveTo(OrderStatus.CANCELLED), s + " should be cancellable");
        }
        assertFalse(OrderStatus.SHIPPED.canMoveTo(OrderStatus.CANCELLED));
    }

    @Test
    void finalStatesNeverChange() {
        assertTrue(OrderStatus.SHIPPED.isFinal());
        assertTrue(OrderStatus.CANCELLED.isFinal());
        assertFalse(OrderStatus.PAID.isFinal());
    }

    @Test
    void nothingGoesBackwardsAndNothingSkips() {
        assertFalse(OrderStatus.SHIPPED.canMoveTo(OrderStatus.CREATED));
        assertFalse(OrderStatus.CANCELLED.canMoveTo(OrderStatus.PAID));
        assertFalse(OrderStatus.PAID.canMoveTo(OrderStatus.PENDING_PAYMENT));
        assertFalse(OrderStatus.CREATED.canMoveTo(OrderStatus.PAID));
    }

    @Test
    void orderRefusesForbiddenMoves() {
        Order order = new Order(1, OrderStatus.SHIPPED, T0);
        assertThrows(IllegalTransitionException.class, () -> order.moveTo(OrderStatus.CREATED, T0.plusSeconds(1)));
        assertEquals(OrderStatus.SHIPPED, order.status());
    }

    @Test
    void repeatingTheCurrentStateIsAHarmlessNoOp() {
        Order order = Order.created(1, T0);
        assertTrue(order.moveTo(OrderStatus.PENDING_PAYMENT, T0.plusSeconds(1)));
        assertTrue(order.moveTo(OrderStatus.PAID, T0.plusSeconds(2)));
        // the provider notifies us twice
        assertFalse(order.moveTo(OrderStatus.PAID, T0.plusSeconds(3)));
        assertEquals(T0.plusSeconds(2), order.updatedAt());
    }

    @Test
    void aLatePaymentCannotResurrectACancelledOrder() {
        Order order = new Order(2, OrderStatus.CANCELLED, T0);
        assertThrows(IllegalTransitionException.class, () -> order.moveTo(OrderStatus.PAID, T0.plusSeconds(60)));
    }
}
