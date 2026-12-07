package com.fallingsand.benchmark.runner;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkVersions;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.metrics.BenchmarkMetrics;
import com.fallingsand.benchmark.metrics.PercentileCalculator;
import com.fallingsand.benchmark.result.BenchmarkRunResult;
import com.fallingsand.benchmark.result.BenchmarkSummary;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.StrategyType;
import com.fallingsand.core.strategy.UpdateStrategy;

/** Executes warm-up, restores the shared initial snapshot, then records one measured strategy run. */
public final class BenchmarkExecutor {

    public BenchmarkRunResult execute(
            String experimentId,
            String runId,
            BenchmarkConfig config,
            int repetition,
            int executionOrderIndex,
            StrategyType strategyType,
            InitialStateFactory.InitialState initialState,
            long stateGenerationTimeNs,
            long initialStateHash,
            BenchmarkEnvironment environment
    ) {
        GridSnapshot initialSnapshot = initialState.snapshot();
        long initializationStart = System.nanoTime();
        SimulationGrid grid = new SimulationGrid(initialSnapshot.getWidth(), initialSnapshot.getHeight());
        grid.restore(initialSnapshot);
        SimulationEngine engine = new SimulationEngine(
                grid,
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                createStrategy(strategyType, config.chunkSize()),
                config.seed()
        );
        long initializationTimeNs = stateGenerationTimeNs + System.nanoTime() - initializationStart;

        long warmupStart = System.nanoTime();
        engine.step(config.warmupTicks());
        long warmupTimeNs = System.nanoTime() - warmupStart;

        engine.restore(initialSnapshot, config.seed());
        if (engine.getTickCount() != initialSnapshot.getTickCount()) {
            throw new IllegalStateException("Snapshot restore did not restore tick count");
        }
        if (StateHasher.hash64(engine.getGrid()) != initialStateHash) {
            throw new IllegalStateException("Snapshot restore did not restore grid state");
        }

        BenchmarkMetrics metrics = new BenchmarkMetrics(config.measuredTicks());
        BenchmarkEnvironment.RuntimeObservation before = BenchmarkEnvironment.observeRuntime();
        for (int tick = 0; tick < config.measuredTicks(); tick++) {
            metrics.record(tick, engine.step(), strategyType == StrategyType.CHUNK_DIRTY);
        }
        BenchmarkEnvironment.RuntimeObservation after = BenchmarkEnvironment.observeRuntime();
        long finalStateHash = StateHasher.hash64(engine.getGrid());
        if (engine.getTickCount() != initialSnapshot.getTickCount() + config.measuredTicks()) {
            throw new IllegalStateException("Measured run tick count mismatch");
        }

        long[] tickTimes = new long[metrics.size()];
        for (int i = 0; i < tickTimes.length; i++) tickTimes[i] = metrics.tickTimeNs(i);
        long totalMeasuredTimeNs = metrics.totalTickTimeNs();
        double meanTps = totalMeasuredTimeNs == 0L
                ? Double.NaN
                : config.measuredTicks() * 1_000_000_000.0 / totalMeasuredTimeNs;
        BenchmarkSummary summary = new BenchmarkSummary(
            BenchmarkVersions.CSV_SCHEMA_VERSION, experimentId, runId, "COMPLETED", config,
            repetition, executionOrderIndex, strategyType, initialStateHash, finalStateHash,
            initialState.gridCells(), initialState.materialCells(), initialState.sandCells(),
            initialState.waterCells(), initialState.potentiallyMovableCells(),
            initialState.materialOccupancyRatio(), initialState.potentialActiveRatio(),
                initializationTimeNs, warmupTimeNs,
                totalMeasuredTimeNs, PercentileCalculator.meanDecimal(tickTimes),
                PercentileCalculator.medianDecimal(tickTimes),
                PercentileCalculator.percentileDecimal(tickTimes, 0.95),
                PercentileCalculator.percentileDecimal(tickTimes, 0.99),
                PercentileCalculator.mean(tickTimes),
                PercentileCalculator.percentile(tickTimes, 0.50),
                PercentileCalculator.percentile(tickTimes, 0.95),
                PercentileCalculator.percentile(tickTimes, 0.99),
                PercentileCalculator.min(tickTimes), PercentileCalculator.max(tickTimes), meanTps,
                before.heapUsedBytes(), after.heapUsedBytes(), delta(before.gcCount(), after.gcCount()),
                delta(before.gcTimeMs(), after.gcTimeMs()), environment
        );
        return new BenchmarkRunResult(summary, metrics);
    }

    private static UpdateStrategy createStrategy(StrategyType type, int chunkSize) {
        return switch (type) {
            case FULL_GRID -> new FullGridUpdateStrategy();
            case DIRTY_CELL -> new DirtyCellUpdateStrategy();
            case CHUNK_DIRTY -> new ChunkDirtyUpdateStrategy(chunkSize);
        };
    }

    private static Long delta(Long before, Long after) {
        return before == null || after == null ? null : after - before;
    }
}
