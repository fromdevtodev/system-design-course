package com.fromdevtodev.northside.chat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Store and forward. accept() writes the message into every recipient's mailbox first and only then tries
 * to push it. A message leaves the mailbox only when the phone confirms it (onAck).
 * Delivery is at least once; the Receiver turns that into once for the person.
 */
public final class ChatServer {

    /** What accept() tells the sender: the number given, and whether this was a repeat of an earlier send. */
    public record Receipt(long seq, boolean repeat) {
    }

    private final Map<String, Long> counters = new HashMap<>();
    private final Map<String, Long> accepted = new HashMap<>();
    private final Map<String, Mailbox> mailboxes = new HashMap<>();
    private final Map<String, Channel> online = new HashMap<>();
    private final Map<String, Map<String, MessageStatus>> status = new HashMap<>();
    private int pushes;

    private static String key(String conversation, String id) {
        return conversation + "|" + id;
    }

    /** The conversation id of two people: the same for both directions. */
    public static String direct(String a, String b) {
        return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
    }

    /** Accepts a message from its sender for these recipients (fan out on write: one copy per recipient). */
    public synchronized Receipt accept(Message m, List<String> recipients) {
        String k = key(m.conversation(), m.id());
        Long known = accepted.get(k);
        if (known != null) {
            return new Receipt(known, true);       // the sender retried: same number, nothing written twice
        }
        long seq = counters.merge(m.conversation(), 1L, Long::sum);   // one counter per conversation
        accepted.put(k, seq);
        Envelope envelope = new Envelope(seq, m);
        Map<String, MessageStatus> perMember = new HashMap<>();
        for (String user : recipients) {
            mailbox(user).add(envelope);               // 1. store
            perMember.put(user, MessageStatus.SENT);
        }
        status.put(k, perMember);
        for (String user : recipients) {
            tryPush(user, envelope);                   // 2. forward
        }
        return new Receipt(seq, false);
    }

    /** A phone connects: everything not yet confirmed is sent again, in order. */
    public synchronized void connect(String user, Channel channel) {
        online.put(user, channel);
        for (Envelope e : mailbox(user).pending()) {
            tryPush(user, e);
        }
    }

    public synchronized void disconnect(String user) {
        online.remove(user);
    }

    /** The phone confirms it has the message: now, and only now, the mailbox drops its copy. */
    public synchronized void onAck(String user, String conversation, String id) {
        mailbox(user).remove(conversation, id);
        advance(user, conversation, id, MessageStatus.DELIVERED);
    }

    public synchronized void onRead(String user, String conversation, String id) {
        advance(user, conversation, id, MessageStatus.READ);
    }

    /** What the sender sees: the least advanced state among the recipients. */
    public synchronized MessageStatus summary(String conversation, String id) {
        Map<String, MessageStatus> perMember = status.get(key(conversation, id));
        MessageStatus min = MessageStatus.READ;
        for (MessageStatus s : perMember.values()) {
            if (s.ordinal() < min.ordinal()) {
                min = s;
            }
        }
        return min;
    }

    public synchronized MessageStatus statusOf(String user, String conversation, String id) {
        return status.get(key(conversation, id)).get(user);
    }

    public synchronized int pending(String user) {
        return mailbox(user).size();
    }

    /** How many times a message was pushed down a line (repeats included). */
    public synchronized int pushes() {
        return pushes;
    }

    private void advance(String user, String conversation, String id, MessageStatus next) {
        Map<String, MessageStatus> perMember = status.get(key(conversation, id));
        if (perMember != null && perMember.containsKey(user)) {
            perMember.merge(user, next, MessageStatus::advance);
        }
    }

    private Mailbox mailbox(String user) {
        return mailboxes.computeIfAbsent(user, u -> new Mailbox());
    }

    private void tryPush(String user, Envelope e) {
        Channel ch = online.get(user);
        if (ch == null) {
            return;
        }
        try {
            pushes++;
            ch.push(e);
        } catch (Channel.Closed dead) {
            online.remove(user);                       // the line is dead; the message stays in the mailbox
        }
    }

    /** Convenience for the 1:1 case. */
    public Receipt sendDirect(String from, String to, String id, String text) {
        return accept(new Message(id, direct(from, to), from, text), new ArrayList<>(List.of(to)));
    }
}
