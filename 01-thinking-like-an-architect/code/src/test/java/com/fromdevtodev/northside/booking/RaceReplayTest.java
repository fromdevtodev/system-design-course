package com.fromdevtodev.northside.booking;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** No Spring, no database, no Docker: the race, replayed step by step. */
class RaceReplayTest {

    @Test
    void withoutAConstraintBothPatientsGetTheSlot() {
        RaceReplay.Result result = RaceReplay.replay(false);

        assertThat(result.activeBookings()).isEqualTo(2);
        assertThat(result.outcomes()).containsEntry("Alex", "booked").containsEntry("Sam", "booked");
    }

    @Test
    void withTheUniqueIndexSamIsRefused() {
        RaceReplay.Result result = RaceReplay.replay(true);

        assertThat(result.activeBookings()).isEqualTo(1);
        assertThat(result.outcomes()).containsEntry("Alex", "booked");
        assertThat(result.outcomes().get("Sam")).startsWith("rejected");
    }
}
