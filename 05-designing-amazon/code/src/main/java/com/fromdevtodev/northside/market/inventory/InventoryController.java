package com.fromdevtodev.northside.market.inventory;

import java.time.Duration;
import java.util.Map;

import com.fromdevtodev.northside.market.order.OrderRepository;
import com.fromdevtodev.northside.market.order.OrderStatus;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class InventoryController {

    /** Illustrative: ten minutes. */
    static final Duration RESERVATION_TTL = Duration.ofMinutes(10);

    private final StockRepository stock;
    private final OrderRepository orders;

    public InventoryController(StockRepository stock, OrderRepository orders) {
        this.stock = stock;
        this.orders = orders;
    }

    public record ReserveRequest(int quantity) {
    }

    /** Starts a checkout: creates an order and reserves stock for it. 409 if it just sold out. */
    @PostMapping("/products/{id}/checkout")
    public ResponseEntity<Map<String, Long>> checkout(@PathVariable long id, @RequestBody ReserveRequest body) {
        long orderId = orders.create();
        long reservationId;
        try {
            reservationId = stock.reserve(id, orderId, Math.max(1, body.quantity()), RESERVATION_TTL);
        } catch (SoldOutException e) {
            orders.move(orderId, OrderStatus.CREATED, OrderStatus.CANCELLED); // do not leave an orphan order
            throw e;
        }
        orders.move(orderId, OrderStatus.CREATED, OrderStatus.PENDING_PAYMENT);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("orderId", orderId, "reservationId", reservationId));
    }

    @ExceptionHandler(SoldOutException.class)
    public ResponseEntity<Map<String, String>> soldOut(SoldOutException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
