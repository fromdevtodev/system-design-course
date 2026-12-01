package com.fromdevtodev.northside.booking;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A deterministic replay of the Northside race. No database, no threads, no randomness.
 *
 * <p>An explicit schedule interleaves the steps of two requests exactly like the video timeline:
 * {@code Alex.read, Sam.read, Alex.write, Sam.write}.
 *
 * <p>Run it on its own, with nothing but a JDK: {@code java RaceReplay.java}
 */
public final class RaceReplay {

    /** An in-memory "bookings" table. With {@code uniqueIndex} it behaves like the partial unique index. */
    static final class TinyTable {
        private final boolean uniqueIndex;
        private final List<String> activeSlots = new ArrayList<>();

        TinyTable(boolean uniqueIndex) {
            this.uniqueIndex = uniqueIndex;
        }

        boolean isFree(String slot) {
            return !activeSlots.contains(slot);
        }

        /** Throws like PostgreSQL's SQLSTATE 23505 when the index is on and the slot is taken. */
        void insert(String slot) {
            if (uniqueIndex && !isFree(slot)) {
                throw new IllegalStateException("unique_violation (23505)");
            }
            activeSlots.add(slot);
        }

        int activeCount(String slot) {
            return (int) activeSlots.stream().filter(slot::equals).count();
        }
    }

    record Result(int activeBookings, Map<String, String> outcomes) { }

    static Result replay(boolean uniqueIndex) {
        TinyTable table = new TinyTable(uniqueIndex);
        String slot = "dr-rivera@10:00";
        Map<String, Boolean> sawFree = new HashMap<>();
        Map<String, String> outcomes = new HashMap<>();

        String[][] schedule = {{"Alex", "read"}, {"Sam", "read"}, {"Alex", "write"}, {"Sam", "write"}};
        for (String[] step : schedule) {
            String who = step[0];
            if (step[1].equals("read")) {
                sawFree.put(who, table.isFree(slot));        // "is the slot free?"
            } else if (sawFree.get(who)) {
                try {
                    table.insert(slot);
                    outcomes.put(who, "booked");
                } catch (IllegalStateException e) {
                    outcomes.put(who, "rejected: " + e.getMessage());
                }
            }
        }
        return new Result(table.activeCount(slot), outcomes);
    }

    public static void main(String[] args) {
        for (boolean uniqueIndex : new boolean[] {false, true}) {
            Result result = replay(uniqueIndex);
            System.out.printf("%-22s active bookings for 10:00 = %d   outcomes = %s%n",
                    uniqueIndex ? "with unique index" : "naive (no constraint)",
                    result.activeBookings(), new java.util.TreeMap<>(result.outcomes()));
        }
    }
}
