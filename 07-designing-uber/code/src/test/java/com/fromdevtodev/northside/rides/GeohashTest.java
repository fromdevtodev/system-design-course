package com.fromdevtodev.northside.rides;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class GeohashTest {

    @Test
    void knownReferenceValue() {
        // A widely used reference point (57.64911, 10.40744) encodes to u4pruydqqvj.
        assertEquals("u4pruydqqvj", Geohash.encode(57.64911, 10.40744, 11));
    }

    @Test
    void longerHashNamesASmallerCellInsideTheBiggerOne() {
        String h6 = Geohash.encode(41.3871, 2.1701, 6);
        String h7 = Geohash.encode(41.3871, 2.1701, 7);
        assertTrue(h7.startsWith(h6));
        double[] b6 = Geohash.bounds(h6);
        double[] b7 = Geohash.bounds(h7);
        assertTrue(b7[1] - b7[0] < b6[1] - b6[0]);
    }

    @Test
    void aCellHasEightNeighboursAndNotItself() {
        String h = Geohash.encode(41.3871, 2.1701, 6);
        List<String> n = Geohash.neighbours(h);
        assertEquals(8, n.size());
        assertFalse(n.contains(h));
        assertEquals(8, n.stream().distinct().count());
    }

    @Test
    void closePointsAcrossAnEdgeCanHaveDifferentPrefixesButAreNeighbours() {
        // Two points 20 m apart, on either side of the Greenwich meridian (a cell edge at every precision).
        String west = Geohash.encode(51.5000, -0.00010, 6);
        String east = Geohash.encode(51.5000, 0.00010, 6);
        assertFalse(west.equals(east));
        assertEquals(0, commonPrefix(west, east), "prefixes share nothing across the meridian");
        assertTrue(Geohash.neighbours(west).contains(east));
    }

    @Test
    void longitudeWrapsAroundTheAntimeridian() {
        String h = Geohash.encode(0.0, 179.9999, 5);
        String across = Geohash.encode(0.0, -179.9999, 5);
        assertTrue(Geohash.neighbours(h).contains(across));
    }

    private static int commonPrefix(String a, String b) {
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }
}
