package com.fallingsand.benchmark.environment;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Git revision and porcelain status captured from the actual source tree. */
public record GitSourceInfo(
        String commitHash,
        Boolean workingTreeClean,
        String sourceRevisionStatus,
        String diffHash
) {
    private static final String UNAVAILABLE = "unavailable";

    public static GitSourceInfo capture(Path repositoryRoot) {
        GitResult status = runGit(repositoryRoot, "status", "--porcelain=v1", "-z", "--untracked-files=all");
        if (!status.available()) {
            return new GitSourceInfo(UNAVAILABLE, null, "GIT_UNAVAILABLE", UNAVAILABLE);
        }

        String porcelain = status.outputText();
        boolean clean = porcelain.isEmpty();
        GitResult commit = runGit(repositoryRoot, "rev-parse", "--verify", "HEAD");
        if (!commit.available()) {
            return new GitSourceInfo(UNAVAILABLE, clean, "NO_COMMIT", UNAVAILABLE);
        }

        String hash = commit.outputText().trim();
        String diffHash = calculateDiffHash(repositoryRoot, porcelain);
        return new GitSourceInfo(hash, clean, clean ? "COMMITTED_CLEAN" : "COMMITTED_DIRTY", diffHash);
    }

    public boolean hasCommit() {
        return !UNAVAILABLE.equals(commitHash);
    }

    public boolean isFormalRunEligible() {
        return hasCommit() && Boolean.TRUE.equals(workingTreeClean);
    }

    public void requireFormalRun(boolean allowUnversioned) {
        if (!isFormalRunEligible() && !allowUnversioned) {
            throw new IllegalStateException("Formal benchmark requires an available Git commit and an empty "
                    + "`git status --porcelain --untracked-files=all`; source status=" + sourceRevisionStatus
                    + ", commit=" + commitHash + ". Use explicit --allow-unversioned only for exploratory runs.");
        }
    }

    private static String calculateDiffHash(Path root, String porcelain) {
        GitResult diff = runGit(root, "diff", "--binary", "HEAD");
        GitResult stagedDiff = runGit(root, "diff", "--binary", "--cached", "HEAD");
        if (!diff.available() || !stagedDiff.available()) return UNAVAILABLE;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(diff.output());
            digest.update(stagedDiff.output());
            for (String record : porcelain.split("\u0000")) {
                if (record.startsWith("?? ")) {
                    String relativePath = record.substring(3);
                    Path untracked = root.resolve(relativePath);
                    if (Files.isRegularFile(untracked)) {
                        digest.update(relativePath.getBytes(StandardCharsets.UTF_8));
                        digest.update(Files.readAllBytes(untracked));
                    } else if (Files.isSymbolicLink(untracked)) {
                        digest.update(relativePath.getBytes(StandardCharsets.UTF_8));
                        digest.update(Files.readSymbolicLink(untracked).toString().getBytes(StandardCharsets.UTF_8));
                    } else {
                        return UNAVAILABLE;
                    }
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException exception) {
            return UNAVAILABLE;
        }
    }

    private static GitResult runGit(Path root, String... arguments) {
        List<String> command = new ArrayList<>(arguments.length + 2);
        command.add("git");
        command.add("-C");
        command.add(root.toAbsolutePath().normalize().toString());
        command.addAll(List.of(arguments));
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            Process started = process;
            Thread reader = Thread.ofVirtual().start(() -> {
                try {
                    processOutput(started, output);
                } catch (IOException ignored) {
                    // The process result will be marked unavailable if output collection failed.
                }
            });
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new GitResult(false, new byte[0]);
            }
            reader.join(500L);
            if (process.exitValue() != 0 || reader.isAlive()) return new GitResult(false, new byte[0]);
            return new GitResult(true, output.toByteArray());
        } catch (Exception exception) {
            if (process != null) process.destroyForcibly();
            return new GitResult(false, new byte[0]);
        }
    }

    private static void processOutput(Process process, ByteArrayOutputStream output) throws IOException {
        try (var input = process.getInputStream()) {
            input.transferTo(output);
        }
    }

    private record GitResult(boolean available, byte[] output) {
        private String outputText() {
            return new String(output, StandardCharsets.UTF_8);
        }
    }
}
