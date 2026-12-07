package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkVersions;
import com.fallingsand.benchmark.export.BenchmarkResultWriter;
import com.fallingsand.benchmark.result.BenchmarkSummary;
import com.fallingsand.core.strategy.StrategyType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Fail-closed validation of schedule, lifecycle manifests, and V2 Run/Tick CSV completeness. */
public final class PilotScheduleValidator {
    private PilotScheduleValidator() {
    }

    public static ValidationSummary validateExperiment(PilotExperimentPlan plan, Path experimentDirectory)
            throws IOException {
        Properties status = readProperties(experimentDirectory.resolve("experiment-status.properties"));
        require("COMPLETED".equals(status.getProperty("experiment_status")), "Experiment not completed");
        require(plan.experimentId().equals(status.getProperty("experiment_id")), "Experiment manifest ID mismatch");
        require(Integer.parseInt(status.getProperty("completed_runs", "-1"))
                == plan.config().repetitions() * plan.config().strategies().size(), "Manifest completed run count mismatch");
        require(Integer.parseInt(status.getProperty("grid_width", "-1")) == plan.config().gridWidth()
                && Integer.parseInt(status.getProperty("grid_height", "-1")) == plan.config().gridHeight(),
                "Experiment manifest Grid dimensions mismatch");
        require(Long.parseLong(status.getProperty("seed", Long.toString(Long.MIN_VALUE))) == plan.config().seed(),
                "Experiment manifest Seed mismatch");
        require(!Files.exists(experimentDirectory.resolve("tick-level.csv.partial")), "Tick CSV is still partial");
        require(!Files.exists(experimentDirectory.resolve("run-level.csv.partial")), "Run CSV is still partial");

        List<List<String>> runRows = readCsv(experimentDirectory.resolve("run-level.csv"), BenchmarkResultWriter.RUN_HEADER);
        List<List<String>> tickRows = readCsv(experimentDirectory.resolve("tick-level.csv"), BenchmarkResultWriter.TICK_HEADER);
        Map<String, Integer> runColumns = columns(BenchmarkResultWriter.RUN_HEADER);
        Map<String, Integer> tickColumns = columns(BenchmarkResultWriter.TICK_HEADER);
        int expectedRuns = plan.config().repetitions() * plan.config().strategies().size();
        require(runRows.size() == expectedRuns + 1, "Run CSV has missing or extra rows");
        require(tickRows.size() == expectedRuns * plan.config().measuredTicks() + 1,
                "Tick CSV has missing or extra rows");

                Set<String> expectedRunIds = new HashSet<>();
                Map<String, List<String>> runRowById = new HashMap<>();
                for (int repetition = 0; repetition < plan.config().repetitions(); repetition++) {
                        for (StrategyType strategy : plan.config().strategies()) {
                                expectedRunIds.add(plan.experimentId() + "-r" + repetition + "-"
                                                + strategy.name().toLowerCase(java.util.Locale.ROOT));
                        }
                }
        Map<String, Integer> strategyOrder = new HashMap<>();
        for (int i = 0; i < plan.config().strategies().size(); i++) {
            strategyOrder.put(plan.config().strategies().get(i).name(), i);
        }
        Map<Integer, Long> finalHashByRepetition = new HashMap<>();
        Set<String> actualRunIds = new HashSet<>();
        for (int rowIndex = 1; rowIndex < runRows.size(); rowIndex++) {
            List<String> row = runRows.get(rowIndex);
            String runId = field(row, runColumns, "run_id");
            String strategyName = field(row, runColumns, "strategy");
            int repetition = integer(row, runColumns, "repetition");
            require(actualRunIds.add(runId), "Duplicate Run ID in Run CSV: " + runId);
            runRowById.put(runId, row);
            require(strategyOrder.containsKey(strategyName), "Unexpected Strategy in Run CSV: " + strategyName);
            String expectedRunId = plan.experimentId() + "-r" + repetition + "-"
                    + strategyName.toLowerCase(java.util.Locale.ROOT);
            require(runId.equals(expectedRunId), "Run ID/config mismatch: " + runId);
            require(expectedRunIds.contains(expectedRunId), "Run ID is absent from the Schedule: " + runId);
            require(integer(row, runColumns, "schema_version") == BenchmarkVersions.CSV_SCHEMA_VERSION,
                    "Run CSV schema mismatch");
            require("COMPLETED".equals(field(row, runColumns, "run_status")), "Run row is not completed");
            require(plan.experimentId().equals(field(row, runColumns, "experiment_id")), "Experiment ID mismatch");
            require(plan.config().seed() == longValue(row, runColumns, "seed"), "Seed mismatch");
            require(plan.config().gridWidth() == integer(row, runColumns, "grid_width")
                    && plan.config().gridHeight() == integer(row, runColumns, "grid_height"), "Grid dimension mismatch");
            require(plan.config().scenario().name().equals(field(row, runColumns, "scenario")), "Scenario mismatch");
            require(plan.config().spatialDistribution().name().equals(field(row, runColumns, "spatial_distribution")),
                    "Spatial Distribution mismatch");
            require(plan.config().scenario().name().equals(field(row, runColumns, "scenario")), "Scenario mismatch");
            require(Double.compare(plan.config().materialOccupancyRatio(),
                    decimal(row, runColumns, "material_occupancy_ratio")) == 0, "Occupancy ratio mismatch");
            String expectedChunk = strategyName.equals(StrategyType.CHUNK_DIRTY.name())
                    ? Integer.toString(plan.config().chunkSize()) : "";
            require(expectedChunk.equals(field(row, runColumns, "chunk_size")), "Chunk Size mismatch");
            require(plan.config().measuredTicks() == integer(row, runColumns, "measured_ticks"), "Measured Tick count mismatch");
            require(plan.config().warmupTicks() == integer(row, runColumns, "warmup_ticks"), "Warm-up Tick count mismatch");
            require(strategyOrder.get(strategyName) == integer(row, runColumns, "execution_order_index"),
                    "Execution order does not match Schedule");
            require(longValue(row, runColumns, "initial_state_hash") == plan.snapshotMetadata().stateHash64(),
                    "Initial Snapshot Hash mismatch");
            require(integer(row, runColumns, "initial_grid_cells") == plan.initialState().gridCells(),
                    "Initial Grid Cell count mismatch");
            require(integer(row, runColumns, "initial_material_cells") == plan.initialState().materialCells()
                    && integer(row, runColumns, "initial_sand_cells") == plan.initialState().sandCells()
                    && integer(row, runColumns, "initial_water_cells") == plan.initialState().waterCells()
                    && integer(row, runColumns, "initial_potentially_movable_cells")
                    == plan.initialState().potentiallyMovableCells(), "Initial material/activity counts mismatch");
            require(Double.compare(decimal(row, runColumns, "initial_potential_active_ratio"),
                    plan.initialState().potentialActiveRatio()) == 0, "Initial Potential Activity Ratio mismatch");
            long finalHash = longValue(row, runColumns, "final_state_hash");
            Long previous = finalHashByRepetition.putIfAbsent(repetition, finalHash);
            require(previous == null || previous == finalHash, "Final Strategy Hash mismatch within repetition");
        }
        require(actualRunIds.equals(expectedRunIds) && expectedRunIds.size() == expectedRuns,
                "Run CSV contains missing/duplicate scheduled Run IDs");

        Map<String, List<Integer>> ticksByRun = new HashMap<>();
        for (int rowIndex = 1; rowIndex < tickRows.size(); rowIndex++) {
            List<String> row = tickRows.get(rowIndex);
            String runId = field(row, tickColumns, "run_id");
            require(actualRunIds.contains(runId), "Tick CSV refers to an unknown Run: " + runId);
            List<String> runRow = runRowById.get(runId);
            require(integer(row, tickColumns, "schema_version") == BenchmarkVersions.CSV_SCHEMA_VERSION,
                    "Tick CSV schema mismatch");
            require("COMPLETED".equals(field(row, tickColumns, "run_status")), "Tick row is not completed");
            require(field(row, tickColumns, "experiment_id").equals(plan.experimentId())
                            && field(row, tickColumns, "strategy").equals(field(runRow, runColumns, "strategy"))
                            && longValue(row, tickColumns, "seed") == plan.config().seed()
                            && integer(row, tickColumns, "repetition") == integer(runRow, runColumns, "repetition")
                            && integer(row, tickColumns, "execution_order_index")
                                    == integer(runRow, runColumns, "execution_order_index"),
                    "Tick row identity does not match its Run summary");
            int successfulMoves = integer(row, tickColumns, "successful_moves");
            require(integer(row, tickColumns, "changed_grid_cells") == Math.multiplyExact(successfulMoves, 2),
                    "Changed Grid Cell count does not equal the verified Apply mutation count");
            double candidateRatio = decimal(row, tickColumns, "per_tick_candidate_cell_ratio");
            double expectedCandidateRatio = (double) integer(row, tickColumns, "candidate_cells")
                    / plan.initialState().gridCells();
            require(Math.abs(candidateRatio - expectedCandidateRatio) <= 1e-12,
                    "Per-Tick Candidate Cell Ratio mismatch");
            boolean chunkStrategy = field(runRow, runColumns, "strategy").equals(StrategyType.CHUNK_DIRTY.name());
            require(chunkStrategy == !field(row, tickColumns, "active_chunks").isEmpty()
                            && chunkStrategy == !field(row, tickColumns, "processed_chunks").isEmpty()
                            && chunkStrategy == !field(row, tickColumns, "deduplicated_chunk_additions").isEmpty(),
                    "Chunk-only metric applicability mismatch");
            ticksByRun.computeIfAbsent(runId, ignored -> new ArrayList<>())
                    .add(integer(row, tickColumns, "tick"));
        }
        require(ticksByRun.size() == expectedRuns, "Tick CSV is missing a Run group");
        for (Map.Entry<String, List<Integer>> entry : ticksByRun.entrySet()) {
            List<Integer> ticks = entry.getValue();
            require(ticks.size() == plan.config().measuredTicks(), "Run has missing/duplicate Tick rows: " + entry.getKey());
            ticks.sort(Integer::compareTo);
            for (int i = 0; i < ticks.size(); i++) require(ticks.get(i) == i, "Tick index gap/duplicate");
        }
        return new ValidationSummary(expectedRuns, tickRows.size() - 1,
                finalHashByRepetition.size(), true);
    }

