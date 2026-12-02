package com.fromdevtodev.northside.scaling.sizing;

/** Back-of-the-envelope sizing. Every input is an assumption: change it and the answer changes. */
public final class CapacityPlanner {

    private CapacityPlanner() {}

    /** Little's law for a stable system: requests inside = arrival rate x average time inside. */
    public static double requestsInFlight(double arrivalsPerSecond, double secondsPerRequest) {
        requirePositive(arrivalsPerSecond, "arrivalsPerSecond");
        requirePositive(secondsPerRequest, "secondsPerRequest");
        return arrivalsPerSecond * secondsPerRequest;
    }

    /** Instances needed if every instance works exactly at its sustainable limit. */
    public static int instancesNeeded(double peakRequestsPerSecond, double perInstanceRequestsPerSecond) {
        requirePositive(peakRequestsPerSecond, "peakRequestsPerSecond");
        requirePositive(perInstanceRequestsPerSecond, "perInstanceRequestsPerSecond");
        return (int) Math.ceil(peakRequestsPerSecond / perInstanceRequestsPerSecond);
    }

    /** Adds spare instances so that losing some of them is a non-event. */
    public static int withSpare(int needed, int spare) {
        if (needed < 1 || spare < 0) {
            throw new IllegalArgumentException("needed must be at least 1 and spare cannot be negative");
        }
        return needed + spare;
    }

    /** Connections the database must accept if every instance opens a full pool. */
    public static int databaseConnections(int instances, int poolPerInstance) {
        if (instances < 1 || poolPerInstance < 1) {
            throw new IllegalArgumentException("instances and poolPerInstance must be at least 1");
        }
        return instances * poolPerInstance;
    }

    /** The largest pool each instance can have without exceeding the database limit (minus a reserve). */
    public static int maxPoolPerInstance(int databaseMaxConnections, int reservedConnections, int instances) {
        if (instances < 1 || databaseMaxConnections < 1 || reservedConnections < 0) {
            throw new IllegalArgumentException("invalid arguments");
        }
        return Math.max(0, (databaseMaxConnections - reservedConnections) / instances);
    }

    private static void requirePositive(double value, String name) {
        if (!(value > 0)) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
