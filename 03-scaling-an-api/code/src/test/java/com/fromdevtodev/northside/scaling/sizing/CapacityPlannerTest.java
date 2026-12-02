package com.fromdevtodev.northside.scaling.sizing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** The numbers from the video. They are illustrative assumptions, not measurements. */
class CapacityPlannerTest {

    @Test
    void littlesLawGivesAboutOneThousandRequestsInFlight() {
        assertEquals(1_000.0, CapacityPlanner.requestsInFlight(50_000, 0.020), 1e-9);
    }

    @Test
    void slowerRequestsMeanMoreRequestsInside() {
        assertEquals(2_000.0, CapacityPlanner.requestsInFlight(50_000, 0.040), 1e-9);
    }

    @Test
    void oneHundredInstancesAtTheLimitAndOneSpare() {
        int needed = CapacityPlanner.instancesNeeded(50_000, 500);
        assertEquals(100, needed);
        assertEquals(101, CapacityPlanner.withSpare(needed, 1));
    }

    @Test
    void partialInstancesRoundUp() {
        assertEquals(101, CapacityPlanner.instancesNeeded(50_001, 500));
    }

    @Test
    void poolsOfTenAcrossOneHundredInstancesNeedOneThousandConnections() {
        assertEquals(1_000, CapacityPlanner.databaseConnections(100, 10));
    }

    @Test
    void aDefaultDatabaseCannotGiveEveryInstanceEvenOneConnection() {
        // about 100 connections, 10 kept for admins and migrations, 101 instances
        assertEquals(0, CapacityPlanner.maxPoolPerInstance(100, 10, 101));
        // with 9 instances the same database gives each one 10
        assertEquals(10, CapacityPlanner.maxPoolPerInstance(100, 10, 9));
    }

    @Test
    void rejectsNonsense() {
        assertThrows(IllegalArgumentException.class, () -> CapacityPlanner.requestsInFlight(0, 0.02));
        assertThrows(IllegalArgumentException.class, () -> CapacityPlanner.instancesNeeded(10, -1));
        assertThrows(IllegalArgumentException.class, () -> CapacityPlanner.withSpare(0, 1));
    }
}
