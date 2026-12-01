package com.fromdevtodev.northside.booking;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/bookings")
class BookingController {

    private final BookingService service;

    BookingController(BookingService service) {
        this.service = service;
    }

    /** 201 Created when the slot was free; 409 Conflict (see {@link BookingExceptionHandler}) when it was just taken. */
    @PostMapping
    ResponseEntity<Booking> book(@Valid @RequestBody BookingRequest request) {
        Booking booking = service.book(request);
        return ResponseEntity.created(URI.create("/bookings/" + booking.id())).body(booking);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> cancel(@PathVariable long id) {
        service.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
