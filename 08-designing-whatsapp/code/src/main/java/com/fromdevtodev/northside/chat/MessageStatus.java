package com.fromdevtodev.northside.chat;

/** What the sender sees. A status only moves forward: a late "delivered" after "read" changes nothing. */
public enum MessageStatus {
    SENT, DELIVERED, READ;

    public MessageStatus advance(MessageStatus next) {
        return next.ordinal() > ordinal() ? next : this;
    }
}
