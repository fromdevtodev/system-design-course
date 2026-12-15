package com.fromdevtodev.northside.chat;

/** A message as the sender creates it. The id is created by the sender, before the first send attempt. */
public record Message(String id, String conversation, String sender, String text) {
}
