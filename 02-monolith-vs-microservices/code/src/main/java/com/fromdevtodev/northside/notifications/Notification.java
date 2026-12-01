package com.fromdevtodev.northside.notifications;

/**
 * A notification to send.
 *
 * @param idempotencyKey the same key means the same notification, so a repeated send is harmless
 */
public record Notification(String idempotencyKey, String to, String message) {}
