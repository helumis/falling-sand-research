package com.fallingsand.benchmark.result;

import java.math.BigDecimal;
import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.core.strategy.StrategyType;

/** Immutable summary for one strategy execution and one repetition. */
public record BenchmarkSummary(
        int schemaVersion,
        String experimentId,
        String runId,
        String runStatus,
        BenchmarkConfig config,
        int repetition,
        int executionOrderIndex,
        StrategyType strategy,
        long initialStateHash,
        long finalStateHash,
        int initialGridCells,
        int initialMaterialCells,
        int initialSandCells,
        int initialWaterCells,
        int initialPotentiallyMovableCells,
        double initialMaterialOccupancyRatio,
        double initialPotentialActiveRatio,
        long initializationTimeNs,
        long warmupTimeNs,
        long totalMeasuredTimeNs,
        BigDecimal meanTickTimeNsExact,
        BigDecimal medianTickTimeNsExact,
        BigDecimal p95TickTimeNsExact,
        BigDecimal p99TickTimeNsExact,
        double meanTickTimeNs,
        double medianTickTimeNs,
        double p95TickTimeNs,
        double p99TickTimeNs,
        long minTickTimeNs,
        long maxTickTimeNs,
        double meanTps,
        long heapUsedBeforeBytes,
        long heapUsedAfterBytes,
        Long gcCountDelta,
        Long gcTimeMsDelta,
        BenchmarkEnvironment environment
) {
}
