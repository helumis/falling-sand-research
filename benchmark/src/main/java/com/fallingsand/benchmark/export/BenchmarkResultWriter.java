package com.fallingsand.benchmark.export;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkVersions;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.metrics.BenchmarkMetrics;
import com.fallingsand.benchmark.result.BenchmarkRunResult;
import com.fallingsand.benchmark.result.BenchmarkSummary;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;
import com.fallingsand.core.strategy.StrategyType;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;

/** Writes fixed, explicitly versioned V2 tick-level and run-level CSV schemas. */
public final class BenchmarkResultWriter {
    public static final List<String> TICK_HEADER = List.of(
            "schema_version", "experiment_id", "run_id", "run_status", "repetition", "total_repetitions",
            "strategy_set",
            "execution_order_mode", "execution_order_index", "seed", "scenario", "scenario_sand_share",
            "strategy", "grid_width", "grid_height", "initial_grid_cells", "chunk_size",
            "material_occupancy_ratio", "per_tick_candidate_cell_ratio", "spatial_distribution", "tick", "tick_time_ns",
            "candidate_cells", "evaluated_movable_cells", "successful_moves", "changed_grid_cells",
            "active_chunks", "processed_chunks", "wakeup_calls", "deduplicated_cell_additions",
            "deduplicated_chunk_additions", "buffer_expansions_this_tick", "buffer_expansions_cumulative"
    );
    public static final List<String> RUN_HEADER = List.of(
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
    );

    /** @deprecated In-memory/export convenience for small completed result lists; use {@link #begin} for experiments. */
    @Deprecated(forRemoval = false)
    public void write(Path outputDirectory, List<BenchmarkRunResult> results) throws IOException {
        Files.createDirectories(outputDirectory);
        writeTickCsv(outputDirectory.resolve("tick-level.csv"), results);
        writeRunCsv(outputDirectory.resolve("run-level.csv"), results);
    }

