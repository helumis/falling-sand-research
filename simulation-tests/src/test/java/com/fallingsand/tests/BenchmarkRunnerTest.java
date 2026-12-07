package com.fallingsand.tests;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkCliOptions;
import com.fallingsand.benchmark.config.BenchmarkScenario;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.benchmark.config.StrategyOrder;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.export.BenchmarkResultWriter;
import com.fallingsand.benchmark.metrics.BenchmarkMetrics;
import com.fallingsand.benchmark.metrics.PercentileCalculator;
import com.fallingsand.benchmark.result.BenchmarkRunResult;
import com.fallingsand.benchmark.runner.BenchmarkRunner;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRules;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.StrategyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchmarkRunnerTest {

    @TempDir
    Path tempDirectory;

    @Test
    void configValidatesDimensionsChunkSizeRatioAndTicks() {
        assertThrows(IllegalArgumentException.class, () -> config(0.1, 1L, 0, 20, allStrategies(), StrategyOrder.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkConfig(
                20, 20, BenchmarkScenario.LOW_ACTIVITY, 0.1, SpatialDistribution.UNIFORM, 12,
                1L, 0, 1, 1, allStrategies(), StrategyOrder.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkConfig(
                20, 20, BenchmarkScenario.LOW_ACTIVITY, 1.01, SpatialDistribution.UNIFORM, 16,
                1L, 0, 1, 1, allStrategies(), StrategyOrder.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkConfig(
                20, 20, BenchmarkScenario.EMPTY_WORLD, 0.01, SpatialDistribution.UNIFORM, 16,
                1L, 0, 1, 1, allStrategies(), StrategyOrder.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkConfig(
                20, 20, BenchmarkScenario.LOW_ACTIVITY, 0.1, SpatialDistribution.UNIFORM, 16,
                1L, -1, 1, 1, allStrategies(), StrategyOrder.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkConfig(
                20, 20, BenchmarkScenario.LOW_ACTIVITY, 0.1, SpatialDistribution.UNIFORM, 16,
                1L, 0, 0, 1, allStrategies(), StrategyOrder.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkConfig(
            20, 20, BenchmarkScenario.LOW_ACTIVITY, 0.1, SpatialDistribution.UNIFORM, 16,
            1L, 0, BenchmarkConfig.MAX_MEASURED_TICKS + 1, 1, allStrategies(), StrategyOrder.FIXED));
    }

    @Test
    void inMemoryConvenienceRunnerRejectsUnboundedResultRetention() {
        BenchmarkConfig large = new BenchmarkConfig(8, 8, BenchmarkScenario.LOW_ACTIVITY, 0.1,
                SpatialDistribution.UNIFORM, 8, 7L, 0, 40_000, 1, allStrategies(), StrategyOrder.FIXED);
        assertThrows(IllegalArgumentException.class, () -> new BenchmarkRunner().run(large));
    }

    @Test
    void sameSeedAndInputsProduceIdenticalInitialSnapshotAndDifferentSeedsVaryIt() {
        BenchmarkConfig first = config(0.4, 17L, 20, 20, allStrategies(), StrategyOrder.FIXED);
        GridSnapshot one = InitialStateFactory.create(first).snapshot();
        GridSnapshot two = InitialStateFactory.create(first).snapshot();
        GridSnapshot otherSeed = InitialStateFactory.create(config(
                0.4, 18L, 20, 20, allStrategies(), StrategyOrder.FIXED)).snapshot();
        assertEquals(one, two);
        assertNotEquals(one, otherSeed);
    }

    @Test
    void distributionAndScenarioAreComposableAndActiveOccupancyIsExact() {
        Set<Double> potentialRatios = new HashSet<>();
        for (SpatialDistribution distribution : SpatialDistribution.values()) {
            BenchmarkConfig config = new BenchmarkConfig(37, 29, BenchmarkScenario.DISTRIBUTED_ACTIVITY,
                    0.25, distribution, 32, 99L, 0, 2, 1, allStrategies(), StrategyOrder.FIXED);
            InitialStateFactory.InitialState state = InitialStateFactory.create(config);
            assertEquals(Math.round(37 * 29 * 0.25), state.activeMaterialCells());
            assertTrue(state.potentiallyMovableCells() <= state.activeMaterialCells());
            assertEquals(state.activeMaterialCells() / (double) (37 * 29), state.materialOccupancyRatio());
            assertEquals(state.potentiallyMovableCells() / (double) (37 * 29), state.potentialActiveRatio());
            assertEquals(state.activeMaterialCells(), state.sandCells() + state.waterCells());
            potentialRatios.add(state.potentialActiveRatio());

            int independentlyCountedPotential = countPotentialMoves(state.snapshot());
            assertEquals(independentlyCountedPotential, state.potentiallyMovableCells());
            assertEquals(state.snapshot(), InitialStateFactory.create(config).snapshot());
        }
        assertTrue(potentialRatios.size() > 1, "Spatial placement should be able to change potential activity");
        BenchmarkConfig empty = new BenchmarkConfig(10, 10, BenchmarkScenario.EMPTY_WORLD, 0.0,
                SpatialDistribution.LOCALIZED, 8, 1L, 0, 1, 1, allStrategies(), StrategyOrder.FIXED);
        InitialStateFactory.InitialState emptyState = InitialStateFactory.create(empty);
        assertEquals(0, emptyState.activeMaterialCells());
        assertEquals(0.0, emptyState.materialOccupancyRatio());
        assertEquals(0.0, emptyState.potentialActiveRatio());
    }

    @Test
    void cliAcceptsDeprecatedRatioAliasAndRejectsBothNamesTogether() {
        BenchmarkCliOptions legacy = BenchmarkCliOptions.parse("--active-ratio", "0.2");
        BenchmarkCliOptions current = BenchmarkCliOptions.parse("--material-occupancy-ratio", "0.2");
        assertTrue(legacy.usedDeprecatedActiveRatioAlias());
        assertFalse(current.usedDeprecatedActiveRatioAlias());
        assertEquals(0.2, legacy.config().materialOccupancyRatio());
        assertEquals(0.2, current.config().materialOccupancyRatio());
        assertThrows(IllegalArgumentException.class, () -> BenchmarkCliOptions.parse(
                "--active-ratio", "0.2", "--material-occupancy-ratio", "0.3"));
    }

    @Test
    void allStrategiesReportSuccessMovesAndExactlyTwoChangedGridPositions() {
        for (StrategyType strategyType : allStrategies()) {
            BenchmarkConfig config = config(0.25, 303L, 24, 24,
                    List.of(strategyType), StrategyOrder.FIXED);
            GridSnapshot initial = InitialStateFactory.create(config).snapshot();
            SimulationEngine engine = engineFor(initial, config.seed(), strategyType);
            for (int tick = 0; tick < 8; tick++) {
                byte[] before = new byte[engine.getGrid().size()];
                engine.getGrid().copyCellsInto(before);
                var metrics = engine.step();
                int changedPositions = 0;
                for (int index = 0; index < before.length; index++) {
                    if (before[index] != engine.getGrid().getCellUnchecked(index)) changedPositions++;
                }
                assertEquals(metrics.getSuccessfulMoves(), metrics.getChangedCells());
                assertEquals(metrics.getSuccessfulMoves() * 2, changedPositions);
                assertEquals(changedPositions, metrics.getChangedGridCells());
            }
        }
    }

    @Test
    void chunkMetricsDistinguishQueuedButUnprocessableChunks() {
        ChunkDirtyUpdateStrategy strategy = new ChunkDirtyUpdateStrategy(8);
        SimulationEngine engine = new SimulationEngine(new SimulationGrid(16, 16), MaterialRegistry.createDefault(),
                new EventKeyedRandom(), strategy, 19L);
        engine.setCell(4, 9, MaterialId.SAND);
        engine.setCell(4, 9, MaterialId.WALL);
        var metrics = engine.step();
        assertEquals(1, metrics.getCandidateCells());
        assertEquals(0, metrics.getEvaluatedMovableCells());
        assertEquals(1, metrics.getProcessedChunks());
        assertEquals(0, metrics.getActiveChunks());
    }

    @Test
    void restoreAfterWarmupRestoresGridTickAndRandomContinuation() {
        BenchmarkConfig config = config(0.35, 2026L, 24, 19, allStrategies(), StrategyOrder.FIXED);
        GridSnapshot initial = InitialStateFactory.create(config).snapshot();
        SimulationGrid grid = new SimulationGrid(24, 19);
        grid.restore(initial);
        SimulationEngine warmed = new SimulationEngine(grid, MaterialRegistry.createDefault(),
                new EventKeyedRandom(), new FullGridUpdateStrategy(), config.seed());
        warmed.step(11);
        warmed.restore(initial, config.seed());
        assertEquals(initial.getTickCount(), warmed.getTickCount());
        assertEquals(StateHasher.hash64(initial), StateHasher.hash64(warmed.getGrid()));

        SimulationGrid freshGrid = new SimulationGrid(24, 19);
        freshGrid.restore(initial);
        SimulationEngine fresh = new SimulationEngine(freshGrid, MaterialRegistry.createDefault(),
                new EventKeyedRandom(), new FullGridUpdateStrategy(), config.seed());
        fresh.step(15);
        warmed.step(15);
        assertEquals(StateHasher.hash64(fresh.getGrid()), StateHasher.hash64(warmed.getGrid()));
        assertEquals(fresh.getTickCount(), warmed.getTickCount());
    }

    @Test
    void everyStrategyHasIdenticalDirectAndWarmupThenRestoreContinuation() {
        BenchmarkConfig config = config(0.42, 314159L, 28, 23, allStrategies(), StrategyOrder.FIXED);
        GridSnapshot initial = InitialStateFactory.create(config).snapshot();
        for (StrategyType strategy : allStrategies()) {
            SimulationEngine direct = engineFor(initial, config.seed(), strategy);
            SimulationEngine warmed = engineFor(initial, config.seed(), strategy);
            warmed.step(17);
            warmed.restore(initial, config.seed());
            assertEquals(initial.getTickCount(), warmed.getTickCount());
            assertEquals(StateHasher.hash64(initial), StateHasher.hash64(warmed.getGrid()));

            for (int tick = 0; tick < 25; tick++) {
                var directMetrics = direct.step();
                var restoredMetrics = warmed.step();
                assertEquals(direct.getTickCount(), warmed.getTickCount());
                assertEquals(StateHasher.hash64(direct.getGrid()), StateHasher.hash64(warmed.getGrid()));
                assertEquals(directMetrics.getCandidateCells(), restoredMetrics.getCandidateCells());
                assertEquals(directMetrics.getEvaluatedMovableCells(), restoredMetrics.getEvaluatedMovableCells());
                assertEquals(directMetrics.getSuccessfulMoves(), restoredMetrics.getSuccessfulMoves());
                assertEquals(directMetrics.getChangedGridCells(), restoredMetrics.getChangedGridCells());
                assertEquals(directMetrics.getProcessedChunks(), restoredMetrics.getProcessedChunks());
                assertEquals(directMetrics.getActiveChunks(), restoredMetrics.getActiveChunks());
            }
        }
    }

    @Test
    void runnerExecutesEveryStrategyFromSameSnapshotAndValidatesFinalEquivalence() {
        BenchmarkConfig config = config(0.3, 73L, 30, 22, allStrategies(), StrategyOrder.FIXED);
        List<BenchmarkRunResult> results = new BenchmarkRunner().run(config);
        assertEquals(3, results.size());
        assertEquals(List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY),
                results.stream().map(result -> result.summary().strategy()).toList());
        long initialHash = results.getFirst().summary().initialStateHash();
        long finalHash = results.getFirst().summary().finalStateHash();
        int expectedActiveCells = (int) Math.round(config.gridWidth() * config.gridHeight()
            * config.materialOccupancyRatio());
        for (BenchmarkRunResult result : results) {
            assertEquals(initialHash, result.summary().initialStateHash());
            assertEquals(finalHash, result.summary().finalStateHash());
            assertEquals(expectedActiveCells, result.summary().initialMaterialCells());
            assertEquals(config.measuredTicks(), result.metrics().size());
            assertEquals(config.measuredTicks(), result.summary().config().measuredTicks());
        }
    }

    @Test
    void metricsCaptureCoreTickMetricsAndTimingPhasesSeparately() {
        BenchmarkConfig config = config(0.2, 101L, 32, 24, allStrategies(), StrategyOrder.FIXED);
        List<BenchmarkRunResult> results = new BenchmarkRunner().run(config);
        for (BenchmarkRunResult result : results) {
            BenchmarkMetrics metrics = result.metrics();
            long sum = 0;
            for (int i = 0; i < metrics.size(); i++) {
                sum += metrics.tickTimeNs(i);
                assertTrue(metrics.tickTimeNs(i) >= 0);
                assertTrue(metrics.candidateCells(i) >= metrics.activeCells(i));
                assertTrue(metrics.changedCells(i) >= 0);
            }
            assertEquals(sum, result.summary().totalMeasuredTimeNs());
            assertEquals(sum / (double) config.measuredTicks(), result.summary().meanTickTimeNs());
            assertTrue(result.summary().initializationTimeNs() >= 0);
            assertTrue(result.summary().warmupTimeNs() >= 0);
            assertTrue(result.summary().meanTps() > 0);
        }
        assertEquals(32 * 24, results.getFirst().metrics().candidateCells(0));
        assertEquals(-1, results.getFirst().metrics().processedChunks(0));
        assertTrue(results.get(2).metrics().processedChunks(0) >= results.get(2).metrics().activeChunks(0));
    }

    @Test
    void executionOrderSupportsFixedRotationAndDeterministicShuffle() {
        List<StrategyType> strategies = allStrategies();
        List<BenchmarkRunResult> fixed = new BenchmarkRunner().run(config(0.1, 44L, 12, 12,
                strategies, StrategyOrder.FIXED, 3));
        assertEquals(List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY,
                        StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY,
                        StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY),
                fixed.stream().map(result -> result.summary().strategy()).toList());

        List<BenchmarkRunResult> rotating = new BenchmarkRunner().run(config(0.1, 44L, 12, 12,
                strategies, StrategyOrder.ROTATING, 3));
        assertEquals(List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY,
                        StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY, StrategyType.FULL_GRID,
                        StrategyType.CHUNK_DIRTY, StrategyType.FULL_GRID, StrategyType.DIRTY_CELL),
                rotating.stream().map(result -> result.summary().strategy()).toList());
        assertEquals(List.of(0, 1, 2, 0, 1, 2, 0, 1, 2),
            rotating.stream().map(result -> result.summary().executionOrderIndex()).toList());
        assertEquals(List.of(0, 0, 0, 1, 1, 1, 2, 2, 2),
            rotating.stream().map(result -> result.summary().repetition()).toList());

        List<StrategyType> shuffledOne = new BenchmarkRunner().run(config(0.1, 44L, 12, 12,
                strategies, StrategyOrder.SHUFFLED, 3)).stream().map(r -> r.summary().strategy()).toList();
        List<StrategyType> shuffledTwo = new BenchmarkRunner().run(config(0.1, 44L, 12, 12,
                strategies, StrategyOrder.SHUFFLED, 3)).stream().map(r -> r.summary().strategy()).toList();
        assertEquals(shuffledOne, shuffledTwo);
    }

    @Test
    void percentileStatisticsUseDocumentedLinearInterpolation() {
        long[] values = {5, 1, 4, 2, 3};
        assertEquals(3.0, PercentileCalculator.median(values));
        assertEquals(4.8, PercentileCalculator.percentile(values, 0.95), 1e-9);
        assertEquals(4.96, PercentileCalculator.percentile(values, 0.99), 1e-9);
        assertEquals(1, PercentileCalculator.min(values));
        assertEquals(5, PercentileCalculator.max(values));
        assertEquals(3.0, PercentileCalculator.mean(values));
        assertThrows(IllegalArgumentException.class, () -> PercentileCalculator.percentile(new long[0], 0.5));
        assertThrows(IllegalArgumentException.class, () -> PercentileCalculator.mean(new long[0]));
        assertThrows(IllegalArgumentException.class, () -> PercentileCalculator.min(new long[0]));
        assertThrows(IllegalArgumentException.class, () -> PercentileCalculator.max(new long[0]));
        assertEquals(7.0, PercentileCalculator.percentile(new long[]{7}, 0.95));
        assertEquals(1.5, PercentileCalculator.percentile(new long[]{1, 2}, 0.50));
        long nearMax = Long.MAX_VALUE;
        assertEquals(0, java.math.BigDecimal.valueOf(nearMax)
            .compareTo(PercentileCalculator.medianDecimal(new long[]{nearMax})));
        assertEquals(new java.math.BigDecimal("9223372036854775806.5"),
            PercentileCalculator.meanDecimal(new long[]{Long.MAX_VALUE - 1, Long.MAX_VALUE}));
        assertEquals(new java.math.BigDecimal("9223372036854775806.5"),
            PercentileCalculator.percentileDecimal(new long[]{Long.MAX_VALUE - 1, Long.MAX_VALUE}, 0.5));
    }

    @Test
    void csvSchemasHaveStableColumnOrderAndEscaping() throws Exception {
        assertEquals(List.of(
            "schema_version", "experiment_id", "run_id", "run_status", "repetition", "total_repetitions",
            "strategy_set",
            "execution_order_mode", "execution_order_index", "seed", "scenario", "scenario_sand_share",
            "strategy", "grid_width", "grid_height", "initial_grid_cells", "chunk_size",
            "material_occupancy_ratio", "per_tick_candidate_cell_ratio", "spatial_distribution",
            "tick", "tick_time_ns",
            "candidate_cells", "evaluated_movable_cells", "successful_moves", "changed_grid_cells",
            "active_chunks", "processed_chunks", "wakeup_calls", "deduplicated_cell_additions",
            "deduplicated_chunk_additions", "buffer_expansions_this_tick", "buffer_expansions_cumulative"
        ), BenchmarkResultWriter.TICK_HEADER);
        assertEquals(List.of(
            "schema_version", "experiment_id", "run_id", "run_status", "repetition", "total_repetitions",
            "strategy_set",
            "execution_order_mode", "execution_order_index", "seed", "scenario", "scenario_sand_share",
            "strategy", "grid_width", "grid_height", "initial_grid_cells", "chunk_size",
            "material_occupancy_ratio", "initial_material_cells", "initial_sand_cells", "initial_water_cells",
            "initial_potentially_movable_cells", "initial_potential_active_ratio", "spatial_distribution",
            "warmup_ticks", "measured_ticks", "initialization_time_ns", "warmup_time_ns",
            "total_measured_time_ns", "mean_tick_time_ns", "median_tick_time_ns", "p95_tick_time_ns",
            "p99_tick_time_ns", "min_tick_time_ns", "max_tick_time_ns", "mean_tps",
            "heap_used_before_bytes", "heap_used_after_bytes", "gc_count_delta", "gc_time_ms_delta",
            "jdk_version", "jvm_vendor", "jvm_name", "jvm_arguments", "operating_system",
            "operating_system_version", "os_architecture", "cpu_model", "available_processors",
            "max_heap_bytes", "garbage_collectors", "git_commit_hash",
            "git_working_tree_clean", "source_revision_status", "git_diff_hash", "unversioned_run",
            "simulation_semantics_version", "generator_version", "experiment_timestamp",
            "initial_state_hash", "final_state_hash"
        ), BenchmarkResultWriter.RUN_HEADER);
        assertEquals("\"a,\"\"b\"\"\nc\"", BenchmarkResultWriter.escape("a,\"b\"\nc"));
        assertEquals("plain", BenchmarkResultWriter.escape("plain"));

        List<BenchmarkRunResult> results = new BenchmarkRunner().run(
                config(0.2, 9L, 16, 12, allStrategies(), StrategyOrder.FIXED));
        BenchmarkResultWriter writer = new BenchmarkResultWriter();
        writer.write(tempDirectory, results);
        List<String> tickLines = Files.readAllLines(tempDirectory.resolve("tick-level.csv"));
        List<String> runLines = Files.readAllLines(tempDirectory.resolve("run-level.csv"));
        assertEquals(BenchmarkResultWriter.TICK_HEADER.size(), parseCsv(tickLines.getFirst()).size());
        assertEquals(BenchmarkResultWriter.RUN_HEADER.size(), parseCsv(runLines.getFirst()).size());
        assertEquals(1 + 3 * 3, tickLines.size());
        assertEquals(1 + 3, runLines.size());
        assertEquals("2", parseCsv(tickLines.get(1)).getFirst());
        assertEquals("2", parseCsv(runLines.get(1)).getFirst());
        int chunkColumn = BenchmarkResultWriter.TICK_HEADER.indexOf("active_chunks");
        assertEquals("", parseCsv(tickLines.get(1)).get(chunkColumn));
        assertEquals("", parseCsv(tickLines.get(4)).get(chunkColumn));
        assertTrue(!parseCsv(tickLines.get(7)).get(chunkColumn).isEmpty());
        assertTrue(BenchmarkResultWriter.RUN_HEADER.contains("jdk_version"));
        assertTrue(BenchmarkResultWriter.RUN_HEADER.contains("git_commit_hash"));
        assertFalse(BenchmarkResultWriter.TICK_HEADER.contains("active_ratio"));
        assertFalse(BenchmarkResultWriter.TICK_HEADER.contains("active_cells"));
        assertFalse(BenchmarkResultWriter.TICK_HEADER.contains("changed_cells"));
        List<String> firstRun = parseCsv(runLines.get(1));
        assertEquals("1", firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("total_repetitions")));
        assertEquals("FULL_GRID;DIRTY_CELL;CHUNK_DIRTY",
            firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("strategy_set")));
        assertEquals("192", firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("initial_grid_cells")));
        assertEquals("38", firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("initial_material_cells")));
        assertEquals(38.0 / 192.0, Double.parseDouble(
            firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("material_occupancy_ratio"))), 1e-12);
        assertFalse(firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("initial_sand_cells")).isEmpty());
        assertFalse(firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("initial_water_cells")).isEmpty());
        assertFalse(firstRun.get(BenchmarkResultWriter.RUN_HEADER.indexOf("initial_potential_active_ratio")).isEmpty());
        int candidateRatioColumn = BenchmarkResultWriter.TICK_HEADER.indexOf("per_tick_candidate_cell_ratio");
        assertEquals(1.0, Double.parseDouble(parseCsv(tickLines.get(1)).get(candidateRatioColumn)), 1e-12);
        assertThrows(java.nio.file.FileAlreadyExistsException.class, () -> writer.write(tempDirectory, results));
    }

    @Test
    void benchmarkRuntimeDoesNotExposeLibgdxAndUnknownEnvironmentValuesAreExplicit() throws Exception {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.badlogic.gdx.Application"));
        BenchmarkEnvironment env = BenchmarkEnvironment.capture();
        assertFalse(env.javaVersion().isBlank());
        assertFalse(env.experimentTimestamp().isBlank());
        assertTrue(env.availableProcessors() > 0);
        assertTrue(env.maxHeapBytes() > 0);
    }

    private static BenchmarkConfig config(
            double ratio, long seed, int width, int height, List<StrategyType> strategies, StrategyOrder order
    ) {
        return config(ratio, seed, width, height, strategies, order, 1);
    }

    private static BenchmarkConfig config(
            double ratio, long seed, int width, int height, List<StrategyType> strategies,
            StrategyOrder order, int repetitions
    ) {
        BenchmarkScenario scenario = ratio == 0.0 ? BenchmarkScenario.EMPTY_WORLD : BenchmarkScenario.DISTRIBUTED_ACTIVITY;
        return new BenchmarkConfig(width, height, scenario, ratio, SpatialDistribution.UNIFORM,
                16, seed, 3, 3, repetitions, strategies, order);
    }

    private static List<StrategyType> allStrategies() {
        return List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY);
    }

    private static int countPotentialMoves(GridSnapshot snapshot) {
        SimulationGrid grid = new SimulationGrid(snapshot.getWidth(), snapshot.getHeight());
        grid.restore(snapshot);
        MaterialRegistry registry = MaterialRegistry.createDefault();
        int count = 0;
        for (int index = 0; index < grid.size(); index++) {
            byte material = grid.getCellUnchecked(index);
            if (material == MaterialId.AIR || material == MaterialId.WALL) continue;
            int y = index / grid.getWidth();
            int x = index - y * grid.getWidth();
            if (MaterialRules.hasPotentialMove(grid, x, y, index, material, registry)) count++;
        }
        return count;
    }

    private static SimulationEngine engineFor(GridSnapshot initial, long seed, StrategyType type) {
        SimulationGrid grid = new SimulationGrid(initial.getWidth(), initial.getHeight());
        grid.restore(initial);
        com.fallingsand.core.strategy.UpdateStrategy strategy = switch (type) {
            case FULL_GRID -> new FullGridUpdateStrategy();
            case DIRTY_CELL -> new DirtyCellUpdateStrategy();
            case CHUNK_DIRTY -> new com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy(16);
        };
        return new SimulationEngine(grid, MaterialRegistry.createDefault(), new EventKeyedRandom(), strategy, seed);
    }

    private static List<String> parseCsv(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted && ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                field.append('"');
                i++;
            } else if (ch == '"') {
                quoted = !quoted;
            } else if (ch == ',' && !quoted) {
                fields.add(field.toString());
                field.setLength(0);
            } else {
                field.append(ch);
            }
        }
        fields.add(field.toString());
        return fields;
    }
}
