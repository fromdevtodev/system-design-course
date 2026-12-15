package com.fromdevtodev.northside.rides;

import java.util.ArrayList;
import java.util.List;

/**
 * Geohash: a latitude and a longitude turned into a short string that names a cell.
 * The longer the string, the smaller the cell. Two cells that share a prefix are close,
 * but the reverse is NOT true: neighbours across an edge can have very different prefixes,
 * which is why a search always reads the neighbouring cells too.
 */
public final class Geohash {

    private static final String BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz";

    private Geohash() {
    }

    public static String encode(double lat, double lon, int precision) {
        if (precision < 1 || precision > 12) {
            throw new IllegalArgumentException("precision must be 1..12");
        }
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("latitude or longitude out of range");
        }
        double[] latR = {-90, 90};
        double[] lonR = {-180, 180};
        StringBuilder sb = new StringBuilder();
        boolean evenBit = true;
        int bit = 0;
        int ch = 0;
        while (sb.length() < precision) {
            double[] r = evenBit ? lonR : latR;
            double v = evenBit ? lon : lat;
            double mid = (r[0] + r[1]) / 2;
            ch <<= 1;
            if (v >= mid) {
                ch |= 1;
                r[0] = mid;
            } else {
                r[1] = mid;
            }
            evenBit = !evenBit;
            if (++bit == 5) {
                sb.append(BASE32.charAt(ch));
                bit = 0;
                ch = 0;
            }
        }
        return sb.toString();
    }

    /** Bounds of a cell: {minLat, maxLat, minLon, maxLon}. */
    public static double[] bounds(String hash) {
        double[] latR = {-90, 90};
        double[] lonR = {-180, 180};
        boolean evenBit = true;
        for (char c : hash.toCharArray()) {
            int idx = BASE32.indexOf(c);
            if (idx < 0) {
                throw new IllegalArgumentException("invalid geohash character: " + c);
            }
            for (int mask = 16; mask > 0; mask >>= 1) {
                double[] r = evenBit ? lonR : latR;
                double mid = (r[0] + r[1]) / 2;
                if ((idx & mask) != 0) {
                    r[0] = mid;
                } else {
                    r[1] = mid;
                }
                evenBit = !evenBit;
            }
        }
        return new double[] {latR[0], latR[1], lonR[0], lonR[1]};
    }

    /**
     * The (up to) eight cells around a cell. Cells at the poles have fewer neighbours;
     * longitude wraps around the antimeridian.
     */
    public static List<String> neighbours(String hash) {
        double[] b = bounds(hash);
        double dLat = b[1] - b[0];
        double dLon = b[3] - b[2];
        double cLat = (b[0] + b[1]) / 2;
        double cLon = (b[2] + b[3]) / 2;
        List<String> out = new ArrayList<>(8);
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                if (i == 0 && j == 0) {
                    continue;
                }
                double lat = cLat + i * dLat;
                if (lat < -90 || lat > 90) {
                    continue;
                }
                double lon = cLon + j * dLon;
                if (lon > 180) {
                    lon -= 360;
                }
                if (lon < -180) {
                    lon += 360;
                }
                out.add(encode(lat, lon, hash.length()));
            }
        }
        return out;
    }

    /** The cell itself followed by its neighbours: what a nearby search reads. */
    public static List<String> cellAndNeighbours(String hash) {
        List<String> out = new ArrayList<>(9);
        out.add(hash);
        out.addAll(neighbours(hash));
        return out;
    }
}
