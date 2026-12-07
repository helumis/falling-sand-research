package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkScenario;
import com.fallingsand.benchmark.config.BenchmarkVersions;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.benchmark.config.StrategyOrder;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.export.BenchmarkResultWriter;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.strategy.StrategyType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Inspectable/replayable CSV experiment schedule with immutable Snapshot archive references. */
public record PilotSchedule(int manifestVersion, String pilotId, BenchmarkEnvironment environment,
                            List<PilotExperimentPlan> experiments) {
    public static final int MANIFEST_VERSION = 1;
    public static final List<String> HEADER = List.of(
            "manifest_version", "pilot_id", "planned_experiment_count", "part", "workload_block_id", "experiment_id",
            "snapshot_path", "snapshot_format_version", "snapshot_seed", "snapshot_tick_count",
            "snapshot_grid_width", "snapshot_grid_height", "snapshot_grid_cells", "snapshot_hash64",
            "snapshot_sha256", "snapshot_file_size_bytes", "snapshot_export_time_ns",
            "initial_material_cells", "initial_sand_cells", "initial_water_cells",
            "initial_potentially_movable_cells", "actual_material_occupancy_ratio", "initial_potential_active_ratio",
            "grid_width", "grid_height", "scenario", "scenario_sand_share", "material_occupancy_ratio",
            "spatial_distribution", "seed", "strategies_in_execution_order", "chunk_size",
            "warmup_ticks", "measured_ticks", "repetitions", "strategy_order_mode", "order_seed",
            "jdk_version", "jvm_vendor", "jvm_name", "jvm_arguments", "operating_system",
            "operating_system_version", "os_architecture", "cpu_model", "available_processors", "max_heap_bytes",
            "garbage_collectors", "git_commit_hash", "git_working_tree_clean", "source_revision_status",
            "git_diff_hash", "simulation_semantics_version", "generator_version", "schema_version",
            "experiment_timestamp", "unversioned_run"
    );

    public PilotSchedule {
        experiments = List.copyOf(experiments);
        if (manifestVersion != MANIFEST_VERSION) {
            throw new IllegalArgumentException("Unsupported Pilot Manifest version: " + manifestVersion);
        }
        if (pilotId == null || pilotId.isBlank() || environment == null || experiments.isEmpty()) {
            throw new IllegalArgumentException("Pilot schedule requires ID, environment, and experiments");
        }
        validateUniqueEntries(experiments);
    }

    public void writeNew(Path path) throws IOException {
        if (Files.exists(path)) throw new java.nio.file.FileAlreadyExistsException(path.toString());
        Path parent = path.toAbsolutePath().normalize().getParent();
        if (parent != null) Files.createDirectories(parent);
        List<String> lines = new ArrayList<>(experiments.size() + 1);
        lines.add(encodeRow(HEADER));
        for (PilotExperimentPlan plan : experiments) lines.add(encodeRow(row(plan)));
        Files.write(path, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    public static PilotSchedule read(Path path) throws IOException {
        List<List<String>> rows = parseCsv(Files.readString(path, StandardCharsets.UTF_8));
        if (rows.isEmpty() || !rows.getFirst().equals(HEADER)) {
            throw new IOException("Pilot Schedule header mismatch or empty manifest");
        }
        List<PilotExperimentPlan> experiments = new ArrayList<>(rows.size() - 1);
        PilotScheduleEnvironment environment = null;
        String pilotId = null;
        Integer plannedCount = null;
        Path parent = path.toAbsolutePath().normalize().getParent();
        for (int rowIndex = 1; rowIndex < rows.size(); rowIndex++) {
            List<String> row = rows.get(rowIndex);
            if (row.size() != HEADER.size()) throw new IOException("Pilot Schedule column count mismatch at row " + rowIndex);
            try {
                int column = 0;
                int manifestVersion = integer(row, column++);
                if (manifestVersion != MANIFEST_VERSION) throw new IOException("Unsupported manifest version: " + manifestVersion);
                String rowPilotId = value(row, column++);
                int rowPlannedCount = integer(row, column++);
                if (plannedCount == null) plannedCount = rowPlannedCount;
                else if (plannedCount != rowPlannedCount) throw new IOException("Planned count changes within schedule");
                String part = value(row, column++);
                String workloadId = value(row, column++);
                String experimentId = value(row, column++);
                String snapshotRel = value(row, column++);
                int archiveVersion = integer(row, column++);
                long snapshotSeed = longValue(row, column++);
                long snapshotTick = longValue(row, column++);
                int snapshotWidth = integer(row, column++);
                int snapshotHeight = integer(row, column++);
                int snapshotCells = integer(row, column++);
                long snapshotHash = longValue(row, column++);
                String snapshotSha = value(row, column++);
                long snapshotBytes = longValue(row, column++);
                long snapshotWriteNs = longValue(row, column++);
                int actualMaterials = integer(row, column++);
                int sand = integer(row, column++);
                int water = integer(row, column++);
                int potential = integer(row, column++);
                double actualOccupancy = decimal(row, column++);
                double potentialRatio = decimal(row, column++);
                int width = integer(row, column++);
                int height = integer(row, column++);
                BenchmarkScenario scenario = BenchmarkScenario.valueOf(value(row, column++));
                double sandShare = decimal(row, column++);
                double targetOccupancy = decimal(row, column++);
                SpatialDistribution distribution = SpatialDistribution.valueOf(value(row, column++));
                long seed = longValue(row, column++);
                List<StrategyType> strategies = parseStrategies(value(row, column++));
                int chunkSize = integer(row, column++);
                int warmup = integer(row, column++);
                int measured = integer(row, column++);
                int repetitions = integer(row, column++);
                StrategyOrder strategyOrder = StrategyOrder.valueOf(value(row, column++));
                long orderSeed = longValue(row, column++);
                PilotScheduleEnvironment rowEnvironment = readEnvironment(row, column);
                if (rowEnvironment.schemaVersion() != BenchmarkVersions.CSV_SCHEMA_VERSION
                    || !rowEnvironment.generatorVersion().equals(BenchmarkVersions.GENERATOR_VERSION)
                    || !rowEnvironment.simulationSemanticsVersion()
                        .equals(BenchmarkVersions.SIMULATION_SEMANTICS_VERSION)) {
                    throw new IOException("Schedule was generated with incompatible Benchmark/Semantics versions");
                }
                if (pilotId == null) {
                    pilotId = rowPilotId;
                    environment = rowEnvironment;
                } else if (!pilotId.equals(rowPilotId) || !environment.equals(rowEnvironment)) {
                    throw new IOException("Pilot ID or environment changes within schedule");
                }
                Path snapshotPath = parent.resolve(snapshotRel).normalize();
                if (!snapshotPath.startsWith(parent)) throw new IOException("Snapshot path escapes schedule directory");
                SnapshotArchive.ArchivedSnapshot archive = SnapshotArchive.read(snapshotPath);
                SnapshotArchive.ArchiveMetadata meta = archive.metadata();
                if (archiveVersion != meta.formatVersion() || snapshotSeed != archive.seed()
                        || snapshotTick != meta.tickCount() || snapshotWidth != meta.gridWidth()
                        || snapshotHeight != meta.gridHeight() || snapshotCells != meta.cellCount()
                        || snapshotHash != meta.stateHash64() || !snapshotSha.equals(meta.stateHashSha256())
                        || snapshotBytes != meta.fileSizeBytes()) {
                    throw new IOException("Snapshot archive does not match scheduled provenance at row " + rowIndex);
                }
                InitialStateFactory.InitialState state = InitialStateFactory.inspect(archive.snapshot());
                if (seed != archive.seed() || width != snapshotWidth || height != snapshotHeight
                        || actualMaterials != state.materialCells() || sand != state.sandCells()
                        || water != state.waterCells() || potential != state.potentiallyMovableCells()
                        || Double.compare(actualOccupancy, state.materialOccupancyRatio()) != 0
                        || Double.compare(potentialRatio, state.potentialActiveRatio()) != 0
                        || Double.compare(sandShare, scenario.sandShare()) != 0) {
                    throw new IOException("Scheduled workload metadata does not match archived snapshot at row " + rowIndex);
                }
                BenchmarkConfig config = new BenchmarkConfig(width, height, scenario, targetOccupancy,
                        distribution, chunkSize, seed, warmup, measured, repetitions, strategies, strategyOrder);
                SnapshotArchive.ArchiveMetadata scheduledMetadata = new SnapshotArchive.ArchiveMetadata(
                        archiveVersion, snapshotWidth, snapshotHeight, snapshotTick, snapshotSeed, snapshotCells,
                        snapshotHash, snapshotSha, snapshotBytes, snapshotWriteNs);
                experiments.add(new PilotExperimentPlan(part, workloadId, experimentId, snapshotRel, config,
                        state, scheduledMetadata, orderSeed));
            } catch (RuntimeException exception) {
                throw new IOException("Invalid Pilot Schedule row " + rowIndex, exception);
            }
        }
        if (pilotId == null || environment == null) throw new IOException("Pilot Schedule contains no entries");
        if (plannedCount == null || experiments.size() != plannedCount) {
            throw new IOException("Pilot Schedule is missing or has extra Experiment rows");
        }
        return new PilotSchedule(MANIFEST_VERSION, pilotId, environment.toBenchmarkEnvironment(), experiments);
    }

    public int expectedRunCount() {
        return experiments.stream().mapToInt(plan -> plan.config().repetitions() * plan.config().strategies().size()).sum();
    }

    private List<String> row(PilotExperimentPlan plan) {
        BenchmarkConfig config = plan.config();
        InitialStateFactory.InitialState state = plan.initialState();
        SnapshotArchive.ArchiveMetadata snapshot = plan.snapshotMetadata();
        List<String> fields = new ArrayList<>(HEADER.size());
        fields.add(Integer.toString(MANIFEST_VERSION));
        fields.add(pilotId);
        fields.add(Integer.toString(experiments.size()));
        fields.add(plan.part());
        fields.add(plan.workloadBlockId());
        fields.add(plan.experimentId());
        fields.add(plan.snapshotRelativePath());
        fields.add(Integer.toString(snapshot.formatVersion()));
        fields.add(Long.toString(snapshot.seed()));
        fields.add(Long.toString(snapshot.tickCount()));
        fields.add(Integer.toString(snapshot.gridWidth()));
        fields.add(Integer.toString(snapshot.gridHeight()));
        fields.add(Integer.toString(snapshot.cellCount()));
        fields.add(Long.toString(snapshot.stateHash64()));
        fields.add(snapshot.stateHashSha256());
        fields.add(Long.toString(snapshot.fileSizeBytes()));
        fields.add(Long.toString(snapshot.ioTimeNs()));
        fields.add(Integer.toString(state.materialCells()));
        fields.add(Integer.toString(state.sandCells()));
        fields.add(Integer.toString(state.waterCells()));
        fields.add(Integer.toString(state.potentiallyMovableCells()));
        fields.add(Double.toString(state.materialOccupancyRatio()));
        fields.add(Double.toString(state.potentialActiveRatio()));
        fields.add(Integer.toString(config.gridWidth()));
        fields.add(Integer.toString(config.gridHeight()));
        fields.add(config.scenario().name());
        fields.add(Double.toString(config.scenario().sandShare()));
        fields.add(Double.toString(config.materialOccupancyRatio()));
        fields.add(config.spatialDistribution().name());
        fields.add(Long.toString(config.seed()));
        fields.add(String.join(";", config.strategies().stream().map(StrategyType::name).toList()));
        fields.add(Integer.toString(config.chunkSize()));
        fields.add(Integer.toString(config.warmupTicks()));
        fields.add(Integer.toString(config.measuredTicks()));
        fields.add(Integer.toString(config.repetitions()));
        fields.add(config.strategyOrder().name());
        fields.add(Long.toString(plan.orderSeed()));
        addEnvironment(fields, environment);
        return fields;
    }

    private static void addEnvironment(List<String> fields, BenchmarkEnvironment env) {
        fields.add(env.javaVersion()); fields.add(env.jvmVendor()); fields.add(env.jvmName());
        fields.add(env.jvmArguments()); fields.add(env.operatingSystem()); fields.add(env.operatingSystemVersion());
        fields.add(env.osArchitecture()); fields.add(env.cpuModel()); fields.add(Integer.toString(env.availableProcessors()));
        fields.add(Long.toString(env.maxHeapBytes())); fields.add(env.garbageCollectors()); fields.add(env.gitCommitHash());
        fields.add(env.gitWorkingTreeClean() == null ? "" : env.gitWorkingTreeClean().toString());
        fields.add(env.sourceRevisionStatus()); fields.add(env.gitDiffHash());
        fields.add(env.simulationSemanticsVersion()); fields.add(env.generatorVersion());
        fields.add(Integer.toString(env.schemaVersion())); fields.add(env.experimentTimestamp());
        fields.add(Boolean.toString(env.unversionedRun()));
    }

    private static PilotScheduleEnvironment readEnvironment(List<String> row, int start) throws IOException {
        return new PilotScheduleEnvironment(value(row, start), value(row, start + 1), value(row, start + 2),
                value(row, start + 3), value(row, start + 4), value(row, start + 5), value(row, start + 6),
                value(row, start + 7), integer(row, start + 8), longValue(row, start + 9), value(row, start + 10),
                value(row, start + 11), nullableBoolean(value(row, start + 12)), value(row, start + 13),
                value(row, start + 14), value(row, start + 15), value(row, start + 16),
                integer(row, start + 17), value(row, start + 18), Boolean.parseBoolean(value(row, start + 19)));
    }

    private static List<StrategyType> parseStrategies(String value) {
        List<StrategyType> result = new ArrayList<>();
        for (String item : value.split(";")) result.add(StrategyType.valueOf(item));
        if (result.isEmpty()) throw new IllegalArgumentException("Empty strategy list");
        return List.copyOf(result);
    }

    private static void validateUniqueEntries(List<PilotExperimentPlan> plans) {
        Set<String> experimentIds = new HashSet<>();
        java.util.Map<String, List<PilotExperimentPlan>> byWorkload = new java.util.HashMap<>();
        for (PilotExperimentPlan plan : plans) {
            if (!experimentIds.add(plan.experimentId())) {
                throw new IllegalArgumentException("Duplicate scheduled experiment ID: " + plan.experimentId());
            }
            if (plan.config().seed() != plan.snapshotMetadata().seed()
                    || plan.config().gridWidth() != plan.snapshotMetadata().gridWidth()
                    || plan.config().gridHeight() != plan.snapshotMetadata().gridHeight()) {
                throw new IllegalArgumentException("Experiment configuration does not match its Snapshot");
            }
            byWorkload.computeIfAbsent(plan.workloadBlockId(), ignored -> new ArrayList<>()).add(plan);
        }
        Set<StrategyType> allStrategies = Set.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL,
                StrategyType.CHUNK_DIRTY);
        Set<Integer> expectedPartBChunkSizes = null;
        Boolean allStrategyMode = null;
        for (List<PilotExperimentPlan> workloadPlans : byWorkload.values()) {
            List<PilotExperimentPlan> partA = workloadPlans.stream().filter(plan -> plan.part().equals("A")).toList();
            if (partA.size() != 1 || partA.getFirst().config().chunkSize() != 32
                    || !Set.copyOf(partA.getFirst().config().strategies()).equals(allStrategies)) {
                throw new IllegalArgumentException("Each workload block must have one Part A, all-Strategy, size-32 reference");
            }
            Set<Integer> chunkSizes = new HashSet<>();
            for (PilotExperimentPlan plan : workloadPlans) {
                PilotExperimentPlan reference = partA.getFirst();
                BenchmarkConfig config = plan.config();
                if (config.seed() != reference.config().seed()
                        || config.gridWidth() != reference.config().gridWidth()
                        || config.gridHeight() != reference.config().gridHeight()
                        || Double.compare(config.materialOccupancyRatio(),
                                reference.config().materialOccupancyRatio()) != 0
                        || config.scenario() != reference.config().scenario()
                        || config.spatialDistribution() != reference.config().spatialDistribution()
                        || plan.snapshotMetadata().stateHash64() != reference.snapshotMetadata().stateHash64()
                        || !plan.snapshotMetadata().stateHashSha256().equals(reference.snapshotMetadata().stateHashSha256())
                        || !plan.snapshotRelativePath().equals(reference.snapshotRelativePath())) {
                    throw new IllegalArgumentException("Part A/B workload or Snapshot mismatch");
                }
                if (plan.part().equals("B")) {
                    if (config.chunkSize() == 32 || !chunkSizes.add(config.chunkSize())) {
                        throw new IllegalArgumentException("Part B Chunk Sizes must be unique and exclude shared size 32");
                    }
                    boolean includesAll = Set.copyOf(config.strategies()).equals(allStrategies);
                    boolean chunkOnly = config.strategies().equals(List.of(StrategyType.CHUNK_DIRTY));
                    if (!includesAll && !chunkOnly) throw new IllegalArgumentException("Invalid Part B Strategy set");
                    if (allStrategyMode == null) allStrategyMode = includesAll;
                    else if (allStrategyMode != includesAll) {
                        throw new IllegalArgumentException("Part B comparison mode changes within the Schedule");
                    }
                } else if (!plan.part().equals("A")) {
                    throw new IllegalArgumentException("Unknown Pilot Part: " + plan.part());
                }
            }
            if (expectedPartBChunkSizes == null) expectedPartBChunkSizes = chunkSizes;
            else if (!expectedPartBChunkSizes.equals(chunkSizes)) {
                throw new IllegalArgumentException("Workload blocks have missing or extra Part B Chunk Sizes");
            }
            if (chunkSizes.isEmpty()) throw new IllegalArgumentException("Each workload block needs Part B Chunk Sizes");
        }
    }

    static List<List<String>> parseCsv(String text) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted && ch == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                field.append('"'); i++;
            } else if (ch == '"') {
                quoted = !quoted;
            } else if (!quoted && ch == ',') {
                row.add(field.toString()); field.setLength(0);
            } else if (!quoted && (ch == '\n' || ch == '\r')) {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(field.toString()); field.setLength(0);
                if (!(row.size() == 1 && row.getFirst().isEmpty())) rows.add(List.copyOf(row));
                row.clear();
            } else {
                field.append(ch);
            }
        }
        if (quoted) throw new IOException("Unclosed quoted CSV field");
        if (!row.isEmpty() || !field.isEmpty()) { row.add(field.toString()); rows.add(List.copyOf(row)); }
        return rows;
    }

    private static String encodeRow(List<String> fields) {
        return String.join(",", fields.stream().map(BenchmarkResultWriter::escape).toList());
    }

    private static String value(List<String> row, int index) throws IOException {
        if (index >= row.size()) throw new IOException("Missing schedule column " + index);
        return row.get(index);
    }

    private static int integer(List<String> row, int index) throws IOException {
        try { return Integer.parseInt(value(row, index)); }
        catch (NumberFormatException exception) { throw new IOException("Invalid integer in column " + index, exception); }
    }

    private static long longValue(List<String> row, int index) throws IOException {
        try { return Long.parseLong(value(row, index)); }
        catch (NumberFormatException exception) { throw new IOException("Invalid long in column " + index, exception); }
    }

    private static double decimal(List<String> row, int index) throws IOException {
        try { return Double.parseDouble(value(row, index)); }
        catch (NumberFormatException exception) { throw new IOException("Invalid decimal in column " + index, exception); }
    }

    private static Boolean nullableBoolean(String value) {
        return value.isEmpty() ? null : Boolean.valueOf(value);
    }

    private record PilotScheduleEnvironment(
            String javaVersion, String jvmVendor, String jvmName, String jvmArguments,
            String operatingSystem, String operatingSystemVersion, String osArchitecture, String cpuModel,
            int availableProcessors, long maxHeapBytes, String garbageCollectors, String gitCommitHash,
            Boolean gitWorkingTreeClean, String sourceRevisionStatus, String gitDiffHash,
            String simulationSemanticsVersion, String generatorVersion, int schemaVersion,
            String experimentTimestamp, boolean unversionedRun
    ) {
        private boolean matches(BenchmarkEnvironment other) {
                return javaVersion.equals(other.javaVersion()) && jvmVendor.equals(other.jvmVendor())
                    && jvmName.equals(other.jvmName())
                    && jvmArguments.equals(other.jvmArguments()) && operatingSystem.equals(other.operatingSystem())
                    && operatingSystemVersion.equals(other.operatingSystemVersion())
                    && osArchitecture.equals(other.osArchitecture()) && cpuModel.equals(other.cpuModel())
                    && availableProcessors == other.availableProcessors() && maxHeapBytes == other.maxHeapBytes()
                    && garbageCollectors.equals(other.garbageCollectors()) && gitCommitHash.equals(other.gitCommitHash())
                    && java.util.Objects.equals(gitWorkingTreeClean, other.gitWorkingTreeClean())
                    && sourceRevisionStatus.equals(other.sourceRevisionStatus()) && gitDiffHash.equals(other.gitDiffHash())
                    && simulationSemanticsVersion.equals(other.simulationSemanticsVersion())
                    && generatorVersion.equals(other.generatorVersion()) && schemaVersion == other.schemaVersion()
                    && unversionedRun == other.unversionedRun();
        }

        private BenchmarkEnvironment toBenchmarkEnvironment() {
            return new BenchmarkEnvironment(javaVersion, jvmVendor, jvmName, jvmArguments, operatingSystem,
                    operatingSystemVersion, osArchitecture, cpuModel, availableProcessors, maxHeapBytes,
                    garbageCollectors, gitCommitHash, gitWorkingTreeClean, sourceRevisionStatus, gitDiffHash,
                    simulationSemanticsVersion, generatorVersion, schemaVersion, unversionedRun, experimentTimestamp);
        }
    }
}
