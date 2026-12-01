package com.fromdevtodev.northside.bookings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fromdevtodev.northside.notifications.Notification;
import com.fromdevtodev.northside.notifications.NotificationFailedException;
import com.fromdevtodev.northside.notifications.NotificationSender;
import com.fromdevtodev.northside.patients.PatientDetails;
import com.fromdevtodev.northside.patients.PatientDirectory;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Design B from the video, tested against the failure: Notifications does not answer. */
class BookingServiceTest {

    private static final LocalDateTime TEN_OCLOCK = LocalDateTime.of(2027, 3, 4, 10, 0);

    private final PatientDirectory patients =
            id -> id == 1 ? Optional.of(new PatientDetails(1, "Ana Torres", "ana@example.com")) : Optional.empty();

    /** A sender that can be switched between "answers" and "does not answer", and de-duplicates by key. */
    static class FlakySender implements NotificationSender {
        boolean down;
        int attempts;
        final Set<String> delivered = new HashSet<>();

        @Override
        public void send(Notification n) throws NotificationFailedException {
            attempts++;
            if (down) {
                throw new NotificationFailedException("no answer");
            }
            delivered.add(n.idempotencyKey()); // a repeated key changes nothing: sending is safe to repeat
        }
    }

    @Test
    void bookingIsConfirmedAndNotificationSentWhenEverythingWorks() {
        var sender = new FlakySender();
        var service = new BookingService(patients, sender);

        BookingResult result = service.book(1, TEN_OCLOCK);

        assertThat(result.notification()).isEqualTo(NotificationStatus.SENT);
        assertThat(service.all()).hasSize(1);
        assertThat(service.pendingNotificationCount()).isZero();
    }

    @Test
    void bookingStillStandsWhenNotificationsDoesNotAnswer() {
        var sender = new FlakySender();
        sender.down = true;
        var service = new BookingService(patients, sender);

        BookingResult result = service.book(1, TEN_OCLOCK);

        assertThat(result.booking()).isNotNull();                       // the patient sees the confirmation
        assertThat(result.notification()).isEqualTo(NotificationStatus.PENDING);
        assertThat(service.all()).hasSize(1);                           // saved before the call
        assertThat(service.pendingNotificationCount()).isEqualTo(1);    // a metric can watch this number
    }

    @Test
    void pendingNotificationIsRetriedLaterAndSentOnce() {
        var sender = new FlakySender();
        sender.down = true;
        var service = new BookingService(patients, sender);
        service.book(1, TEN_OCLOCK);

        assertThat(service.retryPendingNotifications()).isZero();       // still down: stays pending
        assertThat(service.pendingNotificationCount()).isEqualTo(1);

        sender.down = false;
        assertThat(service.retryPendingNotifications()).isEqualTo(1);   // back up: delivered
        assertThat(service.pendingNotificationCount()).isZero();
        assertThat(sender.delivered).hasSize(1);
    }

    @Test
    void sendingTheSameNotificationTwiceIsHarmless() throws Exception {
        var sender = new FlakySender();
        var n = new Notification("booking-1", "ana@example.com", "hello");

        sender.send(n);
        sender.send(n);   // a retry that crosses with a slow success

        assertThat(sender.delivered).containsExactly("booking-1");
    }

    @Test
    void unknownPatientIsRejectedBeforeAnythingIsSaved() {
        var service = new BookingService(patients, new FlakySender());

        assertThatThrownBy(() -> service.book(99, TEN_OCLOCK)).isInstanceOf(PatientNotFoundException.class);
        assertThat(service.all()).isEmpty();
    }
}
