package com.fromdevtodev.northside.rides;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;

/**
 * Runs the idea from the video with numbers: one city, many drivers, one passenger request,
 * answered two ways. Run it with:  java -cp target/classes com.fromdevtodev.northside.rides.Simulation
 */
public final class Simulation {

    public static void main(String[] args) {
        int drivers = args.length > 0 ? Integer.parseInt(args[0]) : 100_000;
        int precision = args.length > 1 ? Integer.parseInt(args[1]) : 6;
        Instant now = Instant.parse("2026-12-05T20:00:00Z");
        Duration maxAge = Duration.ofSeconds(10);
        Random random = new Random(42);

        // An invented city: a box of about 30 km by 30 km. Not a real map.
        double latMin = 10.00, latSpan = 0.27, lonMin = 20.00, lonSpan = 0.27;
        DriverIndex index = new DriverIndex(precision);

        long t0 = System.nanoTime();
        for (int i = 0; i < drivers; i++) {
            index.update("driver-" + i, latMin + random.nextDouble() * latSpan, lonMin + random.nextDouble() * lonSpan, now);
        }
        long ingestMs = (System.nanoTime() - t0) / 1_000_000;

        // 5 000 drivers went quiet 30 seconds ago: stale, they must not count.
        Instant old = now.minusSeconds(30);
        for (int i = 0; i < 5_000; i++) {
            index.update("driver-" + i, latMin + random.nextDouble() * latSpan, lonMin + random.nextDouble() * lonSpan, old);
        }

        double pLat = latMin + latSpan / 2;
        double pLon = lonMin + lonSpan / 2;
        double radius = 500;   // must not be larger than a cell side (about 600 m at precision 6)

        // warm up the JIT so the comparison is fair
        for (int i = 0; i < 20; i++) {
            index.nearby(pLat, pLon, radius, now, maxAge, 5);
            index.nearbyByScanningEveryone(pLat, pLon, radius, now, maxAge, 5);
        }

        long a0 = System.nanoTime();
        List<Candidate> viaCells = index.nearby(pLat, pLon, radius, now, maxAge, 5);
        long aUs = (System.nanoTime() - a0) / 1_000;
        int examinedCells = index.lastExamined();

        long b0 = System.nanoTime();
        List<Candidate> viaScan = index.nearbyByScanningEveryone(pLat, pLon, radius, now, maxAge, 5);
        long bUs = (System.nanoTime() - b0) / 1_000;
        int examinedScan = index.lastExamined();

        System.out.printf("drivers in the index: %d (ingested %d positions in %d ms)%n", index.size(), drivers + 5_000, ingestMs);
        System.out.printf("geohash precision %d, search radius %.0f m, freshness limit %d s%n", precision, radius, maxAge.toSeconds());
        System.out.printf("scan everyone : examined %,7d drivers, %,6d microseconds, found %d%n", examinedScan, bUs, viaScan.size());
        System.out.printf("cell + 8 around: examined %,7d drivers, %,6d microseconds, found %d%n", examinedCells, aUs, viaCells.size());
        System.out.println("same answer: " + viaCells.equals(viaScan));
        viaCells.forEach(c -> System.out.printf("  %s  %.0f m%n", c.driverId(), c.distanceMetres()));
    }
}
