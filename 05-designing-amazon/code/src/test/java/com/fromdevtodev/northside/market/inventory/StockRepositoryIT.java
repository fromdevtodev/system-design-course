package com.fromdevtodev.northside.market.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import com.fromdevtodev.northside.market.order.OrderRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs against a real PostgreSQL (Testcontainers needs Docker). It tests behaviour under concurrency. */
@Testcontainers
@SpringBootTest
@TestPropertySource(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=file:sql/01-schema.sql",
        "market.sweeper.delay-ms=3600000"
})
class StockRepositoryIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    StockRepository stock;
    @Autowired
    OrderRepository orders;
    @Autowired
    JdbcClient jdbc;

    private long newProduct(int units) {
        return jdbc.sql("INSERT INTO product (name, price_cents, stock_available) VALUES ('test', 100, :u) RETURNING id")
                .param("u", units).query(Long.class).single();
    }

    @Test
    void twentyBuyersFiveUnitsNeverOversell() throws Exception {
        long product = newProduct(5);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        AtomicInteger sold = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long orderId = orders.create();
            Callable<Void> buyer = () -> {
                try {
                    stock.reserve(product, orderId, 1, Duration.ofMinutes(10));
                    sold.incrementAndGet();
                } catch (SoldOutException e) {
                    soldOut.incrementAndGet();
                }
                return null;
            };
            futures.add(pool.submit(buyer));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();
        assertEquals(5, sold.get());
        assertEquals(15, soldOut.get());
        assertEquals(0, stock.available(product));
    }

    @Test
    void expiredReservationsGiveTheirUnitsBack() {
        long product = newProduct(1);
        long orderId = orders.create();
        stock.reserve(product, orderId, 1, Duration.ofSeconds(-1)); // already expired
        assertEquals(0, stock.available(product));
        assertEquals(1, stock.releaseExpired());
        assertEquals(1, stock.available(product));
        assertEquals(0, stock.releaseExpired()); // safe to repeat
    }

    @Test
    void confirmFailsAfterExpiry() {
        long product = newProduct(1);
        long orderId = orders.create();
        stock.reserve(product, orderId, 1, Duration.ofSeconds(-1));
        assertTrue(!stock.confirm(orderId));
    }
}
