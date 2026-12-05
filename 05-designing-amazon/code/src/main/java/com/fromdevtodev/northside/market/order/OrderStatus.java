package com.fromdevtodev.northside.market.order;

import java.util.EnumSet;
import java.util.Set;

/**
 * The states of an order and the moves between them. The table of allowed moves is the design:
 * everything not listed here is forbidden.
 */
public enum OrderStatus {
    CREATED, PENDING_PAYMENT, PAID, PREPARED, SHIPPED, CANCELLED;

    /** States that can be reached directly from this one. */
    public Set<OrderStatus> next() {
        return switch (this) {
            case CREATED -> EnumSet.of(PENDING_PAYMENT, CANCELLED);
            case PENDING_PAYMENT -> EnumSet.of(PAID, CANCELLED);
            case PAID -> EnumSet.of(PREPARED, CANCELLED);
            case PREPARED -> EnumSet.of(SHIPPED, CANCELLED);
            case SHIPPED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canMoveTo(OrderStatus target) {
        return next().contains(target);
    }

    /** Terminal states never change again. */
    public boolean isFinal() {
        return next().isEmpty();
    }
}
