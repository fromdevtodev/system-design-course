package com.fromdevtodev.northside.stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

class AbrSelectorTest {

    private static final Rendition P240 = new Rendition("240p", 240, 464_000);
    private static final Rendition P480 = new Rendition("480p", 480, 1_096_000);
    private static final Rendition P720 = new Rendition("720p", 720, 2_628_000);

    private final AbrSelector selector =
            new AbrSelector(List.of(P720, P240, P480), 0.8, Duration.ofSeconds(8));

    @Test
    void fastNetworkAndHealthyBufferPicksTheBest() {
        assertEquals(P720, selector.next(10_000_000, Duration.ofSeconds(20)));
    }

    @Test
    void picksTheBestThatFitsInsideTheSafetyShare() {
        // 2 Mbps * 0.8 = 1.6 Mbps budget: 480p fits (1.096), 720p does not (2.628)
        assertEquals(P480, selector.next(2_000_000, Duration.ofSeconds(20)));
    }

    @Test
    void slowNetworkFallsBackToTheLowestInsteadOfStopping() {
        assertEquals(P240, selector.next(100_000, Duration.ofSeconds(20)));
    }

    @Test
    void nearlyEmptyBufferDegradesEvenOnAFastNetwork() {
        assertEquals(P240, selector.next(10_000_000, Duration.ofSeconds(2)));
    }

    @Test
    void invalidConfigurationIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new AbrSelector(List.of(), 0.8, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new AbrSelector(List.of(P240), 0, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new Rendition("x", 0, 1));
    }
}
