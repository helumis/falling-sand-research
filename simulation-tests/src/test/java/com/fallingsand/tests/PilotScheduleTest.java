package com.fallingsand.tests;

import com.fallingsand.benchmark.matrix.PartBComparisonMode;
import com.fallingsand.benchmark.matrix.PilotMatrixRunner;
import com.fallingsand.benchmark.matrix.PilotSchedulePlanner;
import com.fallingsand.benchmark.matrix.PilotMatrixSpec;
import com.fallingsand.benchmark.matrix.PilotSchedule;
import com.fallingsand.benchmark.matrix.PilotSchedulePlanner;
import com.fallingsand.benchmark.matrix.PilotScheduleValidator;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.core.strategy.StrategyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PilotScheduleTest {
    @TempDir
    Path tempDirectory;

    @Test
    void plannerCreatesPartASharedReferenceAndBothPartBComparisonModes() throws Exception {
        PilotMatrixSpec chunkOnly = smallSpec("pilot-chunk-only", PartBComparisonMode.CHUNK_DIRTY_ONLY);
        Path chunkOnlyPath = tempDirectory.resolve("pilot-chunk-only.csv");
        PilotSchedule chunkOnlySchedule = PilotSchedulePlanner.createAndWrite(chunkOnlyPath, chunkOnly, true);
        assertEquals(5, chunkOnlySchedule.experiments().size());
        assertEquals(7, chunkOnlySchedule.expectedRunCount());
        assertEquals(List.of(32), chunkOnlySchedule.experiments().stream().filter(p -> p.part().equals("A"))
                .map(p -> p.config().chunkSize()).toList());
        assertEquals(4, chunkOnlySchedule.experiments().stream().filter(p -> p.part().equals("B"))
                .filter(p -> p.config().strategies().equals(List.of(StrategyType.CHUNK_DIRTY))).count());
        assertSharedSnapshotAcrossParts(chunkOnlySchedule);

        PilotMatrixSpec allStrategies = smallSpec("pilot-all", PartBComparisonMode.ALL_STRATEGIES_PER_CHUNK_SIZE);
        PilotSchedule allSchedule = PilotSchedulePlanner.createAndWrite(
                tempDirectory.resolve("pilot-all.csv"), allStrategies, true);
        assertEquals(5, allSchedule.experiments().size());
        assertEquals(15, allSchedule.expectedRunCount());
        assertTrue(allSchedule.experiments().stream().filter(p -> p.part().equals("B"))
                .allMatch(p -> p.config().strategies().size() == 3));
    }

    @Test
    void scheduleRoundTripRechecksArchiveAndDetectsMissingManifestEntries() throws Exception {
        PilotSchedule generated = PilotSchedulePlanner.createAndWrite(
                tempDirectory.resolve("pilot.csv"), smallSpec("pilot", PartBComparisonMode.CHUNK_DIRTY_ONLY), true);
        PilotSchedule loaded = PilotSchedule.read(tempDirectory.resolve("pilot.csv"));
        assertEquals(generated.pilotId(), loaded.pilotId());
        assertEquals(generated.experiments().size(), loaded.experiments().size());
        assertEquals(generated.expectedRunCount(), loaded.expectedRunCount());
        for (int i = 0; i < generated.experiments().size(); i++) {
            assertEquals(generated.experiments().get(i).config().strategies(),
                    loaded.experiments().get(i).config().strategies());
            assertEquals(generated.experiments().get(i).snapshotMetadata().stateHashSha256(),
                    loaded.experiments().get(i).snapshotMetadata().stateHashSha256());
        }

        List<String> lines = Files.readAllLines(tempDirectory.resolve("pilot.csv"));
        Files.write(tempDirectory.resolve("missing-row.csv"), lines.subList(0, lines.size() - 1));
        assertThrows(java.io.IOException.class, () -> PilotSchedule.read(tempDirectory.resolve("missing-row.csv")));

        String currentJdk = System.getProperty("java.version");
        Files.writeString(tempDirectory.resolve("wrong-jdk.csv"),
                Files.readString(tempDirectory.resolve("pilot.csv")).replace(currentJdk, currentJdk + "-changed"));
        assertThrows(java.io.IOException.class, () -> new PilotMatrixRunner().replay(
                tempDirectory.resolve("wrong-jdk.csv"), tempDirectory.resolve("wrong-jdk-output"), true));
        assertFalse(Files.exists(tempDirectory.resolve("wrong-jdk-output/pilot")));
    }

    @Test
    void tinyScheduleReplaysAndValidatesHashesCsvLifecycleAndSnapshotProvenance() throws Exception {
        PilotSchedule schedule = PilotSchedulePlanner.createAndWrite(
                tempDirectory.resolve("replay.csv"), smallSpec("replay", PartBComparisonMode.CHUNK_DIRTY_ONLY), true);
        Path outputParent = tempDirectory.resolve("results");
        Path pilotDirectory = new PilotMatrixRunner().replay(tempDirectory.resolve("replay.csv"), outputParent, true);
        PilotScheduleValidator.ValidationSummary summary = PilotScheduleValidator.validatePilot(schedule, pilotDirectory);
        assertEquals(7, summary.runCount());
        assertEquals(14, summary.tickCount());
        assertEquals(5, summary.experimentCount());
        String status = Files.readString(pilotDirectory.resolve("pilot-status.properties"));
        assertTrue(status.contains("pilot_status=COMPLETED"));
        assertTrue(status.contains("cpu_model="));
        for (var plan : schedule.experiments()) {
            Path experiment = pilotDirectory.resolve("experiments").resolve(plan.experimentId());
            String experimentStatus = Files.readString(experiment.resolve("experiment-status.properties"));
            assertTrue(experimentStatus.contains("snapshot_grid_sha256="));
            assertTrue(experimentStatus.contains("snapshot_load_time_ns="));
            assertFalse(Files.exists(experiment.resolve("run-level.csv.partial")));
        }
        assertThrows(java.nio.file.FileAlreadyExistsException.class,
                () -> new PilotMatrixRunner().replay(tempDirectory.resolve("replay.csv"), outputParent, true));

        Path chunkExperiment = pilotDirectory.resolve("experiments")
                .resolve(schedule.experiments().stream().filter(p -> p.part().equals("B"))
                        .findFirst().orElseThrow().experimentId());
        Path tickCsv = chunkExperiment.resolve("tick-level.csv");
        List<String> tickLines = Files.readAllLines(tickCsv);
        Files.writeString(tickCsv, String.join("\n", tickLines) + "\n" + tickLines.get(1) + "\n");
        assertThrows(java.io.IOException.class, () -> PilotScheduleValidator.validatePilot(schedule, pilotDirectory));
    }

    private static PilotMatrixSpec smallSpec(String pilotId, PartBComparisonMode mode) {
        return new PilotMatrixSpec(pilotId, new int[]{8}, new double[]{0.25},
                List.of(SpatialDistribution.UNIFORM), List.of(42L),
                com.fallingsand.benchmark.config.BenchmarkScenario.DISTRIBUTED_ACTIVITY,
                new int[]{8, 16, 32, 64, 128}, 1, 2, 1, mode, 111L);
    }

    private static void assertSharedSnapshotAcrossParts(PilotSchedule schedule) {
        Map<String, List<com.fallingsand.benchmark.matrix.PilotExperimentPlan>> byWorkload =
                schedule.experiments().stream().collect(Collectors.groupingBy(
                        com.fallingsand.benchmark.matrix.PilotExperimentPlan::workloadBlockId));
        for (List<com.fallingsand.benchmark.matrix.PilotExperimentPlan> plans : byWorkload.values()) {
            assertEquals(1, plans.stream().map(p -> p.snapshotMetadata().stateHash64()).distinct().count());
            assertEquals(1, plans.stream().map(com.fallingsand.benchmark.matrix.PilotExperimentPlan::snapshotRelativePath)
                    .distinct().count());
        }
    }
}
