package com.fromdevtodev.northside.notifications;

/**
 * The public interface of the Notifications module.
 * Callers cannot tell whether the implementation is a method call or a network call,
 * but they must be ready for it to fail.
 */
public interface NotificationSender {
    void send(Notification notification) throws NotificationFailedException;
}
