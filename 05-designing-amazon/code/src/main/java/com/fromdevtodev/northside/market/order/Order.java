package com.fromdevtodev.northside.market.order;

import java.time.Instant;

/**
 * An order is a state plus the time it entered that state. Moving to a new state either succeeds,
 * is a harmless repeat of the current state, or is refused.
 */
public final class Order {

    private final long id;
    private OrderStatus status;
    private Instant updatedAt;

    public Order(long id, OrderStatus status, Instant updatedAt) {
        this.id = id;
        this.status = status;
        this.updatedAt = updatedAt;
    }

    public static Order created(long id, Instant now) {
        return new Order(id, OrderStatus.CREATED, now);
    }

    public long id() {
        return id;
    }

    public OrderStatus status() {
        return status;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * Moves to {@code target}.
     *
     * @return true if the state changed; false if the order was already in {@code target}
     *         (a repeated message, for example a duplicated payment notification, must not break anything)
     * @throws IllegalTransitionException if the move is forbidden
     */
    public boolean moveTo(OrderStatus target, Instant now) {
        if (status == target) {
            return false;
        }
        if (!status.canMoveTo(target)) {
            throw new IllegalTransitionException(id, status, target);
        }
        status = target;
        updatedAt = now;
        return true;
    }
}
