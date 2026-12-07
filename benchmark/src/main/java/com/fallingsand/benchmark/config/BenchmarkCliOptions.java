package com.fallingsand.benchmark.config;

import com.fallingsand.core.strategy.StrategyType;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Parsed command-line options, including explicit source-version policy. */
public record BenchmarkCliOptions(
        BenchmarkConfig config,
        Path outputDirectory,
        String experimentId,
        boolean formalMode,
        boolean allowUnversioned,
        boolean usedDeprecatedActiveRatioAlias
) {
    public static BenchmarkCliOptions parse(String... args) {
        int width = 100;
        int height = 100;
        BenchmarkScenario scenario = BenchmarkScenario.LOW_ACTIVITY;
        SpatialDistribution distribution = SpatialDistribution.UNIFORM;
        int chunkSize = 32;
        long seed = 42L;
        int warmup = 100;
        int ticks = 1_000;
        int repetitions = 1;
        StrategyOrder order = StrategyOrder.ROTATING;
        List<StrategyType> strategies = List.of(
                StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY);
        Path output = Path.of("experiments", "results");
        String experimentId = null;
        Double newRatio = null;
        Double deprecatedRatio = null;
        boolean formal = false;
        boolean allowUnversioned = false;
        boolean ratioFlagRepeated = false;

        for (int i = 0; i < args.length; i++) {
            String key = args[i];
            if (key.equals("--formal")) {
                formal = true;
                continue;
            }
            if (key.equals("--allow-unversioned")) {
                allowUnversioned = true;
                continue;
            }
            if (!key.startsWith("--") || i + 1 >= args.length) {
                throw new IllegalArgumentException("Expected option and value, got: " + key);
            }
            String value = args[++i];
            switch (key) {
                case "--width" -> width = Integer.parseInt(value);
                case "--height" -> height = Integer.parseInt(value);
                case "--scenario" -> scenario = enumValue(BenchmarkScenario.class, value);
                case "--material-occupancy-ratio" -> {
                    ratioFlagRepeated |= newRatio != null;
                    newRatio = Double.parseDouble(value);
                }
                case "--active-ratio" -> {
                    ratioFlagRepeated |= deprecatedRatio != null;
                    deprecatedRatio = Double.parseDouble(value);
                }
                case "--distribution" -> distribution = enumValue(SpatialDistribution.class, value);
                case "--chunk-size" -> chunkSize = Integer.parseInt(value);
                case "--seed" -> seed = Long.parseLong(value);
                case "--warmup" -> warmup = Integer.parseInt(value);
                case "--ticks" -> ticks = Integer.parseInt(value);
                case "--repetitions" -> repetitions = Integer.parseInt(value);
                case "--order" -> order = enumValue(StrategyOrder.class, value);
                case "--strategies" -> strategies = parseStrategies(value);
                case "--output" -> output = Path.of(value);
                case "--experiment-id" -> experimentId = value;
                default -> throw new IllegalArgumentException("Unknown option: " + key);
            }
        }

        if (ratioFlagRepeated) {
            throw new IllegalArgumentException("Specify a material occupancy ratio option only once");
        }
        if (newRatio != null && deprecatedRatio != null) {
            throw new IllegalArgumentException("--material-occupancy-ratio and deprecated --active-ratio "
                    + "cannot be specified together");
        }
        Double requestedRatio = newRatio != null ? newRatio : deprecatedRatio;
        double occupancyRatio = requestedRatio != null ? requestedRatio : scenario.defaultMaterialOccupancyRatio();
        BenchmarkConfig config = new BenchmarkConfig(width, height, scenario, occupancyRatio,
                distribution, chunkSize, seed, warmup, ticks, repetitions, strategies, order);
        return new BenchmarkCliOptions(config, output, experimentId, formal, allowUnversioned,
                deprecatedRatio != null);
    }

    private static List<StrategyType> parseStrategies(String value) {
        List<StrategyType> result = new ArrayList<>();
        for (String token : value.split(",")) result.add(enumValue(StrategyType.class, token));
        return List.copyOf(result);
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
    }
}
