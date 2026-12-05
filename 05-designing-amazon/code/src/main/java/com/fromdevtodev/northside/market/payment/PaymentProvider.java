package com.fromdevtodev.northside.market.payment;

/** The boundary with the external provider: we ask, and it answers, possibly late. */
public interface PaymentProvider {

    /** Asks the provider for the current status of the payment of one order. */
    PaymentStatus statusOf(long orderId);
}
