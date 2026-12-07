package com.fallingsand.benchmark.environment;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Best-effort CPU model query. Returns unavailable instead of inferring a model from architecture. */
final class CpuModel {
    private CpuModel() {
    }

    static String detect() {
        String processorIdentifier = System.getenv("PROCESSOR_IDENTIFIER");
        if (processorIdentifier != null && !processorIdentifier.isBlank()) return processorIdentifier.trim();

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac")) return query(new String[]{"/usr/sbin/sysctl", "-n", "machdep.cpu.brand_string"});
        if (os.contains("linux")) {
            String output = query(new String[]{"/usr/bin/lscpu"});
            for (String line : output.split("\\R")) {
                int colon = line.indexOf(':');
                if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("Model name")) {
                    String model = line.substring(colon + 1).trim();
                    if (!model.isEmpty()) return model;
                }
            }
        }
        return "unavailable";
    }

    private static String query(String[] command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            Process started = process;
            Thread reader = Thread.ofVirtual().start(() -> {
                try (var stream = started.getInputStream()) {
                    stream.transferTo(output);
                } catch (Exception ignored) {
                    // A nonzero process or empty result is explicitly unavailable below.
                }
            });
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "unavailable";
            }
            reader.join(500L);
            if (process.exitValue() != 0 || reader.isAlive()) return "unavailable";
            String result = output.toString(StandardCharsets.UTF_8).trim();
            return result.isEmpty() ? "unavailable" : result;
        } catch (Exception exception) {
            if (process != null) process.destroyForcibly();
            return "unavailable";
        }
    }
}
