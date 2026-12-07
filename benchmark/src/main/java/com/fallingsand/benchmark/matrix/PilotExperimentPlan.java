package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;

/** One exact Experiment configuration plus the shared immutable initial workload artifact. */
public record PilotExperimentPlan(
        String part,
        String workloadBlockId,
        String experimentId,
        String snapshotRelativePath,
        BenchmarkConfig config,
        InitialStateFactory.InitialState initialState,
        SnapshotArchive.ArchiveMetadata snapshotMetadata,
        long orderSeed
) {
}
