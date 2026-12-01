package com.fromdevtodev.northside.billing.internal;

import com.fromdevtodev.northside.billing.BillingApi;
import org.springframework.stereotype.Component;

@Component
class FixedPriceBilling implements BillingApi {
    @Override
    public long priceOfCheckupInCents() {
        return 6_000;
    }
}
