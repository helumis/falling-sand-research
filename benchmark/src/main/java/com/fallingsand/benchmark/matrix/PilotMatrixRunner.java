package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkVersions;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.environment.GitSourceInfo;
import com.fallingsand.benchmark.export.BenchmarkResultWriter;
import com.fallingsand.benchmark.runner.BenchmarkRunner;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Replays an explicit Pilot Schedule one Experiment at a time with validation and durable progress status. */
public final class PilotMatrixRunner {
    private final BenchmarkRunner benchmarkRunner;
    private final BenchmarkResultWriter resultWriter;

    public PilotMatrixRunner() {
        this(new BenchmarkRunner(), new BenchmarkResultWriter());
    }

    public PilotMatrixRunner(BenchmarkRunner benchmarkRunner, BenchmarkResultWriter resultWriter) {
        this.benchmarkRunner = benchmarkRunner;
        this.resultWriter = resultWriter;
    }

    public Path replay(Path scheduleFile, Path outputParent, boolean allowUnversioned) throws IOException {
        PilotSchedule schedule = PilotSchedule.read(scheduleFile);
        Path repositoryRoot = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        GitSourceInfo git = GitSourceInfo.capture(repositoryRoot);
        git.requireFormalRun(allowUnversioned);
        BenchmarkEnvironment currentEnvironment = BenchmarkEnvironment.capture(repositoryRoot, git);
        validateEnvironmentFingerprint(schedule.environment(), currentEnvironment);

        Files.createDirectories(outputParent);
        Path pilotDirectory = outputParent.resolve(schedule.pilotId());
        Files.createDirectory(pilotDirectory);
        Path experimentsDirectory = pilotDirectory.resolve("experiments");
        Files.createDirectory(experimentsDirectory);
        String scheduleHash = sha256(scheduleFile);
        int completedExperiments = 0;
        String pilotStatus = "RUNNING";
        writeStatus(pilotDirectory, schedule, currentEnvironment, scheduleHash, pilotStatus,
                completedExperiments, "");
        try {
            for (PilotExperimentPlan plan : schedule.experiments()) {
                Path snapshotPath = scheduleFile.toAbsolutePath().normalize().getParent()
                        .resolve(plan.snapshotRelativePath()).normalize();
                long loadStart = System.nanoTime();
                SnapshotArchive.ArchivedSnapshot archived = SnapshotArchive.read(snapshotPath);
                long snapshotLoadTimeNs = System.nanoTime() - loadStart;
                require(archived.seed() == plan.config().seed(), "Snapshot Seed does not match scheduled workload");
                require(archived.metadata().stateHash64() == plan.snapshotMetadata().stateHash64(),
                        "Loaded Snapshot Hash does not match Schedule");
                InitialStateFactory.InitialState initialState = InitialStateFactory.inspect(archived.snapshot());
                require(initialState.materialCells() == plan.initialState().materialCells()
                                && initialState.sandCells() == plan.initialState().sandCells()
                                && initialState.waterCells() == plan.initialState().waterCells()
                                && initialState.potentiallyMovableCells() == plan.initialState().potentiallyMovableCells(),
                        "Loaded Snapshot material/activity counts do not match Schedule");

                BenchmarkResultWriter.ExperimentSession session = resultWriter.begin(
                        experimentsDirectory, plan.experimentId(), plan.config(), currentEnvironment);
                try (session) {
                    session.recordSnapshotArchive(plan.snapshotRelativePath(), plan.snapshotMetadata(), snapshotLoadTimeNs);
                    benchmarkRunner.runFromInitialState(plan.config(), plan.experimentId(), allowUnversioned,
                            currentEnvironment, session, initialState);
                    session.complete();
                } catch (Exception exception) {
                    session.fail(exception);
                    throw exception;
                }
                PilotScheduleValidator.validateExperiment(plan,
                        experimentsDirectory.resolve(plan.experimentId()));
                completedExperiments++;
                writeStatus(pilotDirectory, schedule, currentEnvironment, scheduleHash, "RUNNING",
                        completedExperiments, "");
            }
            writeStatus(pilotDirectory, schedule, currentEnvironment, scheduleHash, "VALIDATING",
                    completedExperiments, "");
            PilotScheduleValidator.validateAllExperiments(schedule, pilotDirectory);
            pilotStatus = "COMPLETED";
            writeStatus(pilotDirectory, schedule, currentEnvironment, scheduleHash, pilotStatus,
                    completedExperiments, "");
            PilotScheduleValidator.validatePilot(schedule, pilotDirectory);
            return pilotDirectory;
        } catch (Exception exception) {
            pilotStatus = "FAILED";
            writeStatus(pilotDirectory, schedule, currentEnvironment, scheduleHash, pilotStatus,
                    completedExperiments, exception.getClass().getName() + ": " + exception.getMessage());
            if (exception instanceof IOException ioException) throw ioException;
            throw new IOException("Pilot replay failed", exception);
        }
    }

