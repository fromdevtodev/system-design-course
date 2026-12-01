package com.fromdevtodev.northside.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fromdevtodev.northside.notifications.Notification;
import com.fromdevtodev.northside.notifications.NotificationFailedException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Rule 1 from the video: every network call gets a timeout, so a slow service cannot hold the caller. */
class HttpNotificationSenderTest {

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private URI start(long answerAfterMillis, int status) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/notifications", exchange -> {
            try {
                Thread.sleep(answerAfterMillis);
                exchange.sendResponseHeaders(status, -1);
            } catch (Exception ignored) {
                // the client may have given up already
            } finally {
                exchange.close();
            }
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/notifications");
    }

    private static final Notification N = new Notification("booking-1", "ana@example.com", "hello");

    @Test
    void sendsWhenTheServiceAnswersInTime() throws Exception {
        var sender = new HttpNotificationSender(start(0, 202), Duration.ofSeconds(2));
        sender.send(N); // no exception
    }

    @Test
    void givesUpQuicklyWhenTheServiceIsSlow() throws Exception {
        var sender = new HttpNotificationSender(start(3_000, 202), Duration.ofMillis(300));

        long begin = System.nanoTime();
        assertThatThrownBy(() -> sender.send(N)).isInstanceOf(NotificationFailedException.class);
        long waitedMillis = Duration.ofNanos(System.nanoTime() - begin).toMillis();

        assertThat(waitedMillis).isLessThan(2_000); // far less than the 3 s the service needed
    }

    @Test
    void treatsAnErrorAnswerAsAFailure() throws Exception {
        var sender = new HttpNotificationSender(start(0, 503), Duration.ofSeconds(2));
        assertThatThrownBy(() -> sender.send(N)).isInstanceOf(NotificationFailedException.class);
    }
}
