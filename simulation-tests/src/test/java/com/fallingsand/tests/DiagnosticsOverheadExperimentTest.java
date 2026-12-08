package com.fallingsand.tests;

import com.fallingsand.core.engine.PrimitiveDiagnosticCollector.DiagnosticSnapshot;
import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.StrategyType;
import com.fallingsand.core.strategy.UpdateStrategy;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class DiagnosticsOverheadExperimentTest {
    private static final long SEED = 7312026L;
    private static final int WARMUP_TICKS = 500;
    private static final int MEASURED_TICKS = 500;
    private static final int REPETITIONS = 3;
    private static final int CHUNK_SIZE = 32;

    @Test
    void measureDiagnosticsOverheadMatrix() throws IOException {
        Assumptions.assumeTrue("1".equals(System.getenv("RUN_DIAGNOSTICS_OVERHEAD")),
                "Set RUN_DIAGNOSTICS_OVERHEAD=1 to run this opt-in experiment");
        String outputValue = System.getenv("DIAGNOSTICS_OVERHEAD_OUTPUT");
        assertNotNull(outputValue, "Set DIAGNOSTICS_OVERHEAD_OUTPUT to a new output file path");
        Path output = Path.of(outputValue).toAbsolutePath().normalize();
        Path parent = output.getParent();
        if (parent != null) Files.createDirectories(parent);

        List<String> rows = new ArrayList<>();
        rows.add("experiment_version,grid_width,grid_height,strategy,chunk_size,seed,diagnostics_enabled,repetition,"
                + "warmup_ticks,measured_ticks,median_tick_time_ns,p95_tick_time_ns,total_tick_time_ns,"
                + "total_runtime_ns,diagnostic_snapshot_payload_bytes,initial_state_hash,final_state_hash,"
                + "jdk_version,jvm_vendor,os_name,os_version,os_architecture,available_processors,max_heap_bytes,"
                + "garbage_collectors,jvm_arguments");

        for (int gridSize : new int[]{32, 64}) {
            GridSnapshot initial = createInitialSnapshot(gridSize);
            for (StrategyType strategyType : StrategyType.values()) {
                for (int repetition = 0; repetition < REPETITIONS; repetition++) {
                    boolean[] order = repetition % 2 == 0
                            ? new boolean[]{false, true} : new boolean[]{true, false};
                    Measurement disabled = null;
                    Measurement enabled = null;
                    for (boolean diagnosticsEnabled : order) {
                        Measurement result = measure(gridSize, strategyType, initial, diagnosticsEnabled);
                        if (diagnosticsEnabled) enabled = result;
                        else disabled = result;
                        rows.add(toCsvRow(gridSize, strategyType, repetition, diagnosticsEnabled, initial, result));
                    }
                    assertEquals(disabled.finalHash(), enabled.finalHash(),
                            gridSize + "x" + gridSize + " " + strategyType + " repetition " + repetition);
                }
            }
        }
        Files.write(output, rows, java.nio.charset.StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private static Measurement measure(int gridSize, StrategyType type, GridSnapshot initial,
                                       boolean diagnosticsEnabled) {
        SimulationEngine engine = new SimulationEngine(gridSize, gridSize, SEED);
        engine.setStrategy(createStrategy(type));
        engine.restore(initial, SEED);
        engine.step(WARMUP_TICKS);
        engine.restore(initial, SEED);
        engine.setDiagnosticsEnabled(diagnosticsEnabled);

        long[] tickTimes = new long[MEASURED_TICKS];
        long totalTickTime = 0L;
        long diagnosticPayloadBytes = 0L;
        long start = System.nanoTime();
        for (int tick = 0; tick < MEASURED_TICKS; tick++) {
            TickMetrics metrics = engine.step();
            tickTimes[tick] = metrics.getTickTimeNs();
            totalTickTime += metrics.getTickTimeNs();
            if (diagnosticsEnabled) {
                DiagnosticSnapshot snapshot = engine.diagnosticSnapshot();
                diagnosticPayloadBytes += 4L * (snapshot.candidateCells().length
                        + snapshot.activeCells().length + snapshot.wakeupCells().length
                        + snapshot.moveSources().length + snapshot.moveDestinations().length
                        + snapshot.processedChunks().length + snapshot.activeChunks().length);
            }
        }
        long totalRuntime = System.nanoTime() - start;
        return new Measurement(percentile(tickTimes, 0.50), percentile(tickTimes, 0.95), totalTickTime,
                totalRuntime, diagnosticPayloadBytes, StateHasher.hash64(engine.snapshot()));
    }

    private static GridSnapshot createInitialSnapshot(int gridSize) {
        SimulationEngine engine = new SimulationEngine(gridSize, gridSize, SEED);
        Random random = new Random(SEED);
        for (int y = 0; y < gridSize; y++) {
            for (int x = 0; x < gridSize; x++) {
                double value = random.nextDouble();
                if (value < 0.125) engine.setCell(x, y, MaterialId.SAND);
                else if (value < 0.25) engine.setCell(x, y, MaterialId.WATER);
            }
        }
        return engine.snapshot();
    }

    private static UpdateStrategy createStrategy(StrategyType type) {
        return switch (type) {
            case FULL_GRID -> new FullGridUpdateStrategy();
            case DIRTY_CELL -> new DirtyCellUpdateStrategy();
            case CHUNK_DIRTY -> new ChunkDirtyUpdateStrategy(CHUNK_SIZE);
        };
    }

    private static long percentile(long[] values, double percentile) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        double position = percentile * (sorted.length - 1);
        int lower = (int) position;
        int upper = Math.min(lower + 1, sorted.length - 1);
        double fraction = position - lower;
        return Math.round(sorted[lower] + (sorted[upper] - sorted[lower]) * fraction);
    }

    private static String toCsvRow(int gridSize, StrategyType strategy, int repetition,
                                   boolean diagnosticsEnabled, GridSnapshot initial, Measurement result) {
        String gcNames = ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(bean -> bean.getName()).collect(Collectors.joining(";"));
        String jvmArguments = String.join(" ", ManagementFactory.getRuntimeMXBean().getInputArguments());
        return String.join(",", "1", Integer.toString(gridSize), Integer.toString(gridSize), strategy.name(),
                Integer.toString(CHUNK_SIZE), Long.toString(SEED), Boolean.toString(diagnosticsEnabled),
                Integer.toString(repetition), Integer.toString(WARMUP_TICKS), Integer.toString(MEASURED_TICKS),
                Long.toString(result.medianTickNs()), Long.toString(result.p95TickNs()),
                Long.toString(result.totalTickTimeNs()), Long.toString(result.totalRuntimeNs()),
                Long.toString(result.diagnosticPayloadBytes()), Long.toString(StateHasher.hash64(initial)),
                Long.toString(result.finalHash()), System.getProperty("java.version"),
                csv(System.getProperty("java.vendor")), csv(System.getProperty("os.name")),
                csv(System.getProperty("os.version")), System.getProperty("os.arch"),
                Integer.toString(Runtime.getRuntime().availableProcessors()),
                Long.toString(Runtime.getRuntime().maxMemory()), csv(gcNames), csv(jvmArguments));
    }

    private static String csv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private record Measurement(long medianTickNs, long p95TickNs, long totalTickTimeNs,
                               long totalRuntimeNs, long diagnosticPayloadBytes, long finalHash) {
    }
}
