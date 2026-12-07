package com.fallingsand.core.snapshot;

import com.fallingsand.core.grid.SimulationGrid;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

/**
 * Computes deterministic hashes over grid states and snapshots.
 * Intentionally separated from {@link GridSnapshot} and excluded from benchmark timing regions.
 */
public final class StateHasher {

    private static final long FNV_OFFSET_BASIS = 0xCBF29CE484222325L;
    private static final long FNV_PRIME = 0x100000001B3L;

    private StateHasher() {
    }

    /**
     * Computes a fast 64-bit FNV-1a hash of the current grid dimensions and cells.
     */
    public static long hash64(SimulationGrid grid) {
        Objects.requireNonNull(grid, "grid must not be null");
        long h = FNV_OFFSET_BASIS;
        h = mixInt(h, grid.getWidth());
        h = mixInt(h, grid.getHeight());
        int size = grid.size();
        for (int i = 0; i < size; i++) {
            h ^= (grid.getCellUnchecked(i) & 0xFFL);
            h *= FNV_PRIME;
        }
        return h;
    }

    /**
     * Computes a fast 64-bit FNV-1a hash of an immutable snapshot.
     */
    public static long hash64(GridSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        byte[] cells = snapshot.toByteArray();
        long h = FNV_OFFSET_BASIS;
        h = mixInt(h, snapshot.getWidth());
        h = mixInt(h, snapshot.getHeight());
        for (byte b : cells) {
            h ^= (b & 0xFFL);
            h *= FNV_PRIME;
        }
        return h;
    }

    /**
     * Computes a SHA-256 hex digest of an immutable snapshot for exact benchmark auditability.
     */
    public static String sha256(GridSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateInt(digest, snapshot.getWidth());
            updateInt(digest, snapshot.getHeight());
            digest.update(snapshot.toByteArray());
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >>> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private static long mixInt(long h, int value) {
        for (int shift = 0; shift < 32; shift += 8) {
            h ^= ((value >>> shift) & 0xFFL);
            h *= FNV_PRIME;
        }
        return h;
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }
}
