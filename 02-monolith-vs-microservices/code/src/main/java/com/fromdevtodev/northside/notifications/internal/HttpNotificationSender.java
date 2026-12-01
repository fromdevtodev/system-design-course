package com.fromdevtodev.northside.notifications.internal;

import com.fromdevtodev.northside.notifications.Notification;
import com.fromdevtodev.northside.notifications.NotificationFailedException;
import com.fromdevtodev.northside.notifications.NotificationSender;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * After extraction: the same interface, now backed by a network call.
 * The code that calls it looks almost the same; what happens at run time is different.
 */
@Component
@ConditionalOnProperty(name = "notifications.mode", havingValue = "remote")
class HttpNotificationSender implements NotificationSender {

    private final HttpClient client;
    private final URI url;
    private final Duration timeout;

    HttpNotificationSender(
            @Value("${notifications.remote.url}") String url,
            @Value("${notifications.remote.timeout-ms}") long timeoutMs) {
        this(URI.create(url), Duration.ofMillis(timeoutMs));
    }

    HttpNotificationSender(URI url, Duration timeout) {
        this.url = url;
        this.timeout = timeout;
        this.client = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public void send(Notification n) throws NotificationFailedException {
        String body = "{\"to\":\"" + escape(n.to()) + "\",\"message\":\"" + escape(n.message()) + "\"}";
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(timeout)                                   // rule 1: every network call gets a timeout
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", n.idempotencyKey())      // makes a repeated send safe
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() / 100 != 2) {
                throw new NotificationFailedException("notifications service answered " + response.statusCode());
            }
        } catch (IOException e) {   // includes HttpTimeoutException and connection errors
            throw new NotificationFailedException("notifications service did not answer in " + timeout.toMillis() + " ms", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NotificationFailedException("interrupted while notifying", e);
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
