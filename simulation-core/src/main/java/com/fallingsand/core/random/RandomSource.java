package com.fallingsand.core.random;

/**
 * Deterministic, stateless randomness source keyed by simulation context rather than call order.
 */
public interface RandomSource {

    /**
     * Generates a deterministic 64-bit value for a single cell event.
     */
    long nextLong(long seed, long tick, int cellIndex, RandomEventType eventType);

    /**
     * Generates a deterministic boolean for a single cell event.
     */
    default boolean nextBoolean(long seed, long tick, int cellIndex, RandomEventType eventType) {
        return (nextLong(seed, tick, cellIndex, eventType) & 1L) == 0L;
    }

    /**
     * Generates a deterministic integer in [0, bound) for a single cell event.
     */
    default int nextInt(long seed, long tick, int cellIndex, RandomEventType eventType, int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive: " + bound);
        }
        long r = nextLong(seed, tick, cellIndex, eventType) >>> 1;
        return (int) (r % bound);
    }

    /**
     * Generates a deterministic conflict-resolution priority for a candidate move.
     */
    long conflictPriority(long seed, long tick, int sourceIndex, int destIndex);
}
