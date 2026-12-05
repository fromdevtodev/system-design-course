package com.fromdevtodev.northside.market.inventory;

/** The conditional update changed zero rows: there is not enough stock. An honest answer, not an error. */
public class SoldOutException extends RuntimeException {
    public SoldOutException(long productId) {
        super("product " + productId + " is sold out");
    }
}
