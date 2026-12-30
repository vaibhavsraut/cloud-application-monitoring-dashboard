package com.vaibhav.monitoring.unit;

import com.vaibhav.monitoring.util.LatencyCalculator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LatencyCalculatorTest {

    @Test
    void percentileUsesNearestRank() {
        List<Integer> values = List.of(100, 200, 300, 400, 500, 600, 700, 800, 900, 1000);
        assertEquals(500, LatencyCalculator.percentile(values, 50));
        assertEquals(1000, LatencyCalculator.percentile(values, 95));
        assertEquals(100, LatencyCalculator.percentile(values, 1));
        assertEquals(1000, LatencyCalculator.percentile(values, 100));
    }

    @Test
    void percentileIsIndependentOfInputOrder() {
        List<Integer> values = List.of(900, 100, 500, 300, 700);
        assertEquals(LatencyCalculator.percentile(List.of(100, 300, 500, 700, 900), 50), LatencyCalculator.percentile(values, 50));
    }

    @Test
    void emptyAndNullCollectionsReturnZero() {
        assertEquals(0, LatencyCalculator.percentile(List.of(), 95));
        assertEquals(0, LatencyCalculator.percentile(null, 95));
        assertEquals(0.0, LatencyCalculator.average(List.of()));
        assertEquals(0, LatencyCalculator.max(null));
    }

    @Test
    void averageAndMaxAreRounded() {
        assertEquals(200.0, LatencyCalculator.average(List.of(100, 200, 300)));
        assertEquals(233.33, LatencyCalculator.average(List.of(100, 200, 400)));
        assertEquals(400, LatencyCalculator.max(List.of(100, 400, 200)));
    }

    @Test
    void invalidPercentileIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> LatencyCalculator.percentile(List.of(10), 0));
        assertThrows(IllegalArgumentException.class, () -> LatencyCalculator.percentile(List.of(10), 101));
    }
}
