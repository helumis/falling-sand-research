package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkScenario;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.core.strategy.StrategyType;

import java.util.List;
import java.util.Objects;

/** Complete, explicit factor definition used to produce a replayable Phase 6 Pilot schedule. */
public record PilotMatrixSpec(
        String pilotId,
        int[] gridSizes,
        double[] materialOccupancyRatios,
        List<SpatialDistribution> distributions,
        List<Long> seeds,
        BenchmarkScenario scenario,
        int[] chunkSizes,
        int warmupTicks,
        int measuredTicks,
        int repetitions,
        PartBComparisonMode partBComparisonMode,
        long orderSeed
) {
    public PilotMatrixSpec {
        if (pilotId == null || !pilotId.matches("[A-Za-z0-9._-]{1,48}")
                || pilotId.equals(".") || pilotId.equals("..")) {
            throw new IllegalArgumentException("pilotId must be 1..48 safe filename characters");
        }
        gridSizes = gridSizes.clone();
        materialOccupancyRatios = materialOccupancyRatios.clone();
        chunkSizes = chunkSizes.clone();
        distributions = List.copyOf(Objects.requireNonNull(distributions, "distributions"));
        seeds = List.copyOf(Objects.requireNonNull(seeds, "seeds"));
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(partBComparisonMode, "partBComparisonMode");
        if (gridSizes.length == 0 || materialOccupancyRatios.length == 0
                || distributions.isEmpty() || seeds.isEmpty() || chunkSizes.length == 0) {
            throw new IllegalArgumentException("Pilot factor lists must be non-empty");
        }
        if (java.util.Arrays.stream(gridSizes).distinct().count() != gridSizes.length
                || java.util.Arrays.stream(materialOccupancyRatios).distinct().count() != materialOccupancyRatios.length
                || new java.util.HashSet<>(distributions).size() != distributions.size()
                || new java.util.HashSet<>(seeds).size() != seeds.size()
                || java.util.Arrays.stream(chunkSizes).distinct().count() != chunkSizes.length) {
            throw new IllegalArgumentException("Pilot factor lists must not contain duplicates");
        }
        for (int size : gridSizes) if (size <= 0) throw new IllegalArgumentException("Grid size must be positive");
        for (double ratio : materialOccupancyRatios) {
            if (!Double.isFinite(ratio) || ratio < 0.0 || ratio > 1.0) {
                throw new IllegalArgumentException("Occupancy ratios must be finite and in [0, 1]");
            }
        }
        for (int chunkSize : chunkSizes) {
            if (chunkSize != 8 && chunkSize != 16 && chunkSize != 32 && chunkSize != 64 && chunkSize != 128) {
                throw new IllegalArgumentException("Chunk sizes must be 8, 16, 32, 64, or 128");
            }
        }
        if (java.util.Arrays.stream(chunkSizes).noneMatch(chunkSize -> chunkSize == 32)) {
            throw new IllegalArgumentException("Pilot Part A requires chunk size 32 as the shared reference cell");
        }
        if (warmupTicks < 0 || measuredTicks <= 0 || repetitions <= 0) {
            throw new IllegalArgumentException("Invalid warm-up, measured tick, or repetition count");
        }
        if (scenario == BenchmarkScenario.EMPTY_WORLD
                && java.util.Arrays.stream(materialOccupancyRatios).anyMatch(ratio -> ratio != 0.0)) {
            throw new IllegalArgumentException("EMPTY_WORLD requires zero material occupancy");
        }
    }

    public static PilotMatrixSpec phase61Defaults(String pilotId, List<Long> seeds,
                                                   PartBComparisonMode partBMode) {
        return new PilotMatrixSpec(pilotId, new int[]{100, 250}, new double[]{0.05, 0.25, 0.50},
                List.of(SpatialDistribution.UNIFORM, SpatialDistribution.CLUSTERED,
                        SpatialDistribution.SCATTERED), seeds, BenchmarkScenario.DISTRIBUTED_ACTIVITY,
                new int[]{8, 16, 32, 64, 128}, 200, 500, 1, partBMode, 0x6A09E667F3BCC909L);
    }

    public static List<StrategyType> allStrategies() {
        return List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY);
    }
}
