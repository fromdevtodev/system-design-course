package com.fromdevtodev.northside.billing;

/** The public interface of the Billing module. It changes rarely and is reviewed carefully. */
public interface BillingApi {
    /** Amount in cents, so that money never travels as a floating point number. */
    long priceOfCheckupInCents();
}
