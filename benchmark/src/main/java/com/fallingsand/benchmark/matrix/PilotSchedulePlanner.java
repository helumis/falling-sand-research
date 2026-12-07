package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkVersions;
import com.fallingsand.benchmark.config.StrategyOrder;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.environment.GitSourceInfo;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.strategy.StrategyType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** Creates Part A and B schedules, writing one immutable initial archive per matched workload block. */
public final class PilotSchedulePlanner {

    private PilotSchedulePlanner() {
    }

    public static PilotSchedule createAndWrite(Path schedulePath, PilotMatrixSpec spec,
                                               boolean allowUnversioned) throws IOException {
        Path absoluteSchedule = schedulePath.toAbsolutePath().normalize();
        Path scheduleDirectory = absoluteSchedule.getParent();
        if (scheduleDirectory == null) throw new IllegalArgumentException("Schedule needs a parent directory");
        Files.createDirectories(scheduleDirectory);
        if (Files.exists(absoluteSchedule)) throw new java.nio.file.FileAlreadyExistsException(absoluteSchedule.toString());

        Path snapshotDirectory = scheduleDirectory.resolve(spec.pilotId() + "-snapshots");
        Files.createDirectory(snapshotDirectory);
        Path repositoryRoot = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        GitSourceInfo git = GitSourceInfo.capture(repositoryRoot);
        git.requireFormalRun(allowUnversioned);
        BenchmarkEnvironment environment = BenchmarkEnvironment.capture(repositoryRoot, git);

        Map<String, Workload> workloads = new HashMap<>();
        List<PilotExperimentPlan> plans = new ArrayList<>();
        for (int width : spec.gridSizes()) {
            for (double occupancy : spec.materialOccupancyRatios()) {
                for (var distribution : spec.distributions()) {
                    for (long seed : spec.seeds()) {
                        String workloadId = workloadBlockId(width, occupancy, distribution, seed);
                        Workload workload = workloads.get(workloadId);
                        if (workload == null) {
                            BenchmarkConfig generationConfig = new BenchmarkConfig(width, width, spec.scenario(),
                                    occupancy, distribution, 32, seed, spec.warmupTicks(), spec.measuredTicks(),
                                    spec.repetitions(), PilotMatrixSpec.allStrategies(), StrategyOrder.FIXED);
                            InitialStateFactory.InitialState initial = InitialStateFactory.create(generationConfig);
                            GridSnapshot snapshot = initial.snapshot();
                            String fileName = workloadId + ".fssnap";
                            Path archivePath = snapshotDirectory.resolve(fileName);
                            SnapshotArchive.ArchiveMetadata metadata = SnapshotArchive.writeNew(archivePath, snapshot, seed);
                            String relativePath = scheduleDirectory.relativize(archivePath.toAbsolutePath().normalize()).toString();
                            workload = new Workload(width, occupancy, distribution, seed, initial, relativePath, metadata);
                            workloads.put(workloadId, workload);
                        }

                        List<StrategyType> partAStrategies = strategyOrder(PilotMatrixSpec.allStrategies(),
                                spec.orderSeed(), workloadId + "-A-32");
                        plans.add(createPlan(spec, workloadId, workload, "A", 32, partAStrategies));

                        for (int chunkSize : spec.chunkSizes()) {
                            if (chunkSize == 32) continue; // Part A is the shared chunk-size-32 reference cell.
                            List<StrategyType> strategies = spec.partBComparisonMode()
                                    == PartBComparisonMode.ALL_STRATEGIES_PER_CHUNK_SIZE
                                    ? strategyOrder(PilotMatrixSpec.allStrategies(), spec.orderSeed(),
                                            workloadId + "-B-" + chunkSize)
                                    : List.of(StrategyType.CHUNK_DIRTY);
                            plans.add(createPlan(spec, workloadId, workload, "B", chunkSize, strategies));
                        }
                    }
                }
            }
        }
        PilotSchedule schedule = new PilotSchedule(PilotSchedule.MANIFEST_VERSION, spec.pilotId(),
                environment, plans);
        schedule.writeNew(absoluteSchedule);
        return schedule;
    }

    private static PilotExperimentPlan createPlan(PilotMatrixSpec spec, String workloadId, Workload workload,
                                                   String part, int chunkSize, List<StrategyType> strategies) {
        long orderSeed = spec.orderSeed() ^ workloadId.hashCode() ^ ((long) chunkSize << 32)
                ^ (part.equals("A") ? 0xA5A5A5A5L : 0x5A5A5A5AL);
        BenchmarkConfig config = new BenchmarkConfig(
            workload.gridWidth, workload.gridWidth, spec.scenario(), workload.materialOccupancyRatio,
            workload.distribution, chunkSize, workload.seed,
                spec.warmupTicks(), spec.measuredTicks(), spec.repetitions(), strategies, StrategyOrder.FIXED);
        String experimentId = spec.pilotId() + "-" + part.toLowerCase(Locale.ROOT) + "-" + workloadId
                + "-c" + chunkSize;
        return new PilotExperimentPlan(part, workloadId, experimentId, workload.relativePath, config,
                workload.initialState, workload.metadata, orderSeed);
    }

    private static List<StrategyType> strategyOrder(List<StrategyType> strategies, long seed, String key) {
        List<StrategyType> order = new ArrayList<>(strategies);
        Collections.shuffle(order, new Random(seed ^ ((long) key.hashCode() * 0x9E3779B97F4A7C15L)));
        return List.copyOf(order);
    }

    private static String workloadBlockId(int width, double occupancy,
                                          com.fallingsand.benchmark.config.SpatialDistribution distribution,
                                          long seed) {
        return "w" + width + "x" + width + "-o" + String.format(Locale.ROOT, "%03d", Math.round(occupancy * 1000.0))
                + "-" + distribution.name().toLowerCase(Locale.ROOT) + "-s" + seed;
    }

    private record Workload(int gridWidth, double materialOccupancyRatio,
                            com.fallingsand.benchmark.config.SpatialDistribution distribution,
                            long seed, InitialStateFactory.InitialState initialState, String relativePath,
                            SnapshotArchive.ArchiveMetadata metadata) {
    }
}