    public static ValidationSummary validatePilot(PilotSchedule schedule, Path pilotOutputDirectory)
            throws IOException {
        Properties status = readProperties(pilotOutputDirectory.resolve("pilot-status.properties"));
        require("COMPLETED".equals(status.getProperty("pilot_status")), "Pilot Matrix is not completed");
        require(Integer.parseInt(status.getProperty("completed_experiments", "-1")) == schedule.experiments().size(),
                "Pilot Matrix has missing scheduled Experiments");
        return validateAllExperiments(schedule, pilotOutputDirectory);
    }

    public static ValidationSummary validateAllExperiments(PilotSchedule schedule, Path pilotOutputDirectory)
            throws IOException {
        Properties status = readProperties(pilotOutputDirectory.resolve("pilot-status.properties"));
        require(schedule.pilotId().equals(status.getProperty("pilot_id")), "Pilot ID does not match status manifest");
        require(Integer.parseInt(status.getProperty("expected_experiments", "-1")) == schedule.experiments().size(),
                "Pilot status expected Experiment count mismatch");
        Path experimentsDirectory = pilotOutputDirectory.resolve("experiments");
        require(Files.isDirectory(experimentsDirectory), "Missing Pilot experiments directory");
        Set<String> scheduledIds = new HashSet<>();
        for (PilotExperimentPlan plan : schedule.experiments()) scheduledIds.add(plan.experimentId());
        Set<String> actualIds = new HashSet<>();
        try (var directories = Files.list(experimentsDirectory)) {
            directories.filter(Files::isDirectory).forEach(path -> actualIds.add(path.getFileName().toString()));
        }
        require(actualIds.equals(scheduledIds), "Pilot output has missing or extra Experiment directories");
        int runCount = 0;
        int tickCount = 0;
        for (PilotExperimentPlan plan : schedule.experiments()) {
            ValidationSummary validation = validateExperiment(plan,
                    pilotOutputDirectory.resolve("experiments").resolve(plan.experimentId()));
            runCount += validation.runCount();
            tickCount += validation.tickCount();
        }
        return new ValidationSummary(runCount, tickCount, schedule.experiments().size(), true);
    }

