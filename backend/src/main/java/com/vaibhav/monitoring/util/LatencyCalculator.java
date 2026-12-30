package com.vaibhav.monitoring.util;

import java.util.Arrays;
import java.util.Collection;

/** Small statistics helper used for latency percentiles. Values are in milliseconds. */
public final class LatencyCalculator {

    private LatencyCalculator() {
    }

    public static long percentile(Collection<Integer> values, double percentile) {
        if (values == null || values.isEmpty()) {
            return 0L;
        }
        if (percentile <= 0 || percentile > 100) {
            throw new IllegalArgumentException("percentile must be in (0, 100]");
        }
        int[] sorted = values.stream().mapToInt(Integer::intValue).sorted().toArray();
        int rank = (int) Math.ceil(percentile / 100.0 * sorted.length);
        int index = Math.min(sorted.length - 1, Math.max(0, rank - 1));
        return sorted[index];
    }

    public static double average(Collection<Integer> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        long sum = 0;
        for (Integer value : values) {
            sum += value;
        }
        return Math.round((sum / (double) values.size()) * 100.0) / 100.0;
    }

    public static int max(Collection<Integer> values) {
        return values == null || values.isEmpty() ? 0 : Arrays.stream(values.stream().mapToInt(Integer::intValue).toArray()).max().orElse(0);
    }

    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
