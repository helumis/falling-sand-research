package com.fallingsand.benchmark.config;

/** Workload presets. Spatial placement is controlled independently by {@link SpatialDistribution}. */
public enum BenchmarkScenario {
    EMPTY_WORLD(0.0, 0.0),
    LOW_ACTIVITY(0.01, 0.75),
    LOCALIZED_ACTIVITY(0.10, 0.50),
    DISTRIBUTED_ACTIVITY(0.25, 0.50),
    HIGH_ACTIVITY(0.75, 0.25);

    private final double defaultMaterialOccupancyRatio;
    private final double sandShare;

    BenchmarkScenario(double defaultMaterialOccupancyRatio, double sandShare) {
        this.defaultMaterialOccupancyRatio = defaultMaterialOccupancyRatio;
        this.sandShare = sandShare;
    }

    public double defaultMaterialOccupancyRatio() {
        return defaultMaterialOccupancyRatio;
    }

    /** @deprecated Use {@link #defaultMaterialOccupancyRatio()}. */
    @Deprecated(forRemoval = false)
    public double defaultActiveRatio() {
        return defaultMaterialOccupancyRatio;
    }

    public double sandShare() {
        return sandShare;
    }
}
