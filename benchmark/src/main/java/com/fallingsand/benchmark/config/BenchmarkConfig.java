package com.fallingsand.benchmark.config;

import com.fallingsand.core.strategy.StrategyType;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/** Immutable configuration for one reproducible benchmark condition and its repetitions. */
public record BenchmarkConfig(
        int gridWidth,
        int gridHeight,
        BenchmarkScenario scenario,
    double materialOccupancyRatio,
        SpatialDistribution spatialDistribution,
        int chunkSize,
        long seed,
        int warmupTicks,
        int measuredTicks,
        int repetitions,
        List<StrategyType> strategies,
        StrategyOrder strategyOrder
) {
    public static final int MAX_MEASURED_TICKS = 2_000_000;

    public BenchmarkConfig {
        if (gridWidth <= 0 || gridHeight <= 0) {
            throw new IllegalArgumentException("Grid dimensions must be positive");
        }
        Math.multiplyExact(gridWidth, gridHeight);
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(spatialDistribution, "spatialDistribution");
        Objects.requireNonNull(strategyOrder, "strategyOrder");
        if (!Double.isFinite(materialOccupancyRatio)
                || materialOccupancyRatio < 0.0 || materialOccupancyRatio > 1.0) {
            throw new IllegalArgumentException("materialOccupancyRatio must be finite and in [0, 1]");
        }
        if (scenario == BenchmarkScenario.EMPTY_WORLD && materialOccupancyRatio != 0.0) {
            throw new IllegalArgumentException("EMPTY_WORLD requires materialOccupancyRatio=0");
        }
        if (chunkSize != 8 && chunkSize != 16 && chunkSize != 32 && chunkSize != 64 && chunkSize != 128) {
            throw new IllegalArgumentException("chunkSize must be one of 8, 16, 32, 64, 128");
        }
        if (warmupTicks < 0 || measuredTicks <= 0 || repetitions <= 0) {
            throw new IllegalArgumentException("warmupTicks must be >= 0; measuredTicks and repetitions must be > 0");
        }
        if (measuredTicks > MAX_MEASURED_TICKS) {
            throw new IllegalArgumentException("measuredTicks exceeds the per-run metrics memory limit of "
                    + MAX_MEASURED_TICKS);
        }
        Objects.requireNonNull(strategies, "strategies");
        if (strategies.isEmpty() || strategies.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("At least one non-null strategy is required");
        }
        if (EnumSet.copyOf(strategies).size() != strategies.size()) {
            throw new IllegalArgumentException("Strategies must not contain duplicates");
        }
        strategies = List.copyOf(strategies);
    }

    public static BenchmarkConfig defaults() {
        return new BenchmarkConfig(
            100, 100, BenchmarkScenario.LOW_ACTIVITY,
            BenchmarkScenario.LOW_ACTIVITY.defaultMaterialOccupancyRatio(),
                SpatialDistribution.UNIFORM, 32, 42L, 100, 1_000, 1,
                List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY),
                StrategyOrder.ROTATING
        );
    }

    /** @deprecated Use {@link #materialOccupancyRatio()} to avoid confusing occupancy with activity. */
    @Deprecated(forRemoval = false)
    public double activeRatio() {
        return materialOccupancyRatio;
    }

    /** Grid sizes commonly used in the full experiment matrix; custom positive sizes remain valid for smoke tests. */
    public static int[] standardGridSizes() {
        return new int[]{100, 250, 500, 1_000, 2_000};
    }
}
