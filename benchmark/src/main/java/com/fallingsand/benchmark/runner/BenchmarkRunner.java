package com.fallingsand.benchmark.runner;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.StrategyOrder;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.environment.GitSourceInfo;
import com.fallingsand.benchmark.result.BenchmarkRunResult;
import com.fallingsand.benchmark.scenario.InitialStateFactory;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.StrategyType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.nio.file.Path;
import java.io.IOException;
import java.util.UUID;

/** Headless experiment orchestrator. CSV output and state hashing remain outside tick timing. */
public final class BenchmarkRunner {
    private static final long MAX_IN_MEMORY_RESULT_SAMPLES = 100_000L;
    private final BenchmarkExecutor executor;

    public BenchmarkRunner() {
        this(new BenchmarkExecutor());
    }

    public BenchmarkRunner(BenchmarkExecutor executor) {
        this.executor = executor;
    }

    /**
     * In-memory convenience method for tests and exploratory analysis only. It intentionally allows
     * unversioned source state and does not persist provenance; use a gated listener API for Pilot runs.
     */
    @Deprecated(forRemoval = false)
    public List<BenchmarkRunResult> run(BenchmarkConfig config) {
        long resultSamples = Math.multiplyExact(
            Math.multiplyExact((long) config.measuredTicks(), config.repetitions()), config.strategies().size());
        if (resultSamples > MAX_IN_MEMORY_RESULT_SAMPLES) {
            throw new IllegalArgumentException("In-memory result collection is limited to "
                + MAX_IN_MEMORY_RESULT_SAMPLES + " tick samples; use the streaming run listener API");
        }
        List<BenchmarkRunResult> results = new ArrayList<>();
        String experimentId = UUID.randomUUID().toString();
        try {
            // This in-memory convenience API is explicitly exploratory and produces no persisted experiment.
            run(config, experimentId, true, new BenchmarkRunListener() {
                @Override
                public void onRunStarted(String runId, int repetition, int executionOrderIndex,
                                         StrategyType strategy) {
                }

                @Override
                public void onRunCompleted(BenchmarkRunResult result) {
                    results.add(result);
                }
            });
        } catch (IOException exception) {
            throw new IllegalStateException("In-memory benchmark listener unexpectedly failed", exception);
        }
        return List.copyOf(results);
    }

    public void run(BenchmarkConfig config, String experimentId, boolean allowUnversioned,
                    BenchmarkRunListener listener) throws IOException {
        Path repositoryRoot = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        GitSourceInfo git = GitSourceInfo.capture(repositoryRoot);
        git.requireFormalRun(allowUnversioned);
        BenchmarkEnvironment environment = BenchmarkEnvironment.capture(repositoryRoot, git);
        runValidated(config, experimentId, environment, listener, null);
    }

    /**
     * Backward-compatible persisted entry point. It is formal by default; exploratory callers must
     * explicitly use the overload that includes {@code allowUnversioned}.
     */
    public void run(BenchmarkConfig config, String experimentId, BenchmarkEnvironment environment,
                    BenchmarkRunListener listener) throws IOException {
        run(config, experimentId, false, environment, listener);
    }

    public void run(BenchmarkConfig config, String experimentId, boolean allowUnversioned,
                    BenchmarkEnvironment suppliedEnvironment, BenchmarkRunListener listener) throws IOException {
        runWithInitialState(config, experimentId, allowUnversioned, suppliedEnvironment, listener, null);
    }

    /** Replays all Strategy Runs from the exact same externally archived initial Grid state. */
    public void runFromInitialState(BenchmarkConfig config, String experimentId, boolean allowUnversioned,
                                    BenchmarkEnvironment suppliedEnvironment, BenchmarkRunListener listener,
                                    InitialStateFactory.InitialState initialState) throws IOException {
        java.util.Objects.requireNonNull(initialState, "initialState must not be null");
        if (initialState.snapshot().getWidth() != config.gridWidth()
                || initialState.snapshot().getHeight() != config.gridHeight()) {
            throw new IllegalArgumentException("Archived Snapshot dimensions do not match BenchmarkConfig");
        }
        runWithInitialState(config, experimentId, allowUnversioned, suppliedEnvironment, listener, initialState);
    }

