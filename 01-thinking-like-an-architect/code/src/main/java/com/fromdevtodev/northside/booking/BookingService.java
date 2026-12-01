package com.fromdevtodev.northside.booking;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The booking flow from the video: check whether the slot is free, then save the booking.
 *
 * <p>The flow is the same whether or not the database has the partial unique index. What changes is
 * what the database does when two requests reach the write step together:
 * <ul>
 *   <li>without the index, both writes succeed and the slot is double booked;</li>
 *   <li>with the index, the second write is refused and becomes {@link SlotAlreadyBookedException}.</li>
 * </ul>
 *
 * <p>{@code @Transactional} uses PostgreSQL's default isolation level, READ COMMITTED. It gives the
 * check and the write one place to live, but it does not stop two transactions from both reading
 * the slot as free.
 */
@Service
public class BookingService {

    private final BookingRepository repository;

    BookingService(BookingRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Booking book(BookingRequest request) {
        return bookWithPause(request, () -> { });
    }

    /**
     * Same flow, with a pause between the check and the write. Production code calls
     * {@link #book(BookingRequest)}; the concurrency tests use the pause to line requests up so that
     * all of them have checked before any of them writes. That is the gap of the race condition.
     */
    @Transactional
    public Booking bookWithPause(BookingRequest request, Runnable betweenCheckAndWrite) {
        // 1. Check
        if (repository.hasActiveBooking(request.providerId(), request.startsAt())) {
            throw new SlotAlreadyBookedException(request.providerId(), request.startsAt());
        }

        betweenCheckAndWrite.run(); // <- the gap: another request can fit in here

        // 2. Write
        try {
            return repository.insert(request);
        } catch (DuplicateKeyException e) { // SQLSTATE 23505, raised by the partial unique index
            throw new SlotAlreadyBookedException(request.providerId(), request.startsAt(), e);
        }
    }

    @Transactional
    public void cancel(long bookingId) {
        if (repository.cancel(bookingId) == 0) {
            throw new BookingNotFoundException(bookingId);
        }
    }
}