    private static List<List<String>> readCsv(Path path, List<String> expectedHeader) throws IOException {
        require(Files.isRegularFile(path), "Missing CSV: " + path);
        List<List<String>> rows = PilotSchedule.parseCsv(Files.readString(path, StandardCharsets.UTF_8));
        require(!rows.isEmpty() && rows.getFirst().equals(expectedHeader), "CSV header/schema mismatch: " + path);
        return rows;
    }

    private static Properties readProperties(Path path) throws IOException {
        require(Files.isRegularFile(path), "Missing lifecycle manifest: " + path);
        Properties result = new Properties();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { result.load(reader); }
        return result;
    }

    private static Map<String, Integer> columns(List<String> header) {
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < header.size(); i++) columns.put(header.get(i), i);
        return columns;
    }

    private static String field(List<String> row, Map<String, Integer> columns, String name) throws IOException {
        Integer index = columns.get(name);
        if (index == null || index >= row.size()) throw new IOException("Missing field: " + name);
        return row.get(index);
    }

    private static int integer(List<String> row, Map<String, Integer> columns, String name) throws IOException {
        try { return Integer.parseInt(field(row, columns, name)); }
        catch (NumberFormatException exception) { throw new IOException("Invalid integer field: " + name, exception); }
    }

    private static long longValue(List<String> row, Map<String, Integer> columns, String name) throws IOException {
        try { return Long.parseLong(field(row, columns, name)); }
        catch (NumberFormatException exception) { throw new IOException("Invalid long field: " + name, exception); }
    }

    private static double decimal(List<String> row, Map<String, Integer> columns, String name) throws IOException {
        try { return Double.parseDouble(field(row, columns, name)); }
        catch (NumberFormatException exception) { throw new IOException("Invalid decimal field: " + name, exception); }
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    public record ValidationSummary(int runCount, int tickCount, int experimentCount, boolean valid) {
    }
}