    private void runWithInitialState(BenchmarkConfig config, String experimentId, boolean allowUnversioned,
                                     BenchmarkEnvironment suppliedEnvironment, BenchmarkRunListener listener,
                                     InitialStateFactory.InitialState initialState) throws IOException {
        Path repositoryRoot = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        GitSourceInfo git = GitSourceInfo.capture(repositoryRoot);
        git.requireFormalRun(allowUnversioned);
        ensureEnvironmentMatchesGit(suppliedEnvironment, git);
        runValidated(config, experimentId, suppliedEnvironment, listener, initialState);
    }

    private void runValidated(BenchmarkConfig config, String experimentId, BenchmarkEnvironment environment,
                              BenchmarkRunListener listener,
                              InitialStateFactory.InitialState fixedInitialState) throws IOException {
        if (experimentId == null || experimentId.isBlank()) {
            throw new IllegalArgumentException("experimentId must not be blank");
        }
        if (listener == null) throw new NullPointerException("listener must not be null");
        for (int repetition = 0; repetition < config.repetitions(); repetition++) {
            long stateStart = System.nanoTime();
                InitialStateFactory.InitialState state = fixedInitialState != null
                    ? fixedInitialState : InitialStateFactory.create(config);
            long stateGenerationTimeNs = System.nanoTime() - stateStart;
            GridSnapshot initialSnapshot = state.snapshot();
            long initialHash = StateHasher.hash64(initialSnapshot);
            List<StrategyType> order = executionOrder(config, repetition);
            Long repetitionFinalHash = null;
            for (int orderIndex = 0; orderIndex < order.size(); orderIndex++) {
                StrategyType strategy = order.get(orderIndex);
                String runId = createRunId(experimentId, repetition, strategy);
                listener.onRunStarted(runId, repetition, orderIndex, strategy);
                BenchmarkRunResult result = executor.execute(
                    experimentId, runId, config, repetition, orderIndex, strategy, state,
                    stateGenerationTimeNs, initialHash, environment
                );
                if (repetitionFinalHash == null) {
                    repetitionFinalHash = result.summary().finalStateHash();
                } else if (repetitionFinalHash != result.summary().finalStateHash()) {
                    throw new IllegalStateException("Strategy state mismatch in repetition " + repetition
                            + " at " + strategy + ": expected " + repetitionFinalHash
                            + " but got " + result.summary().finalStateHash());
                }
                listener.onRunCompleted(result);
            }
        }
    }

    private static void ensureEnvironmentMatchesGit(BenchmarkEnvironment environment, GitSourceInfo git) {
        if (environment == null) throw new NullPointerException("environment must not be null");
        if (!environment.gitCommitHash().equals(git.commitHash())
                || !java.util.Objects.equals(environment.gitWorkingTreeClean(), git.workingTreeClean())
                || !environment.sourceRevisionStatus().equals(git.sourceRevisionStatus())
                || !environment.gitDiffHash().equals(git.diffHash())
                || environment.unversionedRun() != !git.isFormalRunEligible()) {
            throw new IllegalStateException("Supplied BenchmarkEnvironment does not match the current Git source state");
        }
    }

    private static List<StrategyType> executionOrder(BenchmarkConfig config, int repetition) {
        List<StrategyType> order = new ArrayList<>(config.strategies());
        if (order.size() <= 1) return order;
        if (config.strategyOrder() == StrategyOrder.ROTATING) {
            Collections.rotate(order, -(repetition % order.size()));
        } else if (config.strategyOrder() == StrategyOrder.SHUFFLED) {
            Collections.shuffle(order, new Random(config.seed() ^ (0x9E3779B97F4A7C15L * (repetition + 1L))));
        }
        return order;
    }

    private static String createRunId(String experimentId, int repetition, StrategyType strategy) {
        return experimentId + "-r" + repetition + "-" + strategy.name().toLowerCase(java.util.Locale.ROOT);
    }
}
