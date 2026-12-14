package com.fromdevtodev.northside.stream;

/** One rung of the quality ladder. Bandwidth is in bits per second (video + audio). */
public record Rendition(String name, int height, long bandwidthBps) {

    public Rendition {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        if (height <= 0 || bandwidthBps <= 0) {
            throw new IllegalArgumentException("height and bandwidth must be positive");
        }
    }
}
