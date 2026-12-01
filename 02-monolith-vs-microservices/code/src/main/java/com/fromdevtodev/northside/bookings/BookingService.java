package com.fromdevtodev.northside.bookings;

import com.fromdevtodev.northside.notifications.Notification;
import com.fromdevtodev.northside.notifications.NotificationFailedException;
import com.fromdevtodev.northside.notifications.NotificationSender;
import com.fromdevtodev.northside.patients.PatientDetails;
import com.fromdevtodev.northside.patients.PatientDirectory;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

/**
 * Design B from the video: save the booking first, then notify with a short timeout.
 * If the notification fails, the booking still stands and the confirmation is retried later.
 *
 * Bookings talks to Patients and Notifications only through their public interfaces.
 */
@Service
public class BookingService {

    private final PatientDirectory patients;
    private final NotificationSender notifications;
    private final List<Booking> bookings = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong();
    private final PendingNotifications pending = new PendingNotifications();

    public BookingService(PatientDirectory patients, NotificationSender notifications) {
        this.patients = patients;
        this.notifications = notifications;
    }

    public BookingResult book(long patientId, LocalDateTime slot) {
        // 1. ask Patients through its interface, as it would ask a separate service
        PatientDetails patient = patients.find(patientId).orElseThrow(() -> new PatientNotFoundException(patientId));

        // 2. save the booking first
        Booking booking = new Booking(ids.incrementAndGet(), patientId, slot);
        synchronized (bookings) {
            bookings.add(booking);
        }

        // 3. then notify. The key is derived from the booking, so sending twice is safe.
        Notification confirmation = new Notification(
                "booking-" + booking.id(), patient.email(), "Your appointment is confirmed for " + slot);
        try {
            notifications.send(confirmation);
            return new BookingResult(booking, NotificationStatus.SENT);
        } catch (NotificationFailedException e) {
            pending.add(confirmation);   // retried later; the patient already sees the confirmation on screen
            return new BookingResult(booking, NotificationStatus.PENDING);
        }
    }

    /** Called by a scheduler. Retries are limited by the caller's schedule, not by a tight loop. */
    public int retryPendingNotifications() {
        int sent = 0;
        for (Notification n : pending.snapshot()) {
            try {
                notifications.send(n);
                pending.remove(n);
                sent++;
            } catch (NotificationFailedException e) {
                // still failing: leave it for the next round
            }
        }
        return sent;
    }

    /** Exposed so a metric and an alert can watch it: a silent failure is the dangerous one. */
    public int pendingNotificationCount() {
        return pending.size();
    }

    public List<Booking> all() {
        synchronized (bookings) {
            return List.copyOf(bookings);
        }
    }
}
