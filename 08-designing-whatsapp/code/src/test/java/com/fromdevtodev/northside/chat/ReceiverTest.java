package com.fromdevtodev.northside.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

class ReceiverTest {

    private static Envelope env(long seq, String id, String text) {
        return new Envelope(seq, new Message(id, "ana:leo", "ana", text));
    }

    @Test
    void aRepeatIsConfirmedAgainButShownOnce() {
        Receiver phone = new Receiver();
        assertEquals("m-1", phone.onEnvelope(env(1, "m-1", "hello")));
        assertEquals("m-1", phone.onEnvelope(env(1, "m-1", "hello")));   // the server sent it again
        assertEquals(List.of("ana:leo #1 hello"), phone.shown());
        assertEquals(1, phone.duplicatesIgnored());
    }

    @Test
    void aLaterNumberWaitsForTheMissingOne() {
        Receiver phone = new Receiver();
        phone.onEnvelope(env(1, "m-1", "one"));
        phone.onEnvelope(env(3, "m-3", "three"));
        assertEquals(List.of("ana:leo #1 one"), phone.shown());
        assertEquals(1, phone.heldBack());
        phone.onEnvelope(env(2, "m-2", "two"));
        assertEquals(List.of("ana:leo #1 one", "ana:leo #2 two", "ana:leo #3 three"), phone.shown());
        assertEquals(0, phone.heldBack());
    }

    @Test
    void arrivalInAnyOrderShowsInNumberOrder() {
        Receiver phone = new Receiver();
        phone.onEnvelope(env(2, "m-2", "b"));
        phone.onEnvelope(env(1, "m-1", "a"));
        assertEquals(List.of("ana:leo #1 a", "ana:leo #2 b"), phone.shown());
    }
}
