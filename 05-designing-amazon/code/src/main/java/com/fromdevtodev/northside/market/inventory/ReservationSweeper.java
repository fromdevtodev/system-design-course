package com.fromdevtodev.northside.market.inventory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cleans up after the shoppers who walked away. The interval is illustrative. */
@Component
public class ReservationSweeper {

    private final StockRepository stock;

    public ReservationSweeper(StockRepository stock) {
        this.stock = stock;
    }

    @Scheduled(fixedDelayString = "${market.sweeper.delay-ms:30000}")
    public void sweep() {
        stock.releaseExpired();
    }
}
