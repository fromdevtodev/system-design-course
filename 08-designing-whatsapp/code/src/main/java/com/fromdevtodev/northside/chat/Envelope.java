package com.fromdevtodev.northside.chat;

/** A message plus the number the server gave it inside its conversation. */
public record Envelope(long seq, Message message) {
}
