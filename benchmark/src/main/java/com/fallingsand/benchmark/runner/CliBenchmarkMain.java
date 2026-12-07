package com.fallingsand.benchmark.runner;

import com.fallingsand.benchmark.config.BenchmarkCliOptions;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.environment.GitSourceInfo;
import com.fallingsand.benchmark.export.BenchmarkResultWriter;
import com.fallingsand.benchmark.matrix.PilotMatrixCli;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

/** Headless command-line entry point for reproducible benchmark experiments. */
public final class CliBenchmarkMain {
    private CliBenchmarkMain() {
    }

    public static void main(String[] args) throws Exception {
        if (PilotMatrixCli.dispatch(args)) return;
        if (Arrays.asList(args).contains("--help")) {
            printUsage();
            return;
        }
        BenchmarkCliOptions options = BenchmarkCliOptions.parse(args);
        if (options.usedDeprecatedActiveRatioAlias()) {
            System.err.println("Warning: --active-ratio is deprecated; use --material-occupancy-ratio.");
        }

        Path repositoryRoot = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        GitSourceInfo git = GitSourceInfo.capture(repositoryRoot);
        if (options.formalMode()) {
            git.requireFormalRun(options.allowUnversioned());
        } else if (!git.isFormalRunEligible()) {
            System.err.println("Warning: exploratory run uses unversioned or dirty source state: "
                    + git.sourceRevisionStatus() + "; results will be marked unversioned_run=true.");
        }
        boolean unversionedRun = !git.isFormalRunEligible();
        BenchmarkEnvironment environment = BenchmarkEnvironment.capture(repositoryRoot, git);
        String experimentId = options.experimentId() == null || options.experimentId().isBlank()
                ? UUID.randomUUID().toString() : options.experimentId();

        BenchmarkResultWriter.ExperimentSession session = new BenchmarkResultWriter()
                .begin(options.outputDirectory(), experimentId, options.config(), environment);
        try (session) {
            boolean allowUnversioned = !options.formalMode() || options.allowUnversioned();
            new BenchmarkRunner().run(options.config(), experimentId, allowUnversioned, environment, session);
            session.complete();
        } catch (Exception exception) {
            session.fail(exception);
            throw exception;
        }
        System.out.println("Completed experiment " + experimentId + ".");
        System.out.println("Results: " + session.experimentDirectory().toAbsolutePath());
    }

    private static void printUsage() {
        System.out.println("Headless Falling Sand benchmark options:");
        System.out.println("  --width N --height N --scenario NAME");
        System.out.println("  --material-occupancy-ratio R (deprecated alias: --active-ratio R)");
        System.out.println("  --distribution UNIFORM|CLUSTERED|SCATTERED|STRIPED|LOCALIZED");
        System.out.println("  --strategies FULL_GRID,DIRTY_CELL,CHUNK_DIRTY --chunk-size 8|16|32|64|128");
        System.out.println("  --seed N --warmup N --ticks N --repetitions N --order FIXED|ROTATING|SHUFFLED");
        System.out.println("  --experiment-id ID --output DIR --formal [--allow-unversioned]");
        System.out.println("Pilot preflight:");
        System.out.println("  --pilot-plan FILE --pilot-id ID --seeds 1101,2202,3303 [--allow-unversioned]");
        System.out.println("  --pilot-replay FILE --output-parent DIR [--allow-unversioned]");
        System.out.println("  --pilot-validate FILE --pilot-output DIR");
    }
}
