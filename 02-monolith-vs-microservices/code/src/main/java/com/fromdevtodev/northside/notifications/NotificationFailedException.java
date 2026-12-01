package com.fromdevtodev.northside.notifications;

/** The notification could not be confirmed as sent: timeout, connection error or a bad answer. */
public class NotificationFailedException extends Exception {
    public NotificationFailedException(String message, Throwable cause) {
        super(message, cause);
    }

    public NotificationFailedException(String message) {
        super(message);
    }
}
