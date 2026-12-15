package com.fromdevtodev.northside.rides;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class DriverIndexTest {

    private static final Instant NOW = Instant.parse("2026-12-05T20:00:00Z");
    private static final Duration MAX_AGE = Duration.ofSeconds(10);

    @Test
    void closestDriverComesFirstAndFarOnesAreLeftOut() {
        DriverIndex index = new DriverIndex(6);
        index.update("near", 10.1000, 20.1000, NOW);
        index.update("nearer", 10.1002, 20.1000, NOW);
        index.update("far", 10.2000, 20.2000, NOW);
        List<Candidate> found = index.nearby(10.1000, 20.1000, 500, NOW, MAX_AGE, 5);
        assertEquals(2, found.size());
        assertEquals("near", found.get(0).driverId());
        assertEquals("nearer", found.get(1).driverId());
        assertTrue(found.get(0).distanceMetres() <= found.get(1).distanceMetres());
    }

    @Test
    void aRadiusLargerThanACellIsRefusedBecauseNineCellsWouldNotCoverIt() {
        DriverIndex index = new DriverIndex(6);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> index.nearby(10.1, 20.1, 5_000, NOW, MAX_AGE, 5));
    }

    @Test
    void aNewPositionReplacesTheOldOne() {
        DriverIndex index = new DriverIndex(6);
        index.update("d", 10.1000, 20.1000, NOW);
        index.update("d", 10.3000, 20.3000, NOW);
        assertEquals(1, index.size());
        assertEquals(0, index.nearby(10.1000, 20.1000, 500, NOW, MAX_AGE, 5).size());
        assertEquals(1, index.nearby(10.3000, 20.3000, 500, NOW, MAX_AGE, 5).size());
    }

    @Test
    void stalePositionsDoNotCount() {
        DriverIndex index = new DriverIndex(6);
        index.update("fresh", 10.1000, 20.1000, NOW);
        index.update("stale", 10.1001, 20.1000, NOW.minusSeconds(30));
        List<Candidate> found = index.nearby(10.1000, 20.1000, 500, NOW, MAX_AGE, 5);
        assertEquals(1, found.size());
        assertEquals("fresh", found.get(0).driverId());
        assertEquals(1, index.expireOlderThan(MAX_AGE, NOW));
        assertEquals(1, index.size());
    }

    @Test
    void aDriverJustAcrossACellEdgeIsStillFound() {
        DriverIndex index = new DriverIndex(6);
        index.update("across", 51.5000, 0.00010, NOW);
        // passenger on the other side of the meridian, 20 m away
        List<Candidate> found = index.nearby(51.5000, -0.00010, 500, NOW, MAX_AGE, 5);
        assertEquals(1, found.size());
    }

    @Test
    void cellSearchGivesTheSameAnswerAsScanningEveryoneButLooksAtFarFewer() {
        DriverIndex index = new DriverIndex(6);
        Random random = new Random(7);
        for (int i = 0; i < 20_000; i++) {
            index.update("d" + i, 10.0 + random.nextDouble() * 0.27, 20.0 + random.nextDouble() * 0.27, NOW);
        }
        double lat = 10.135;
        double lon = 20.135;
        List<Candidate> viaCells = index.nearby(lat, lon, 500, NOW, MAX_AGE, 5);
        int examinedCells = index.lastExamined();
        List<Candidate> viaScan = index.nearbyByScanningEveryone(lat, lon, 500, NOW, MAX_AGE, 5);
        int examinedScan = index.lastExamined();
        assertEquals(viaScan, viaCells);
        assertEquals(20_000, examinedScan);
        assertTrue(examinedCells < examinedScan / 10, "examined " + examinedCells + " instead of " + examinedScan);
    }
}
