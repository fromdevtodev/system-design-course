package com.fromdevtodev.northside.market.order;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.LongConsumer;

import com.fromdevtodev.northside.market.payment.PaymentProvider;
import com.fromdevtodev.northside.market.payment.PaymentStatus;

/**
 * Finds orders that have been pending payment for too long and settles them according to what the provider says.
 * Safe to run repeatedly: a repeated result does not change an order that already moved.
 */
public final class Reconciler {

    private final PaymentProvider provider;
    private final Duration threshold;
    private final LongConsumer releaseStock;

    /**
     * @param threshold    how old a pending order must be before we ask about it (illustrative: a few minutes)
     * @param releaseStock called with the order id when an order is cancelled, so its reservation is released
     */
    public Reconciler(PaymentProvider provider, Duration threshold, LongConsumer releaseStock) {
        this.provider = provider;
        this.threshold = threshold;
        this.releaseStock = releaseStock;
    }

    /** @return how many orders changed state */
    public int run(List<Order> orders, Instant now) {
        int changed = 0;
        for (Order order : orders) {
            if (order.status() != OrderStatus.PENDING_PAYMENT) {
                continue;
            }
            if (Duration.between(order.updatedAt(), now).compareTo(threshold) < 0) {
                continue; // young enough: the provider may simply be slow
            }
            PaymentStatus answer = provider.statusOf(order.id());
            switch (answer) {
                case SUCCEEDED -> changed += order.moveTo(OrderStatus.PAID, now) ? 1 : 0;
                case FAILED -> {
                    if (order.moveTo(OrderStatus.CANCELLED, now)) {
                        releaseStock.accept(order.id());
                        changed++;
                    }
                }
                case PROCESSING, UNKNOWN -> { /* leave it pending; a human looks at the ones that stay here */ }
            }
        }
        return changed;
    }
}
