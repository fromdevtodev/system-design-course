package com.fromdevtodev.northside.db.booking;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fromdevtodev.northside.db.limits.QueryLimits;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class BookingController {

    private final BookingRepository bookings;

    public BookingController(BookingRepository bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/patients/{id}/bookings")
    public List<Booking> forPatient(@PathVariable long id,
                                    @RequestParam(required = false) Integer size,
                                    @RequestParam(required = false) Integer offset) {
        return bookings.forPatient(id, QueryLimits.pageSize(size), QueryLimits.offset(offset));
    }

    @GetMapping("/doctors/{id}/bookings")
    public List<Booking> forDoctor(@PathVariable long id,
                                   @RequestParam Instant from,
                                   @RequestParam Instant to,
                                   @RequestParam(required = false) Integer size) {
        QueryLimits.checkRange(from, to);
        return bookings.forDoctor(id, from, to, QueryLimits.pageSize(size));
    }

    public record NewBooking(long patientId, long slotId, String reason) {
    }

    @PostMapping("/bookings")
    public ResponseEntity<Map<String, Long>> create(@RequestBody NewBooking body) {
        long id = bookings.create(body.patientId(), body.slotId(), body.reason());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id));
    }

    @ExceptionHandler(SlotTakenException.class)
    public ResponseEntity<Map<String, String>> slotTaken(SlotTakenException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
