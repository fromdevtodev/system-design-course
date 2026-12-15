package com.fromdevtodev.northside.rides;

/** A driver found near a point, with the straight-line distance in metres. */
public record Candidate(String driverId, double distanceMetres) {
}
