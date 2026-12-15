package com.fromdevtodev.northside.rides;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Recent driver positions, in memory, indexed by geohash cell.
 *
 * - update(): overwrite the driver's entry and move it to its new cell. The old position is not kept.
 * - nearby(): read the passenger's cell and its neighbours, drop stale entries, measure only those drivers.
 * - nearbyByScanningEveryone(): the naive version, kept only to compare how much work each one does.
 */
public final class DriverIndex {

    private record Entry(double lat, double lon, Instant at, String cell) {
    }

    private final int precision;
    private final Map<String, Entry> byDriver = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> byCell = new ConcurrentHashMap<>();

    /** How many drivers the last search measured (for the comparison; single-threaded use). */
    private volatile int lastExamined;

    public DriverIndex(int precision) {
        this.precision = precision;
    }

    public void update(String driverId, double lat, double lon, Instant now) {
        String cell = Geohash.encode(lat, lon, precision);
        Entry previous = byDriver.put(driverId, new Entry(lat, lon, now, cell));
        if (previous != null && !previous.cell().equals(cell)) {
            Set<String> old = byCell.get(previous.cell());
            if (old != null) {
                old.remove(driverId);
            }
        }
        byCell.computeIfAbsent(cell, k -> ConcurrentHashMap.newKeySet()).add(driverId);
    }

    /** Remove entries older than the freshness limit. Silence becomes absence. */
    public int expireOlderThan(Duration maxAge, Instant now) {
        int removed = 0;
        for (Map.Entry<String, Entry> e : byDriver.entrySet()) {
            if (Duration.between(e.getValue().at(), now).compareTo(maxAge) > 0 && byDriver.remove(e.getKey(), e.getValue())) {
                Set<String> cell = byCell.get(e.getValue().cell());
                if (cell != null) {
                    cell.remove(e.getKey());
                }
                removed++;
            }
        }
        return removed;
    }

    public List<Candidate> nearby(double lat, double lon, double radiusMetres, Instant now, Duration maxAge, int limit) {
        String centre = Geohash.encode(lat, lon, precision);
        double[] b = Geohash.bounds(centre);
        double smallestSide = Math.min(Haversine.metres(b[0], lon, b[1], lon), Haversine.metres(lat, b[2], lat, b[3]));
        if (radiusMetres > smallestSide) {
            // The block of nine cells only covers the whole circle if the radius is not bigger than a cell side.
            throw new IllegalArgumentException("radius " + radiusMetres + " m is larger than a cell side (" + Math.round(smallestSide) + " m): use a coarser precision");
        }
        Set<String> ids = new HashSet<>();
        for (String cell : Geohash.cellAndNeighbours(centre)) {
            Set<String> inCell = byCell.get(cell);
            if (inCell != null) {
                ids.addAll(inCell);
            }
        }
        lastExamined = ids.size();
        return measure(ids, lat, lon, radiusMetres, now, maxAge, limit);
    }

    public List<Candidate> nearbyByScanningEveryone(double lat, double lon, double radiusMetres, Instant now, Duration maxAge, int limit) {
        Set<String> ids = byDriver.keySet();
        lastExamined = ids.size();
        return measure(ids, lat, lon, radiusMetres, now, maxAge, limit);
    }

    private List<Candidate> measure(Set<String> ids, double lat, double lon, double radiusMetres, Instant now, Duration maxAge, int limit) {
        List<Candidate> out = new ArrayList<>();
        for (String id : ids) {
            Entry e = byDriver.get(id);
            if (e == null || Duration.between(e.at(), now).compareTo(maxAge) > 0) {
                continue;   // gone, or stale: a stale row is worse than no row
            }
            double d = Haversine.metres(lat, lon, e.lat(), e.lon());
            if (d <= radiusMetres) {
                out.add(new Candidate(id, d));
            }
        }
        out.sort(Comparator.comparingDouble(Candidate::distanceMetres));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    public int lastExamined() {
        return lastExamined;
    }

    public int size() {
        return byDriver.size();
    }
}
