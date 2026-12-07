package com.fallingsand.benchmark.matrix;

import com.fallingsand.benchmark.config.BenchmarkScenario;
import com.fallingsand.benchmark.environment.BenchmarkEnvironment;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** CLI commands for creating, replaying, and validating the saved Pilot matrix. */
public final class PilotMatrixCli {
    private PilotMatrixCli() {
    }

    public static boolean dispatch(String[] args) throws Exception {
        boolean plan = contains(args, "--pilot-plan");
        boolean replay = contains(args, "--pilot-replay");
        boolean validate = contains(args, "--pilot-validate");
        int modes = (plan ? 1 : 0) + (replay ? 1 : 0) + (validate ? 1 : 0);
        if (modes == 0) return false;
        if (modes != 1) throw new IllegalArgumentException("Choose exactly one Pilot action");
        if (contains(args, "--help")) {
            printUsage();
            return true;
        }
        Options options = Options.parse(args);
        if (plan) {
            PilotMatrixSpec defaults = PilotMatrixSpec.phase61Defaults(options.pilotId, options.seeds,
                    options.partBMode);
            PilotMatrixSpec spec = new PilotMatrixSpec(defaults.pilotId(), defaults.gridSizes(),
                    defaults.materialOccupancyRatios(), defaults.distributions(), defaults.seeds(),
                    BenchmarkScenario.DISTRIBUTED_ACTIVITY, defaults.chunkSizes(), options.warmupTicks,
                    options.measuredTicks, options.repetitions, options.partBMode, options.orderSeed);
            PilotSchedule schedule = PilotSchedulePlanner.createAndWrite(options.scheduleFile, spec,
                    options.allowUnversioned);
            System.out.println("Created Pilot schedule " + options.scheduleFile.toAbsolutePath()
                    + " experiments=" + schedule.experiments().size()
                    + " runs=" + schedule.expectedRunCount());
        } else {
            PilotSchedule schedule = PilotSchedule.read(options.scheduleFile);
            if (replay) {
                Path output = new PilotMatrixRunner().replay(options.scheduleFile, options.outputParent,
                        options.allowUnversioned);
                System.out.println("Pilot replay completed: " + output.toAbsolutePath());
            } else {
                PilotScheduleValidator.ValidationSummary summary = PilotScheduleValidator.validatePilot(
                        schedule, options.pilotOutputDirectory);
                System.out.println("Pilot validation passed: experiments=" + summary.experimentCount()
                        + " runs=" + summary.runCount() + " ticks=" + summary.tickCount());
            }
        }
        return true;
    }

    private static void printUsage() {
        System.out.println("Pilot matrix actions:");
        System.out.println("  --pilot-plan FILE --pilot-id ID --seeds 1101,2202,3303");
        System.out.println("      [--part-b-mode CHUNK_DIRTY_ONLY|ALL_STRATEGIES_PER_CHUNK_SIZE]");
        System.out.println("      [--warmup 200 --ticks 500 --repetitions 1 --order-seed N --allow-unversioned]");
        System.out.println("  --pilot-replay FILE --output-parent DIR [--allow-unversioned]");
        System.out.println("  --pilot-validate FILE --pilot-output DIR");
        System.out.println("Plan defaults: 100/250 Grid, 5/25/50% occupancy, UNIFORM/CLUSTERED/SCATTERED, 5 Chunk Sizes.");
    }

    private static boolean contains(String[] args, String option) {
        return Arrays.asList(args).contains(option);
    }

    private static final class Options {
        private Path scheduleFile;
        private Path outputParent = Path.of("experiments", "results");
        private Path pilotOutputDirectory;
        private String pilotId = "phase61-pilot";
        private List<Long> seeds = List.of(1101L, 2202L, 3303L);
        private int warmupTicks = 200;
        private int measuredTicks = 500;
        private int repetitions = 1;
        private long orderSeed = 0x6A09E667F3BCC909L;
        private PartBComparisonMode partBMode = PartBComparisonMode.CHUNK_DIRTY_ONLY;
        private boolean allowUnversioned;
        private boolean pilotOutputExplicit;

        private static Options parse(String[] args) {
            Options options = new Options();
            boolean plan = false;
            boolean replay = false;
            boolean validate = false;
            for (int i = 0; i < args.length; i++) {
                String key = args[i];
                if (key.equals("--allow-unversioned")) {
                    options.allowUnversioned = true;
                    continue;
                }
                if (key.equals("--pilot-plan")) plan = true;
                else if (key.equals("--pilot-replay")) replay = true;
                else if (key.equals("--pilot-validate")) validate = true;
                if (!key.startsWith("--") || i + 1 >= args.length) {
                    throw new IllegalArgumentException("Expected Pilot option and value, got: " + key);
                }
                String value = args[++i];
                switch (key) {
                    case "--pilot-plan", "--pilot-replay" -> options.scheduleFile = Path.of(value);
                    case "--pilot-validate" -> options.scheduleFile = Path.of(value);
                    case "--output-parent" -> options.outputParent = Path.of(value);
                    case "--pilot-output" -> {
                        options.pilotOutputDirectory = Path.of(value);
                        options.pilotOutputExplicit = true;
                    }
                    case "--pilot-id" -> options.pilotId = value;
                    case "--seeds" -> options.seeds = parseSeeds(value);
                    case "--warmup" -> options.warmupTicks = Integer.parseInt(value);
                    case "--ticks" -> options.measuredTicks = Integer.parseInt(value);
                    case "--repetitions" -> options.repetitions = Integer.parseInt(value);
                    case "--order-seed" -> options.orderSeed = Long.parseLong(value);
                    case "--part-b-mode" -> options.partBMode = PartBComparisonMode.valueOf(
                            value.toUpperCase(Locale.ROOT));
                    default -> {
                        if (!key.equals("--pilot-plan") && !key.equals("--pilot-replay")
                                && !key.equals("--pilot-validate")) {
                            throw new IllegalArgumentException("Unknown Pilot option: " + key);
                        }
                    }
                }
            }
            int selected = (plan ? 1 : 0) + (replay ? 1 : 0) + (validate ? 1 : 0);
            if (selected != 1 || options.scheduleFile == null) {
                throw new IllegalArgumentException("Select one Pilot action and provide its Schedule file");
            }
            if (validate && !options.pilotOutputExplicit) {
                throw new IllegalArgumentException("--pilot-validate requires --pilot-output DIR");
            }
            return options;
        }

        private static List<Long> parseSeeds(String value) {
            List<Long> result = new ArrayList<>();
            for (String token : value.split(",")) result.add(Long.parseLong(token.trim()));
            if (result.isEmpty()) throw new IllegalArgumentException("At least one Seed is required");
            return List.copyOf(result);
        }
    }
}
