package com.fallingsand.benchmark.snapshot;

import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Versioned, self-validating archive for exact initial Grid bytes and the Seed that generated them. */
public final class SnapshotArchive {
    public static final int FORMAT_VERSION = 1;
    private static final int MAGIC = 0x4653534E; // FSSN
    private static final int SHA256_BYTES = 32;

    private SnapshotArchive() {
    }

    /** Writes a new archive; existing files are never replaced. I/O duration is returned separately. */
    public static ArchiveMetadata writeNew(Path path, GridSnapshot snapshot, long seed) throws IOException {
        byte[] cells = snapshot.toByteArray();
        validateMaterialIds(cells);
        long stateHash = StateHasher.hash64(snapshot);
        byte[] sha256 = sha256(snapshot);
        long startNs = System.nanoTime();
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(path,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            output.writeInt(snapshot.getWidth());
            output.writeInt(snapshot.getHeight());
            output.writeLong(snapshot.getTickCount());
            output.writeLong(seed);
            output.writeInt(cells.length);
            output.write(cells);
            output.writeLong(stateHash);
            output.write(sha256);
        }
        long elapsed = System.nanoTime() - startNs;
        return new ArchiveMetadata(FORMAT_VERSION, snapshot.getWidth(), snapshot.getHeight(),
                snapshot.getTickCount(), seed, cells.length, stateHash, HexFormat.of().formatHex(sha256),
                Files.size(path), elapsed);
    }

    public static ArchivedSnapshot read(Path path) throws IOException {
        long startNs = System.nanoTime();
        try (DataInputStream input = new DataInputStream(Files.newInputStream(path))) {
            if (input.readInt() != MAGIC) throw new IOException("Invalid snapshot archive magic");
            int version = input.readInt();
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported snapshot archive version: " + version);
            }
            int width = input.readInt();
            int height = input.readInt();
            long tickCount = input.readLong();
            long seed = input.readLong();
            int cellCount = input.readInt();
            int expectedCells;
            try {
                expectedCells = Math.multiplyExact(width, height);
            } catch (ArithmeticException exception) {
                throw new IOException("Snapshot dimensions overflow", exception);
            }
            if (width <= 0 || height <= 0 || tickCount < 0 || cellCount != expectedCells) {
                throw new IOException("Invalid snapshot dimensions, tick count, or Cell count");
            }
            long expectedBytes = 36L + cellCount + Long.BYTES + SHA256_BYTES;
            if (Files.size(path) != expectedBytes) throw new IOException("Snapshot archive size mismatch");
            byte[] cells = input.readNBytes(cellCount);
            if (cells.length != cellCount) throw new EOFException("Truncated snapshot Cell data");
            validateMaterialIds(cells);
            long storedHash = input.readLong();
            byte[] storedSha = input.readNBytes(SHA256_BYTES);
            if (storedSha.length != SHA256_BYTES || input.read() != -1) {
                throw new IOException("Truncated or trailing snapshot archive data");
            }
            GridSnapshot snapshot;
            try {
                snapshot = new GridSnapshot(width, height, cells, tickCount);
            } catch (IllegalArgumentException | ArithmeticException exception) {
                throw new IOException("Invalid archived GridSnapshot", exception);
            }
            long actualHash = StateHasher.hash64(snapshot);
            byte[] actualSha = sha256(snapshot);
            if (storedHash != actualHash || !MessageDigest.isEqual(storedSha, actualSha)) {
                throw new IOException("Snapshot archive Hash mismatch");
            }
            long elapsed = System.nanoTime() - startNs;
            ArchiveMetadata metadata = new ArchiveMetadata(version, width, height, tickCount, seed,
                    cellCount, storedHash, HexFormat.of().formatHex(storedSha), Files.size(path), elapsed);
            return new ArchivedSnapshot(snapshot, seed, metadata);
        }
    }

    private static void validateMaterialIds(byte[] cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            if (!MaterialId.isBuiltin(cells[i])) {
                throw new IOException("Unknown material ID " + (cells[i] & 0xFF) + " at Cell " + i);
            }
        }
    }

    private static byte[] sha256(GridSnapshot snapshot) throws IOException {
        try {
            byte[] cells = snapshot.toByteArray();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(new byte[]{
                    (byte) (snapshot.getWidth() >>> 24), (byte) (snapshot.getWidth() >>> 16),
                    (byte) (snapshot.getWidth() >>> 8), (byte) snapshot.getWidth(),
                    (byte) (snapshot.getHeight() >>> 24), (byte) (snapshot.getHeight() >>> 16),
                    (byte) (snapshot.getHeight() >>> 8), (byte) snapshot.getHeight()
            });
            return digest.digest(cells);
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable", exception);
        }
    }

    public record ArchiveMetadata(
            int formatVersion,
            int gridWidth,
            int gridHeight,
            long tickCount,
            long seed,
            int cellCount,
            long stateHash64,
            String stateHashSha256,
            long fileSizeBytes,
            long ioTimeNs
    ) {
    }

    public record ArchivedSnapshot(GridSnapshot snapshot, long seed, ArchiveMetadata metadata) {
    }
}
