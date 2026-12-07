package com.fallingsand.core.material;

/**
 * Primitive byte identifiers for supported simulation materials.
 * Using byte IDs enables compact contiguous storage in {@code byte[]} grids.
 */
public final class MaterialId {

    public static final byte AIR = 0;
    public static final byte WALL = 1;
    public static final byte SAND = 2;
    public static final byte WATER = 3;

    /** Number of built-in materials in Phase 1. */
    public static final int BUILTIN_COUNT = 4;

    private MaterialId() {
    }

    /**
     * Checks whether the given byte ID corresponds to a built-in material.
     */
    public static boolean isBuiltin(byte id) {
        int unsigned = id & 0xFF;
        return unsigned < BUILTIN_COUNT;
    }
}
