package com.fallingsand.tests;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkScenario;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.benchmark.config.StrategyOrder;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.export.BenchmarkResultWriter;
import com.fallingsand.benchmark.runner.BenchmarkRunner;
import com.fallingsand.benchmark.runner.BenchmarkRunListener;
import com.fallingsand.core.strategy.StrategyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchmarkExperimentSessionTest {
    @TempDir
    Path tempDirectory;

    @Test
    void completedRunsAreFlushedImmediatelyAndExperimentCannotBeOverwritten() throws Exception {
        String experimentId = "experiment-" + UUID.randomUUID();
        BenchmarkConfig config = config();
        BenchmarkResultWriter writer = new BenchmarkResultWriter();
        BenchmarkEnvironment environment = BenchmarkEnvironment.capture(
            Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize());

        try (BenchmarkResultWriter.ExperimentSession session = writer.begin(
                tempDirectory, experimentId, config, environment)) {
            int[] completed = {0};
                new BenchmarkRunner().run(config, experimentId, true, environment, new BenchmarkRunListener() {
                @Override
                public void onRunStarted(String runId, int repetition, int executionOrderIndex,
                                         StrategyType strategy) throws java.io.IOException {
                    session.onRunStarted(runId, repetition, executionOrderIndex, strategy);
                }

                @Override
                public void onRunCompleted(com.fallingsand.benchmark.result.BenchmarkRunResult result)
                        throws java.io.IOException {
                    session.onRunCompleted(result);
                    completed[0]++;
                    assertEquals(1 + completed[0] * config.measuredTicks(),
                            Files.readAllLines(session.experimentDirectory().resolve("tick-level.csv.partial")).size());
                    assertEquals(1 + completed[0],
                            Files.readAllLines(session.experimentDirectory().resolve("run-level.csv.partial")).size());
                }
            });
            List<String> tickLines = Files.readAllLines(session.experimentDirectory().resolve("tick-level.csv.partial"));
            List<String> runLines = Files.readAllLines(session.experimentDirectory().resolve("run-level.csv.partial"));
            assertEquals(1 + config.strategies().size() * config.measuredTicks(), tickLines.size());
            assertEquals(1 + config.strategies().size(), runLines.size());
            assertTrue(Files.readString(session.experimentDirectory().resolve("experiment-status.properties"))
                    .contains("completed_runs=3"));
            session.complete();
            assertTrue(Files.exists(session.experimentDirectory().resolve("tick-level.csv")));
            assertTrue(Files.exists(session.experimentDirectory().resolve("run-level.csv")));
            assertTrue(Files.readString(session.experimentDirectory().resolve("experiment-status.properties"))
                    .contains("experiment_status=COMPLETED"));
        }
        assertThrows(java.nio.file.FileAlreadyExistsException.class,
                () -> writer.begin(tempDirectory, experimentId, config, environment));
    }

    @Test
    void interruptionLeavesIncompleteManifestAndOnlyPartialCsvFiles() throws Exception {
        String experimentId = "interrupted-" + UUID.randomUUID();
        BenchmarkConfig config = config();
        BenchmarkResultWriter writer = new BenchmarkResultWriter();
        BenchmarkEnvironment environment = BenchmarkEnvironment.capture(
            Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize());
        Path experimentDirectory;
        try (BenchmarkResultWriter.ExperimentSession session = writer.begin(
                tempDirectory, experimentId, config, environment)) {
            experimentDirectory = session.experimentDirectory();
            session.onRunStarted(experimentId + "-r0-full_grid", 0, 0, StrategyType.FULL_GRID);
        }

        String status = Files.readString(experimentDirectory.resolve("experiment-status.properties"));
        assertTrue(status.contains("experiment_status=INCOMPLETE"));
        assertTrue(status.contains("current_run_status=INCOMPLETE"));
        assertTrue(Files.exists(experimentDirectory.resolve("tick-level.csv.partial")));
        assertTrue(Files.exists(experimentDirectory.resolve("run-level.csv.partial")));
        assertFalse(Files.exists(experimentDirectory.resolve("tick-level.csv")));
        assertFalse(Files.exists(experimentDirectory.resolve("run-level.csv")));
    }

    private static BenchmarkConfig config() {
        return new BenchmarkConfig(18, 14, BenchmarkScenario.DISTRIBUTED_ACTIVITY, 0.2,
                SpatialDistribution.UNIFORM, 8, 77L, 2, 4, 1,
                List.of(StrategyType.FULL_GRID, StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY),
                StrategyOrder.FIXED);
    }
}