    public void writeTickCsv(Path path, List<BenchmarkRunResult> results) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            writeRow(writer, TICK_HEADER);
            for (BenchmarkRunResult result : results) writeTickRows(writer, result);
        }
    }

    public void writeRunCsv(Path path, List<BenchmarkRunResult> results) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            writeRow(writer, RUN_HEADER);
            for (BenchmarkRunResult result : results) writeRunRow(writer, result);
        }
    }

    private static void writeTickRows(BufferedWriter writer, BenchmarkRunResult result) throws IOException {
        BenchmarkSummary summary = result.summary();
        BenchmarkConfig config = summary.config();
        BenchmarkMetrics metrics = result.metrics();
        for (int tick = 0; tick < metrics.size(); tick++) {
            writeRow(writer, List.of(
                    Integer.toString(summary.schemaVersion()), summary.experimentId(), summary.runId(),
                    summary.runStatus(), Integer.toString(summary.repetition()), Integer.toString(config.repetitions()),
                    strategySet(config), config.strategyOrder().name(),
                    Integer.toString(summary.executionOrderIndex()), Long.toString(config.seed()),
                    config.scenario().name(), Double.toString(config.scenario().sandShare()),
                    summary.strategy().name(), Integer.toString(config.gridWidth()),
                    Integer.toString(config.gridHeight()), Integer.toString(summary.initialGridCells()),
                    chunkSize(config, summary), Double.toString(summary.initialMaterialOccupancyRatio()),
                    Double.toString((double) metrics.candidateCells(tick) / summary.initialGridCells()),
                    config.spatialDistribution().name(), Integer.toString(tick),
                    Long.toString(metrics.tickTimeNs(tick)), Integer.toString(metrics.candidateCells(tick)),
                    Integer.toString(metrics.evaluatedMovableCells(tick)),
                    Integer.toString(metrics.successfulMoves(tick)), Integer.toString(metrics.changedGridCells(tick)),
                    optional(metrics.activeChunks(tick)), optional(metrics.processedChunks(tick)),
                    Integer.toString(metrics.wakeupCalls(tick)),
                    Integer.toString(metrics.deduplicatedAdditions(tick)),
                    optional(metrics.deduplicatedChunkAdditions(tick)),
                    Integer.toString(metrics.bufferExpansionsThisTick(tick)),
                    Integer.toString(metrics.bufferExpansionsCumulative(tick))
            ));
        }
    }

    private static void writeRunRow(BufferedWriter writer, BenchmarkRunResult result) throws IOException {
        BenchmarkSummary summary = result.summary();
        BenchmarkConfig config = summary.config();
        BenchmarkEnvironment env = summary.environment();
        writeRow(writer, List.of(
                Integer.toString(summary.schemaVersion()), summary.experimentId(), summary.runId(),
                summary.runStatus(), Integer.toString(summary.repetition()), Integer.toString(config.repetitions()),
                strategySet(config), config.strategyOrder().name(),
                Integer.toString(summary.executionOrderIndex()), Long.toString(config.seed()),
                config.scenario().name(), Double.toString(config.scenario().sandShare()),
                summary.strategy().name(), Integer.toString(config.gridWidth()), Integer.toString(config.gridHeight()),
                Integer.toString(summary.initialGridCells()), chunkSize(config, summary),
                Double.toString(summary.initialMaterialOccupancyRatio()), Integer.toString(summary.initialMaterialCells()),
                Integer.toString(summary.initialSandCells()), Integer.toString(summary.initialWaterCells()),
                Integer.toString(summary.initialPotentiallyMovableCells()),
                Double.toString(summary.initialPotentialActiveRatio()), config.spatialDistribution().name(),
                Integer.toString(config.warmupTicks()), Integer.toString(config.measuredTicks()),
                Long.toString(summary.initializationTimeNs()), Long.toString(summary.warmupTimeNs()),
                Long.toString(summary.totalMeasuredTimeNs()), summary.meanTickTimeNsExact().toPlainString(),
                summary.medianTickTimeNsExact().toPlainString(), summary.p95TickTimeNsExact().toPlainString(),
                summary.p99TickTimeNsExact().toPlainString(),
                Long.toString(summary.minTickTimeNs()), Long.toString(summary.maxTickTimeNs()),
                number(summary.meanTps()), Long.toString(summary.heapUsedBeforeBytes()),
                Long.toString(summary.heapUsedAfterBytes()), nullable(summary.gcCountDelta()),
                nullable(summary.gcTimeMsDelta()), env.javaVersion(), env.jvmVendor(), env.jvmName(), env.jvmArguments(),
                env.operatingSystem(), env.operatingSystemVersion(), env.osArchitecture(), env.cpuModel(),
                Integer.toString(env.availableProcessors()),
                Long.toString(env.maxHeapBytes()), env.garbageCollectors(), env.gitCommitHash(),
                nullable(env.gitWorkingTreeClean()), env.sourceRevisionStatus(), env.gitDiffHash(),
                Boolean.toString(env.unversionedRun()), env.simulationSemanticsVersion(), env.generatorVersion(),
                env.experimentTimestamp(), Long.toString(summary.initialStateHash()),
                Long.toString(summary.finalStateHash())
        ));
    }

    public ExperimentSession begin(Path outputParent, String experimentId, BenchmarkConfig config,
                                   BenchmarkEnvironment environment) throws IOException {
        if (experimentId == null || !experimentId.matches("[A-Za-z0-9._-]{1,120}")) {
            throw new IllegalArgumentException("experimentId must contain only letters, digits, dot, underscore, or hyphen");
        }
        if (experimentId.equals(".") || experimentId.equals("..")) {
            throw new IllegalArgumentException("experimentId must not be a relative path component");
        }
        Files.createDirectories(outputParent);
        Path experimentDirectory = outputParent.resolve(experimentId);
        Files.createDirectory(experimentDirectory); // Never overwrite a prior experiment.
        return new ExperimentSession(experimentDirectory, experimentId, config, environment);
    }

    public final class ExperimentSession implements com.fallingsand.benchmark.runner.BenchmarkRunListener, AutoCloseable {
        private final Path directory;
        private final Path tickPartial;
        private final Path runPartial;
        private final String experimentId;
        private final BenchmarkConfig config;
        private final BenchmarkEnvironment environment;
        private final BufferedWriter tickWriter;
        private final BufferedWriter runWriter;
        private int completedRuns;
        private String currentRunId = "";
        private String currentRunStatus = "NOT_STARTED";
        private String experimentStatus = "RUNNING";
        private boolean writersClosed;
        private String snapshotArchivePath = "";
        private SnapshotArchive.ArchiveMetadata snapshotArchiveMetadata;
        private long snapshotLoadTimeNs;

        private ExperimentSession(Path directory, String experimentId, BenchmarkConfig config,
                                  BenchmarkEnvironment environment) throws IOException {
            this.directory = directory;
            this.experimentId = experimentId;
            this.config = config;
            this.environment = environment;
            this.tickPartial = directory.resolve("tick-level.csv.partial");
            this.runPartial = directory.resolve("run-level.csv.partial");
            writeStatus();
            BufferedWriter openedTick = null;
            BufferedWriter openedRun = null;
            try {
                openedTick = Files.newBufferedWriter(tickPartial, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                openedRun = Files.newBufferedWriter(runPartial, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                writeRow(openedTick, TICK_HEADER);
                writeRow(openedRun, RUN_HEADER);
                openedTick.flush();
                openedRun.flush();
            } catch (IOException exception) {
                if (openedTick != null) try { openedTick.close(); } catch (IOException closeFailure) {
                    exception.addSuppressed(closeFailure);
                }
                if (openedRun != null) try { openedRun.close(); } catch (IOException closeFailure) {
                    exception.addSuppressed(closeFailure);
                }
                experimentStatus = "FAILED";
                writeStatus(exception.getClass().getName() + ": " + safeStatusText(exception.getMessage()));
                throw exception;
            }
            this.tickWriter = openedTick;
            this.runWriter = openedRun;
        }

        public Path experimentDirectory() {
            return directory;
        }

        public void recordSnapshotArchive(String relativePath, SnapshotArchive.ArchiveMetadata metadata,
                                          long loadTimeNs) throws IOException {
            if (relativePath == null || relativePath.isBlank() || metadata == null || loadTimeNs < 0L) {
                throw new IllegalArgumentException("Invalid snapshot archive provenance");
            }
            this.snapshotArchivePath = relativePath;
            this.snapshotArchiveMetadata = metadata;
            this.snapshotLoadTimeNs = loadTimeNs;
            writeStatus();
        }

        @Override
        public void onRunStarted(String runId, int repetition, int executionOrderIndex,
                                 StrategyType strategy) throws IOException {
            if (currentRunStatus.equals("RUNNING")) {
                throw new IllegalStateException("A benchmark Run is already marked RUNNING: " + currentRunId);
            }
            if (!runId.startsWith(experimentId + "-r")) {
                throw new IllegalArgumentException("runId must belong to experiment " + experimentId);
            }
            currentRunId = runId;
            currentRunStatus = "RUNNING";
            writeStatus();
        }

        @Override
        public void onRunCompleted(BenchmarkRunResult result) throws IOException {
            if (!result.summary().experimentId().equals(experimentId)
                    || !result.summary().runId().equals(currentRunId)) {
                throw new IllegalStateException("Completed result does not match the currently journaled run");
            }
            writeTickRows(tickWriter, result);
            writeRunRow(runWriter, result);
            tickWriter.flush();
            runWriter.flush();
            completedRuns++;
            currentRunStatus = "COMPLETED";
            writeStatus();
        }

        public void complete() throws IOException {
            int expectedRuns = Math.multiplyExact(config.repetitions(), config.strategies().size());
            if (completedRuns != expectedRuns || !currentRunStatus.equals("COMPLETED")) {
                throw new IllegalStateException("Cannot mark incomplete experiment complete: "
                        + completedRuns + "/" + expectedRuns + " runs completed");
            }
            closeWriters();
            moveFinalFile(tickPartial, directory.resolve("tick-level.csv"));
            moveFinalFile(runPartial, directory.resolve("run-level.csv"));
            experimentStatus = "COMPLETED";
            currentRunId = "";
            currentRunStatus = "NONE";
            writeStatus();
        }

        public void fail(Throwable failure) {
            if (experimentStatus.equals("COMPLETED")) return;
            experimentStatus = "FAILED";
            if (currentRunStatus.equals("RUNNING")) currentRunStatus = "INCOMPLETE";
            try {
                closeWriters();
                writeStatus(failure.getClass().getName() + ": " + safeStatusText(failure.getMessage()));
            } catch (IOException ignored) {
                // The last durable manifest remains RUNNING, which is not a completed result.
            }
        }

        @Override
        public void close() throws IOException {
            if (!writersClosed) {
                closeWriters();
                if (!experimentStatus.equals("COMPLETED")) {
                    if (currentRunStatus.equals("RUNNING")) currentRunStatus = "INCOMPLETE";
                    if (experimentStatus.equals("RUNNING")) experimentStatus = "INCOMPLETE";
                    writeStatus();
                }
            }
        }

        private void closeWriters() throws IOException {
            if (!writersClosed) {
                IOException failure = null;
                try { tickWriter.close(); } catch (IOException exception) { failure = exception; }
                try { runWriter.close(); } catch (IOException exception) {
                    if (failure == null) failure = exception;
                    else failure.addSuppressed(exception);
                }
                writersClosed = true;
                if (failure != null) throw failure;
            }
        }

        private void writeStatus() throws IOException {
            writeStatus("");
        }

        private void writeStatus(String error) throws IOException {
            Path temporary = directory.resolve("experiment-status.properties.tmp");
            Path manifest = directory.resolve("experiment-status.properties");
            List<String> lines = List.of(
                    "schema_version=" + BenchmarkVersions.CSV_SCHEMA_VERSION,
                    "experiment_id=" + experimentId,
                    "experiment_status=" + experimentStatus,
                    "current_run_id=" + currentRunId,
                    "current_run_status=" + currentRunStatus,
                    "completed_runs=" + completedRuns,
                    "grid_width=" + config.gridWidth(),
                    "grid_height=" + config.gridHeight(),
                    "scenario=" + config.scenario().name(),
                    "scenario_sand_share=" + config.scenario().sandShare(),
                    "material_occupancy_ratio=" + config.materialOccupancyRatio(),
                    "spatial_distribution=" + config.spatialDistribution().name(),
                    "chunk_size=" + config.chunkSize(),
                    "seed=" + config.seed(),
                    "warmup_ticks=" + config.warmupTicks(),
                    "measured_ticks=" + config.measuredTicks(),
                    "repetitions=" + config.repetitions(),
                    "strategies=" + config.strategies(),
                    "strategy_order=" + config.strategyOrder().name(),
                    "git_commit_hash=" + environment.gitCommitHash(),
                    "git_working_tree_clean=" + nullable(environment.gitWorkingTreeClean()),
                    "source_revision_status=" + environment.sourceRevisionStatus(),
                    "git_diff_hash=" + environment.gitDiffHash(),
                    "unversioned_run=" + environment.unversionedRun(),
                    "jdk_version=" + environment.javaVersion(),
                    "jvm_vendor=" + environment.jvmVendor(),
                    "jvm_name=" + environment.jvmName(),
                    "jvm_arguments=" + safeStatusText(environment.jvmArguments()),
                    "operating_system=" + environment.operatingSystem(),
                    "operating_system_version=" + environment.operatingSystemVersion(),
                    "os_architecture=" + environment.osArchitecture(),
                    "cpu_model=" + safeStatusText(environment.cpuModel()),
                    "available_processors=" + environment.availableProcessors(),
                    "maximum_heap_bytes=" + environment.maxHeapBytes(),
                    "simulation_semantics_version=" + environment.simulationSemanticsVersion(),
                    "generator_version=" + environment.generatorVersion(),
                    "experiment_timestamp=" + environment.experimentTimestamp(),
                    "snapshot_archive_path=" + snapshotArchivePath,
                    "snapshot_format_version=" + (snapshotArchiveMetadata == null ? "" : snapshotArchiveMetadata.formatVersion()),
                    "snapshot_grid_hash64=" + (snapshotArchiveMetadata == null ? "" : snapshotArchiveMetadata.stateHash64()),
                    "snapshot_grid_sha256=" + (snapshotArchiveMetadata == null ? "" : snapshotArchiveMetadata.stateHashSha256()),
                    "snapshot_file_size_bytes=" + (snapshotArchiveMetadata == null ? "" : snapshotArchiveMetadata.fileSizeBytes()),
                    "snapshot_export_time_ns=" + (snapshotArchiveMetadata == null ? "" : snapshotArchiveMetadata.ioTimeNs()),
                    "snapshot_load_time_ns=" + (snapshotArchiveMetadata == null ? "" : snapshotLoadTimeNs),
                    "error=" + safeStatusText(error)
            );
            Files.write(temporary, lines, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            try {
                Files.move(temporary, manifest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                Files.move(temporary, manifest, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static String safeStatusText(String value) {
        if (value == null) return "";
        return value.replace('\n', ' ').replace('\r', ' ');
    }

    private static void moveFinalFile(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
            Files.move(source, destination);
        }
    }

    private static String chunkSize(BenchmarkConfig config, BenchmarkSummary summary) {
        return summary.strategy() == StrategyType.CHUNK_DIRTY ? Integer.toString(config.chunkSize()) : "";
    }

    private static String strategySet(BenchmarkConfig config) {
        return String.join(";", config.strategies().stream().map(StrategyType::name).toList());
    }

    private static String optional(int value) {
        return value < 0 ? "" : Integer.toString(value);
    }

    private static String number(double value) {
        return Double.isFinite(value) ? Double.toString(value) : "";
    }

    private static String nullable(Long value) {
        return value == null ? "" : value.toString();
    }

    private static String nullable(Boolean value) {
        return value == null ? "" : value.toString();
    }

    private static void writeRow(BufferedWriter writer, List<String> fields) throws IOException {
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) writer.write(',');
            writer.write(escape(fields.get(i)));
        }
        writer.newLine();
    }

    /** RFC 4180-style quoting for commas, quotes, CR, and LF. */
    public static String escape(String value) {
        if (value == null) return "";
        boolean quote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0;
        if (!quote) return value;
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    public static int schemaVersion() {
        return BenchmarkVersions.CSV_SCHEMA_VERSION;
    }
}
