package com.fromdevtodev.northside.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class ChatServerTest {

    private static final String CONV = ChatServer.direct("ana", "leo");

    @Test
    void anOfflineRecipientGetsTheMessageWhenItConnects() {
        ChatServer server = new ChatServer();
        server.sendDirect("ana", "leo", "m-1", "hello");
        assertEquals(1, server.pending("leo"));
        List<Envelope> got = new ArrayList<>();
        server.connect("leo", got::add);
        assertEquals(1, got.size());
        assertEquals("hello", got.get(0).message().text());
    }

    @Test
    void aMessageStaysInTheMailboxUntilTheConfirmation() {
        ChatServer server = new ChatServer();
        server.connect("leo", e -> { });
        server.sendDirect("ana", "leo", "m-1", "hello");
        assertEquals(1, server.pending("leo"), "pushed but not confirmed");
        server.onAck("leo", CONV, "m-1");
        assertEquals(0, server.pending("leo"), "confirmed");
    }

    @Test
    void aLostConfirmationCausesAResendAndTheReceiverShowsItOnce() {
        ChatServer server = new ChatServer();
        Receiver phone = new Receiver();
        server.sendDirect("ana", "leo", "m-1", "hello");

        server.connect("leo", phone::onEnvelope);          // delivered, but the confirmation never reaches the server
        assertEquals(1, server.pending("leo"));

        server.disconnect("leo");
        server.connect("leo", e -> server.onAck("leo", CONV, phone.onEnvelope(e)));   // resend; this time it is confirmed

        assertEquals(List.of(CONV + " #1 hello"), phone.shown());
        assertEquals(1, phone.duplicatesIgnored());
        assertEquals(2, server.pushes());
        assertEquals(0, server.pending("leo"));
    }

    @Test
    void aSenderRetryDoesNotCreateASecondMessage() {
        ChatServer server = new ChatServer();
        ChatServer.Receipt first = server.sendDirect("ana", "leo", "m-1", "hello");
        ChatServer.Receipt again = server.sendDirect("ana", "leo", "m-1", "hello");   // the sender did not hear the first answer
        assertEquals(first.seq(), again.seq());
        assertTrue(again.repeat());
        assertEquals(1, server.pending("leo"));
        assertEquals(2L, server.sendDirect("ana", "leo", "m-2", "next").seq());
    }

    @Test
    void eachConversationHasItsOwnCounter() {
        ChatServer server = new ChatServer();
        assertEquals(1L, server.sendDirect("ana", "leo", "a-1", "x").seq());
        assertEquals(1L, server.sendDirect("ana", "mia", "b-1", "y").seq());
        assertEquals(2L, server.sendDirect("ana", "leo", "a-2", "z").seq());
    }

    @Test
    void aDeadLineKeepsTheMessageInTheMailbox() {
        ChatServer server = new ChatServer();
        server.connect("leo", e -> {
            throw new Channel.Closed("tunnel");
        });
        server.sendDirect("ana", "leo", "m-1", "hello");
        assertEquals(1, server.pending("leo"));
        List<Envelope> later = new ArrayList<>();
        server.connect("leo", later::add);
        assertEquals(1, later.size());
    }

    @Test
    void statusOnlyMovesForward() {
        ChatServer server = new ChatServer();
        server.sendDirect("ana", "leo", "m-1", "hello");
        assertEquals(MessageStatus.SENT, server.summary(CONV, "m-1"));
        server.onRead("leo", CONV, "m-1");
        server.onAck("leo", CONV, "m-1");                 // a late "delivered" after "read"
        assertEquals(MessageStatus.READ, server.statusOf("leo", CONV, "m-1"));
        assertEquals(MessageStatus.READ, server.summary(CONV, "m-1"));
    }

    @Test
    void aGroupMessageGoesToEveryMemberWithTheSameNumberAndEachHasItsOwnState() {
        ChatServer server = new ChatServer();
        Message m = new Message("g-1", "group-7", "ana", "dinner at eight?");
        server.accept(m, List.of("leo", "mia", "sam"));
        assertEquals(1, server.pending("leo"));
        assertEquals(1, server.pending("mia"));
        assertEquals(1, server.pending("sam"));
        server.onAck("leo", "group-7", "g-1");
        server.onAck("mia", "group-7", "g-1");
        assertEquals(MessageStatus.DELIVERED, server.statusOf("leo", "group-7", "g-1"));
        assertEquals(MessageStatus.SENT, server.statusOf("sam", "group-7", "g-1"));
        assertEquals(MessageStatus.SENT, server.summary("group-7", "g-1"), "the sender sees the least advanced member");
        assertEquals(0, server.pending("leo"));
        assertEquals(1, server.pending("sam"));
    }
}
