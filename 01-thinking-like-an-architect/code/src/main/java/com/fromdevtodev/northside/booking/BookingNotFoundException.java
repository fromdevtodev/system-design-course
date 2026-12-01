package com.fromdevtodev.northside.booking;

/** There is no active booking with the given id. */
public class BookingNotFoundException extends RuntimeException {

    public BookingNotFoundException(long id) {
        super("No active booking with id " + id);
    }
}
