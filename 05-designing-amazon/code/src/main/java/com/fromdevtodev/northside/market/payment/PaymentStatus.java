package com.fromdevtodev.northside.market.payment;

/** What the external provider tells us about one payment. UNKNOWN means we could not find out. */
public enum PaymentStatus {
    SUCCEEDED, FAILED, PROCESSING, UNKNOWN
}
