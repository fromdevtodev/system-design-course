package com.fromdevtodev.northside.chat;

/** The open line to one phone. push may fail when the line is dead. */
public interface Channel {

    void push(Envelope envelope);

    /** Thrown by a channel whose line is dead. */
    final class Closed extends RuntimeException {
        public Closed(String why) {
            super(why);
        }
    }
}
