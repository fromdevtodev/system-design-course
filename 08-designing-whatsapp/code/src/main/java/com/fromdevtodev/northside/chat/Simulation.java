package com.fromdevtodev.northside.chat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The idea of the video, with a lossy phone. Run it with:
 *   java -cp target/classes com.fromdevtodev.northside.chat.Simulation
 */
public final class Simulation {

    public static void main(String[] args) {
        ChatServer server = new ChatServer();
        Receiver leoPhone = new Receiver();
        String conv = ChatServer.direct("ana", "leo");

        // 1. Leo is offline. Ana sends three messages; the server keeps them in his mailbox.
        server.sendDirect("ana", "leo", "m-1", "Are you free?");
        server.sendDirect("ana", "leo", "m-2", "I am in the metro");
        server.sendDirect("ana", "leo", "m-3", "Call you in ten minutes");
        System.out.println("leo offline, mailbox holds: " + server.pending("leo") + " messages");

        // 2. Leo connects. His phone receives them, but the confirmations are lost on the way back.
        List<String> acksInFlight = new ArrayList<>();
        server.connect("leo", e -> acksInFlight.add(leoPhone.onEnvelope(e)));
        System.out.println("leo connected, phone showed: " + leoPhone.shown());
        System.out.println("confirmations sent by the phone: " + acksInFlight.size() + " (all lost)");
        System.out.println("mailbox still holds: " + server.pending("leo") + " (never confirmed)");

        // 3. Leo reconnects. The server sends everything again; the phone ignores the repeats and confirms.
        server.disconnect("leo");
        server.connect("leo", e -> {
            String id = leoPhone.onEnvelope(e);
            server.onAck("leo", e.message().conversation(), id);   // this time the confirmation arrives
        });
        System.out.println("after the resend, phone shows: " + leoPhone.shown());
        System.out.println("repeats ignored by the phone: " + leoPhone.duplicatesIgnored());
        System.out.println("pushes made by the server: " + server.pushes() + " for 3 messages");
        System.out.println("mailbox now holds: " + server.pending("leo"));
        System.out.println("what ana sees for m-3: " + server.summary(conv, "m-3"));

        // 4. Retries: the same attempt, with and without jitter, for five phones.
        Random random = new Random(7);
        System.out.println();
        System.out.println("retry waits in ms (base 500, cap 30000), attempt 3, five phones:");
        StringBuilder plain = new StringBuilder("  without jitter:");
        StringBuilder jitter = new StringBuilder("  full jitter   :");
        for (int phone = 0; phone < 5; phone++) {
            plain.append(' ').append(Backoff.exponential(3, Duration.ofMillis(500), Duration.ofSeconds(30)).toMillis());
            jitter.append(' ').append(Backoff.fullJitter(3, Duration.ofMillis(500), Duration.ofSeconds(30), random).toMillis());
        }
        System.out.println(plain);
        System.out.println(jitter);
    }
}
