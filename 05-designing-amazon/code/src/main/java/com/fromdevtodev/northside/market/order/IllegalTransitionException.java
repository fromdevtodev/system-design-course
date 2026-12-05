package com.fromdevtodev.northside.market.order;

public class IllegalTransitionException extends RuntimeException {
    public IllegalTransitionException(long orderId, OrderStatus from, OrderStatus to) {
        super("order " + orderId + ": " + from + " -> " + to + " is not allowed");
    }
}
