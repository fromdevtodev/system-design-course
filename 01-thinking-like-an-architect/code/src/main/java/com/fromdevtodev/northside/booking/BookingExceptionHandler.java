package com.fromdevtodev.northside.booking;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** A rejection is an outcome, not a crash: each expected failure gets a clear, specific response. */
@RestControllerAdvice
class BookingExceptionHandler {

    @ExceptionHandler(SlotAlreadyBookedException.class)
    ProblemDetail slotAlreadyBooked(SlotAlreadyBookedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Slot just taken");
        return problem;
    }

    @ExceptionHandler(BookingNotFoundException.class)
    ProblemDetail notFound(BookingNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Booking not found");
        return problem;
    }
}
