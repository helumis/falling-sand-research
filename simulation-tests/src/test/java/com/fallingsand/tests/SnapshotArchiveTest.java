package com.fallingsand.tests;

import com.fallingsand.benchmark.snapshot.SnapshotArchive;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnapshotArchiveTest {
    @TempDir
    Path tempDirectory;

    @Test
    void roundTripPreservesFormatDimensionsTickSeedBytesAndHashes() throws Exception {
        byte[] cells = {MaterialId.AIR, MaterialId.SAND, MaterialId.WATER, MaterialId.WALL,
                MaterialId.WATER, MaterialId.AIR};
        GridSnapshot source = new GridSnapshot(3, 2, cells, 17L);
        Path archivePath = tempDirectory.resolve("initial.fssnap");
        SnapshotArchive.ArchiveMetadata written = SnapshotArchive.writeNew(archivePath, source, 987654321L);
        SnapshotArchive.ArchivedSnapshot restored = SnapshotArchive.read(archivePath);

        assertEquals(1, written.formatVersion());
        assertEquals(source.getWidth(), restored.snapshot().getWidth());
        assertEquals(source.getHeight(), restored.snapshot().getHeight());
        assertEquals(source.getTickCount(), restored.snapshot().getTickCount());
        assertEquals(987654321L, restored.seed());
        assertArrayEquals(source.toByteArray(), restored.snapshot().toByteArray());
        assertEquals(StateHasher.hash64(source), restored.metadata().stateHash64());
        assertEquals(written.stateHashSha256(), restored.metadata().stateHashSha256());
        assertEquals(Files.size(archivePath), restored.metadata().fileSizeBytes());
        assertTrue(written.ioTimeNs() >= 0L);
        assertTrue(restored.metadata().ioTimeNs() >= 0L);
        assertThrows(java.nio.file.FileAlreadyExistsException.class,
                () -> SnapshotArchive.writeNew(archivePath, source, 987654321L));
    }

    @Test
    void rejectsUnsupportedFormatTruncationUnknownMaterialsAndCorruptedHash() throws Exception {
        GridSnapshot source = new GridSnapshot(2, 2,
                new byte[]{MaterialId.AIR, MaterialId.SAND, MaterialId.WATER, MaterialId.WALL}, 2L);
        Path archive = tempDirectory.resolve("test.fssnap");
        SnapshotArchive.writeNew(archive, source, 5L);
        byte[] good = Files.readAllBytes(archive);

        byte[] wrongVersion = good.clone();
        wrongVersion[7] = 2;
        Path versionPath = tempDirectory.resolve("version.fssnap");
        Files.write(versionPath, wrongVersion);
        assertThrows(IOException.class, () -> SnapshotArchive.read(versionPath));

        Path truncated = tempDirectory.resolve("truncated.fssnap");
        Files.write(truncated, java.util.Arrays.copyOf(good, good.length - 1));
        assertThrows(IOException.class, () -> SnapshotArchive.read(truncated));

        byte[] badHash = good.clone();
        badHash[40] ^= 0x01;
        Path hashPath = tempDirectory.resolve("hash.fssnap");
        Files.write(hashPath, badHash);
        assertThrows(IOException.class, () -> SnapshotArchive.read(hashPath));

        GridSnapshot unknownMaterial = new GridSnapshot(1, 1, new byte[]{99}, 0L);
        assertThrows(IOException.class,
                () -> SnapshotArchive.writeNew(tempDirectory.resolve("unknown.fssnap"), unknownMaterial, 1L));
    }
}
