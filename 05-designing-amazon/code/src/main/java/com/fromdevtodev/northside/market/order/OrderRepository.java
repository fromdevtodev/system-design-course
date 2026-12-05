package com.fromdevtodev.northside.market.order;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {

    private final JdbcClient jdbc;

    public OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long create() {
        return jdbc.sql("INSERT INTO customer_order DEFAULT VALUES RETURNING id").query(Long.class).single();
    }

    public OrderStatus statusOf(long orderId) {
        return OrderStatus.valueOf(jdbc.sql("SELECT status FROM customer_order WHERE id = :id")
                .param("id", orderId).query(String.class).single());
    }

    /**
     * Moves an order between two states. The code refuses forbidden moves; the WHERE clause refuses a move
     * from a state the order is no longer in (a compare-and-set, so two late messages cannot both win).
     *
     * @return true if this call changed the state; false if the order was no longer in {@code from}
     */
    public boolean move(long orderId, OrderStatus from, OrderStatus to) {
        if (!from.canMoveTo(to)) {
            throw new IllegalTransitionException(orderId, from, to);
        }
        return jdbc.sql("""
                UPDATE customer_order SET status = :to, updated_at = now()
                WHERE id = :id AND status = :from
                """)
                .param("to", to.name()).param("from", from.name()).param("id", orderId)
                .update() > 0;
    }
}
