package com.fallingsand.benchmark.environment;

import com.fallingsand.benchmark.config.BenchmarkVersions;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

/** Runtime facts captured outside the measured tick interval. Unknown facts are marked unavailable. */
public record BenchmarkEnvironment(
        String javaVersion,
        String jvmVendor,
        String jvmName,
        String jvmArguments,
        String operatingSystem,
        String operatingSystemVersion,
        String osArchitecture,
        String cpuModel,
        int availableProcessors,
        long maxHeapBytes,
        String garbageCollectors,
        String gitCommitHash,
        Boolean gitWorkingTreeClean,
        String sourceRevisionStatus,
        String gitDiffHash,
        String simulationSemanticsVersion,
        String generatorVersion,
        int schemaVersion,
        boolean unversionedRun,
        String experimentTimestamp
) {
    public static BenchmarkEnvironment capture() {
        return capture(Path.of(System.getProperty("user.dir", ".")));
    }

    public static BenchmarkEnvironment capture(Path repositoryRoot) {
        return capture(repositoryRoot, GitSourceInfo.capture(repositoryRoot));
    }

    public static BenchmarkEnvironment capture(Path repositoryRoot, GitSourceInfo git) {
        List<String> arguments = ManagementFactory.getRuntimeMXBean().getInputArguments();
        String collectors = ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(GarbageCollectorMXBean::getName)
                .collect(Collectors.joining(";"));
        if (collectors.isBlank()) collectors = "unavailable";
        return new BenchmarkEnvironment(
                property("java.version"), property("java.vm.vendor"), property("java.vm.name"),
                arguments.isEmpty() ? "" : String.join(" ", arguments),
                property("os.name"), property("os.version"), property("os.arch"), CpuModel.detect(),
                Runtime.getRuntime().availableProcessors(),
                Runtime.getRuntime().maxMemory(), collectors, git.commitHash(), git.workingTreeClean(),
                git.sourceRevisionStatus(), git.diffHash(), BenchmarkVersions.SIMULATION_SEMANTICS_VERSION,
                BenchmarkVersions.GENERATOR_VERSION, BenchmarkVersions.CSV_SCHEMA_VERSION,
                !git.isFormalRunEligible(), Instant.now().toString()
        );
    }

    private static String property(String name) {
        return System.getProperty(name, "unavailable");
    }

    public static RuntimeObservation observeRuntime() {
        long used = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long gcCount = 0L;
        long gcTime = 0L;
        boolean countKnown = false;
        boolean timeKnown = false;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            long count = bean.getCollectionCount();
            long time = bean.getCollectionTime();
            if (count >= 0L) {
                gcCount += count;
                countKnown = true;
            }
            if (time >= 0L) {
                gcTime += time;
                timeKnown = true;
            }
        }
        return new RuntimeObservation(used, countKnown ? gcCount : null, timeKnown ? gcTime : null);
    }

    public record RuntimeObservation(long heapUsedBytes, Long gcCount, Long gcTimeMs) {
    }
}
