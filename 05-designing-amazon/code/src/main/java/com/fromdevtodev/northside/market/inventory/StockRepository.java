package com.fromdevtodev.northside.market.inventory;

import java.time.Duration;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inventory with reservations. The invariant (stock never below zero) is enforced by one conditional
 * UPDATE: the condition and the change travel together, so there is no gap between "check" and "change".
 */
@Repository
public class StockRepository {

    private final JdbcClient jdbc;

    public StockRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Reserves {@code quantity} units for an order for a limited time.
     *
     * @return the reservation id
     * @throws SoldOutException if there is not enough stock (the UPDATE changed zero rows)
     */
    @Transactional
    public long reserve(long productId, long orderId, int quantity, Duration ttl) {
        int changed = jdbc.sql("""
                UPDATE product
                SET stock_available = stock_available - :quantity
                WHERE id = :productId AND stock_available >= :quantity
                """)
                .param("quantity", quantity)
                .param("productId", productId)
                .update();
        if (changed == 0) {
            throw new SoldOutException(productId);
        }
        return jdbc.sql("""
                INSERT INTO reservation (product_id, order_id, quantity, expires_at)
                VALUES (:productId, :orderId, :quantity, now() + make_interval(secs => :ttlSeconds))
                RETURNING id
                """)
                .param("productId", productId)
                .param("orderId", orderId)
                .param("quantity", quantity)
                .param("ttlSeconds", (double) ttl.toSeconds())
                .query(Long.class)
                .single();
    }

    /**
     * Turns the active, unexpired reservation of an order into a sale.
     *
     * @return false if there was nothing to confirm (it expired or was released). Then the caller must decide:
     *         try to reserve again, or refund. A payment can arrive after the reservation expired.
     */
    @Transactional
    public boolean confirm(long orderId) {
        return jdbc.sql("""
                UPDATE reservation SET status = 'CONFIRMED'
                WHERE order_id = :orderId AND status = 'ACTIVE' AND expires_at > now()
                """)
                .param("orderId", orderId)
                .update() > 0;
    }

    /** Gives the units of an order's active reservation back (cancelled order). Safe to repeat. */
    @Transactional
    public int releaseOrder(long orderId) {
        return jdbc.sql("""
                WITH released AS (
                    UPDATE reservation SET status = 'RELEASED'
                    WHERE order_id = :orderId AND status = 'ACTIVE'
                    RETURNING product_id, quantity)
                UPDATE product p SET stock_available = p.stock_available + r.total
                FROM (SELECT product_id, sum(quantity) AS total FROM released GROUP BY product_id) r
                WHERE p.id = r.product_id
                """)
                .param("orderId", orderId)
                .update();
    }

    /** Gives back every unit held by an expired reservation. Run it periodically. Safe to repeat. */
    @Transactional
    public int releaseExpired() {
        return jdbc.sql("""
                WITH released AS (
                    UPDATE reservation SET status = 'RELEASED'
                    WHERE status = 'ACTIVE' AND expires_at <= now()
                    RETURNING product_id, quantity)
                UPDATE product p SET stock_available = p.stock_available + r.total
                FROM (SELECT product_id, sum(quantity) AS total FROM released GROUP BY product_id) r
                WHERE p.id = r.product_id
                """)
                .update();
    }

    public int available(long productId) {
        return jdbc.sql("SELECT stock_available FROM product WHERE id = :id")
                .param("id", productId).query(Integer.class).single();
    }
}