    private static void validateEnvironmentFingerprint(BenchmarkEnvironment expected,
                                                       BenchmarkEnvironment actual) throws IOException {
        boolean matches = expected.javaVersion().equals(actual.javaVersion())
                && expected.jvmVendor().equals(actual.jvmVendor())
                && expected.jvmName().equals(actual.jvmName())
                && expected.jvmArguments().equals(actual.jvmArguments())
                && expected.operatingSystem().equals(actual.operatingSystem())
                && expected.operatingSystemVersion().equals(actual.operatingSystemVersion())
                && expected.osArchitecture().equals(actual.osArchitecture())
                && expected.cpuModel().equals(actual.cpuModel())
                && expected.availableProcessors() == actual.availableProcessors()
                && expected.maxHeapBytes() == actual.maxHeapBytes()
                && expected.garbageCollectors().equals(actual.garbageCollectors())
                && expected.gitCommitHash().equals(actual.gitCommitHash())
                && java.util.Objects.equals(expected.gitWorkingTreeClean(), actual.gitWorkingTreeClean())
                && expected.sourceRevisionStatus().equals(actual.sourceRevisionStatus())
                && expected.gitDiffHash().equals(actual.gitDiffHash())
                && expected.simulationSemanticsVersion().equals(actual.simulationSemanticsVersion())
                && expected.generatorVersion().equals(actual.generatorVersion())
                && expected.schemaVersion() == BenchmarkVersions.CSV_SCHEMA_VERSION;
        require(matches, "Replay environment differs from the saved Pilot Schedule fingerprint");
    }

    private static String sha256(Path path) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable", exception);
        }
    }

    private static void writeStatus(Path directory, PilotSchedule schedule, BenchmarkEnvironment environment,
                                    String scheduleHash, String status, int completed, String error) throws IOException {
        Path temporary = directory.resolve("pilot-status.properties.tmp");
        Path statusFile = directory.resolve("pilot-status.properties");
        List<String> lines = List.of(
                "manifest_version=" + PilotSchedule.MANIFEST_VERSION,
                "pilot_id=" + schedule.pilotId(),
                "pilot_status=" + status,
                "schedule_sha256=" + scheduleHash,
                "expected_experiments=" + schedule.experiments().size(),
                "completed_experiments=" + completed,
                "jdk_version=" + environment.javaVersion(),
                "jvm_vendor=" + environment.jvmVendor(),
                "jvm_name=" + environment.jvmName(),
                "jvm_arguments=" + safe(environment.jvmArguments()),
                "operating_system=" + environment.operatingSystem(),
                "operating_system_version=" + environment.operatingSystemVersion(),
                "os_architecture=" + environment.osArchitecture(),
                "cpu_model=" + safe(environment.cpuModel()),
                "available_processors=" + environment.availableProcessors(),
                "maximum_heap_bytes=" + environment.maxHeapBytes(),
                "git_commit_hash=" + environment.gitCommitHash(),
                "git_working_tree_clean=" + environment.gitWorkingTreeClean(),
                "source_revision_status=" + environment.sourceRevisionStatus(),
                "simulation_semantics_version=" + environment.simulationSemanticsVersion(),
                "generator_version=" + environment.generatorVersion(),
                "schema_version=" + environment.schemaVersion(),
                "experiment_timestamp=" + environment.experimentTimestamp(),
                "error=" + safe(error)
        );
        Files.write(temporary, lines, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        try {
            Files.move(temporary, statusFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
            Files.move(temporary, statusFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ');
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }
}
