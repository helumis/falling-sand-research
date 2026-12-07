package com.fallingsand.benchmark.metrics;

import java.util.Arrays;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Percentiles use linear interpolation at position p * (n - 1). */
public final class PercentileCalculator {
    private PercentileCalculator() {
    }

    public static double percentile(long[] values, double percentile) {
        return percentileDecimal(values, percentile).doubleValue();
    }

    public static BigDecimal percentileDecimal(long[] values, double percentile) {
        if (values.length == 0) {
            throw new IllegalArgumentException("At least one value is required");
        }
        if (!Double.isFinite(percentile) || percentile < 0.0 || percentile > 1.0) {
            throw new IllegalArgumentException("percentile must be in [0, 1]");
        }
        long[] sorted = Arrays.copyOf(values, values.length);
        Arrays.sort(sorted);
        BigDecimal position = BigDecimal.valueOf(percentile)
                .multiply(BigDecimal.valueOf(sorted.length - 1L));
        int lower = position.setScale(0, RoundingMode.FLOOR).intValueExact();
        int upper = Math.min(lower + 1, sorted.length - 1);
        BigDecimal fraction = position.subtract(BigDecimal.valueOf(lower));
        return BigDecimal.valueOf(sorted[lower]).add(
                BigDecimal.valueOf(sorted[upper]).subtract(BigDecimal.valueOf(sorted[lower]))
                        .multiply(fraction));
    }

    public static double mean(long[] values) {
        return meanDecimal(values).doubleValue();
    }

    public static BigDecimal meanDecimal(long[] values) {
        if (values.length == 0) {
            throw new IllegalArgumentException("At least one value is required");
        }
        BigDecimal total = BigDecimal.ZERO;
        for (long value : values) total = total.add(BigDecimal.valueOf(value));
        return total.divide(BigDecimal.valueOf(values.length), MathContext.DECIMAL128);
    }

    public static double median(long[] values) {
        return percentile(values, 0.50);
    }

    public static BigDecimal medianDecimal(long[] values) {
        return percentileDecimal(values, 0.50);
    }

    public static long min(long[] values) {
        if (values.length == 0) throw new IllegalArgumentException("At least one value is required");
        long result = values[0];
        for (int i = 1; i < values.length; i++) result = Math.min(result, values[i]);
        return result;
    }

    public static long max(long[] values) {
        if (values.length == 0) throw new IllegalArgumentException("At least one value is required");
        long result = values[0];
        for (int i = 1; i < values.length; i++) result = Math.max(result, values[i]);
        return result;
    }
}
