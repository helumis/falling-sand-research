package com.fallingsand.tests;

import com.fallingsand.benchmark.environment.GitSourceInfo;
import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.BenchmarkScenario;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.benchmark.config.StrategyOrder;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;
import com.fallingsand.benchmark.runner.BenchmarkRunListener;
import com.fallingsand.benchmark.runner.BenchmarkRunner;
import com.fallingsand.core.strategy.StrategyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitSourceInfoTest {
    @TempDir
    Path tempDirectory;

    @Test
    void porcelainStatusDetectsStagedUnstagedDeletedAndUntrackedChanges() throws Exception {
        Path repository = tempDirectory.resolve("repo");
        Files.createDirectory(repository);
        git(repository, "init", "-q");
        git(repository, "config", "user.name", "Benchmark Test");
        git(repository, "config", "user.email", "benchmark@example.invalid");
        Path tracked = repository.resolve("tracked.txt");
        Files.writeString(tracked, "committed", StandardCharsets.UTF_8);
        git(repository, "add", "tracked.txt");
        git(repository, "commit", "-qm", "initial");

        GitSourceInfo clean = GitSourceInfo.capture(repository);
        assertTrue(clean.hasCommit());
        assertTrue(Boolean.TRUE.equals(clean.workingTreeClean()));
        assertTrue(clean.isFormalRunEligible());
        assertDoesNotThrow(() -> clean.requireFormalRun(false));

        Files.writeString(tracked, "staged", StandardCharsets.UTF_8);
        git(repository, "add", "tracked.txt");
        assertDirty(repository);

        git(repository, "reset", "--hard", "HEAD");
        Files.writeString(tracked, "unstaged", StandardCharsets.UTF_8);
        assertDirty(repository);

        git(repository, "checkout", "--", "tracked.txt");
        Files.delete(tracked);
        assertDirty(repository);
        git(repository, "add", "-u");
        assertDirty(repository);

        git(repository, "reset", "--hard", "HEAD");
        Files.writeString(repository.resolve("untracked.txt"), "not staged", StandardCharsets.UTF_8);
        GitSourceInfo untracked = GitSourceInfo.capture(repository);
        assertFalse(Boolean.TRUE.equals(untracked.workingTreeClean()));
        assertFalse(untracked.isFormalRunEligible());
        assertNotEquals("unavailable", untracked.diffHash());
        assertThrows(IllegalStateException.class, () -> untracked.requireFormalRun(false));
        assertDoesNotThrow(() -> untracked.requireFormalRun(true));
    }

    @Test
    void missingCommitAndUnavailableGitAreNotMistakenForCleanVersionedSource() throws Exception {
        Path noCommit = tempDirectory.resolve("no-commit");
        Files.createDirectory(noCommit);
        git(noCommit, "init", "-q");
        GitSourceInfo missingCommit = GitSourceInfo.capture(noCommit);
        assertFalse(missingCommit.hasCommit());
        assertEquals("NO_COMMIT", missingCommit.sourceRevisionStatus());
        assertThrows(IllegalStateException.class, () -> missingCommit.requireFormalRun(false));
        assertDoesNotThrow(() -> missingCommit.requireFormalRun(true));

        GitSourceInfo unavailable = GitSourceInfo.capture(tempDirectory);
        assertFalse(unavailable.hasCommit());
        assertEquals("GIT_UNAVAILABLE", unavailable.sourceRevisionStatus());
        assertFalse(unavailable.isFormalRunEligible());
        assertThrows(IllegalStateException.class, () -> unavailable.requireFormalRun(false));
    }

        @Test
        void persistedRunnerApiEnforcesFormalGateAndExplicitExploratoryOverride() throws Exception {
        Path repository = tempDirectory.resolve("runner-repo");
        Files.createDirectory(repository);
        git(repository, "init", "-q");
        git(repository, "config", "user.name", "Runner Gate Test");
        git(repository, "config", "user.email", "runner-gate@example.invalid");
        Path tracked = repository.resolve("tracked.txt");
        Files.writeString(tracked, "committed", StandardCharsets.UTF_8);
        git(repository, "add", "tracked.txt");
        git(repository, "commit", "-qm", "initial");

        String oldUserDir = System.getProperty("user.dir");
        System.setProperty("user.dir", repository.toString());
        try {
            BenchmarkConfig config = new BenchmarkConfig(8, 8, BenchmarkScenario.EMPTY_WORLD, 0.0,
                SpatialDistribution.UNIFORM, 8, 10L, 0, 1, 1,
                java.util.List.of(StrategyType.FULL_GRID), StrategyOrder.FIXED);
            BenchmarkRunListener listener = noOpListener();
            BenchmarkEnvironment cleanEnvironment = BenchmarkEnvironment.capture(repository,
                GitSourceInfo.capture(repository));
            new BenchmarkRunner().run(config, "gate-clean", false, cleanEnvironment, listener);
                new BenchmarkRunner().run(config, "gate-clean-captured", false, listener);

            Files.writeString(tracked, "staged", StandardCharsets.UTF_8);
            git(repository, "add", "tracked.txt");
            BenchmarkEnvironment stagedEnvironment = BenchmarkEnvironment.capture(repository,
                GitSourceInfo.capture(repository));
            assertThrows(IllegalStateException.class,
                () -> new BenchmarkRunner().run(config, "gate-staged-blocked", false,
                    stagedEnvironment, listener));
                assertThrows(IllegalStateException.class,
                    () -> new BenchmarkRunner().run(config, "gate-staged-no-environment", false, listener));
            assertDoesNotThrow(() -> new BenchmarkRunner().run(config, "gate-staged-allowed", true,
                stagedEnvironment, listener));

            git(repository, "reset", "--hard", "HEAD");
            Files.writeString(tracked, "unstaged", StandardCharsets.UTF_8);
            BenchmarkEnvironment unstagedEnvironment = BenchmarkEnvironment.capture(repository,
                GitSourceInfo.capture(repository));
            assertThrows(IllegalStateException.class,
                () -> new BenchmarkRunner().run(config, "gate-unstaged-blocked", false,
                    unstagedEnvironment, listener));

            git(repository, "checkout", "--", "tracked.txt");
            Files.writeString(repository.resolve("untracked.txt"), "untracked", StandardCharsets.UTF_8);
            BenchmarkEnvironment untrackedEnvironment = BenchmarkEnvironment.capture(repository,
                GitSourceInfo.capture(repository));
            assertThrows(IllegalStateException.class,
                () -> new BenchmarkRunner().run(config, "gate-untracked-blocked", false,
                    untrackedEnvironment, listener));
            assertDoesNotThrow(() -> new BenchmarkRunner().run(config, "gate-untracked-allowed", true,
                untrackedEnvironment, listener));

            Files.delete(repository.resolve("untracked.txt"));
            Files.delete(tracked);
            git(repository, "add", "-u");
            BenchmarkEnvironment deletedEnvironment = BenchmarkEnvironment.capture(repository,
                GitSourceInfo.capture(repository));
            assertThrows(IllegalStateException.class,
                () -> new BenchmarkRunner().run(config, "gate-deleted-blocked", false,
                    deletedEnvironment, listener));
        } finally {
            System.setProperty("user.dir", oldUserDir);
        }
        }

        @Test
        void persistedRunnerApiRejectsMissingCommitAndUnavailableGitUnlessExplicitlyAllowed() throws Exception {
        Path noCommit = tempDirectory.resolve("runner-no-commit");
        Files.createDirectory(noCommit);
        git(noCommit, "init", "-q");
        String oldUserDir = System.getProperty("user.dir");
        System.setProperty("user.dir", noCommit.toString());
        try {
            BenchmarkConfig config = new BenchmarkConfig(8, 8, BenchmarkScenario.EMPTY_WORLD, 0.0,
                SpatialDistribution.UNIFORM, 8, 11L, 0, 1, 1,
                java.util.List.of(StrategyType.FULL_GRID), StrategyOrder.FIXED);
            BenchmarkRunListener listener = noOpListener();
            BenchmarkEnvironment noCommitEnvironment = BenchmarkEnvironment.capture(noCommit,
                GitSourceInfo.capture(noCommit));
            assertThrows(IllegalStateException.class,
                () -> new BenchmarkRunner().run(config, "gate-no-commit-blocked", false,
                    noCommitEnvironment, listener));
            assertDoesNotThrow(() -> new BenchmarkRunner().run(config, "gate-no-commit-allowed", true,
                noCommitEnvironment, listener));

            System.setProperty("user.dir", tempDirectory.resolve("not-a-repository").toString());
            BenchmarkEnvironment unavailableEnvironment = BenchmarkEnvironment.capture(
                tempDirectory.resolve("not-a-repository"), GitSourceInfo.capture(tempDirectory.resolve("not-a-repository")));
            assertThrows(IllegalStateException.class,
                () -> new BenchmarkRunner().run(config, "gate-git-unavailable-blocked", false,
                    unavailableEnvironment, listener));
            assertDoesNotThrow(() -> new BenchmarkRunner().run(config, "gate-git-unavailable-allowed", true,
                unavailableEnvironment, listener));
        } finally {
            System.setProperty("user.dir", oldUserDir);
        }
        }

    private static void assertDirty(Path repository) {
        GitSourceInfo state = GitSourceInfo.capture(repository);
        assertFalse(Boolean.TRUE.equals(state.workingTreeClean()));
        assertFalse(state.isFormalRunEligible());
    }

    private static BenchmarkRunListener noOpListener() {
        return new BenchmarkRunListener() {
            @Override
            public void onRunStarted(String runId, int repetition, int executionOrderIndex, StrategyType strategy) {
            }

            @Override
            public void onRunCompleted(com.fallingsand.benchmark.result.BenchmarkRunResult result) {
            }
        };
    }

    private static void git(Path workingDirectory, String... args) throws Exception {
        String[] command = new String[args.length + 3];
        command[0] = "git";
        command[1] = "-C";
        command[2] = workingDirectory.toString();
        System.arraycopy(args, 0, command, 3, args.length);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("git command timed out");
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("git command failed: " + new String(process.getInputStream().readAllBytes()));
        }
    }
}
