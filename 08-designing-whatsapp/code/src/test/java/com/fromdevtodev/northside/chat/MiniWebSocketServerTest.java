package com.fromdevtodev.northside.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/** Two phones talk through a real WebSocket connection, using the client that ships with the JDK. */
class MiniWebSocketServerTest {

    private static final String CONV = ChatServer.direct("ana", "leo");

    private static final class Phone implements WebSocket.Listener {
        final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        WebSocket ws;

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            inbox.add(data.toString());
            webSocket.request(1);
            return null;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        String next() throws InterruptedException {
            String s = inbox.poll(5, TimeUnit.SECONDS);
            assertNotNull(s, "nothing arrived in 5 seconds");
            return s;
        }
    }

    private static Phone connect(int port, String user) throws Exception {
        Phone p = new Phone();
        p.ws = HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/chat?user=" + user), p).get(5, TimeUnit.SECONDS);
        return p;
    }

    @Test
    void aMessageSentWhileTheRecipientIsOfflineArrivesOnConnectAndIsResentUntilConfirmed() throws Exception {
        ChatServer chat = new ChatServer();
        try (MiniWebSocketServer server = new MiniWebSocketServer(chat, 0)) {
            Phone ana = connect(server.port(), "ana");
            ana.ws.sendText("SEND m-1|leo|hello", true).get(5, TimeUnit.SECONDS);
            assertEquals("SENT m-1|1", ana.next());              // the server stored it: "sent"

            Phone leo = connect(server.port(), "leo");
            String first = leo.next();
            assertEquals("MSG " + CONV + "|1|m-1|ana|hello", first);

            // Leo's phone drops the line before its confirmation reaches the server.
            leo.ws.sendClose(WebSocket.NORMAL_CLOSURE, "tunnel").get(5, TimeUnit.SECONDS);
            Thread.sleep(200);

            Phone leoAgain = connect(server.port(), "leo");
            assertEquals(first, leoAgain.next(), "the unconfirmed message is sent again");

            leoAgain.ws.sendText("ACK " + CONV + "|m-1", true).get(5, TimeUnit.SECONDS);
            long deadline = System.currentTimeMillis() + 3000;
            while (chat.pending("leo") > 0 && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertEquals(0, chat.pending("leo"));
            assertEquals(MessageStatus.DELIVERED, chat.summary(CONV, "m-1"));
        }
    }
}
