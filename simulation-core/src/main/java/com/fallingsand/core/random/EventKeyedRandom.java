package com.fallingsand.core.random;

/**
 * Stateless SplitMix64-based event-keyed PRNG.
 * Output depends strictly on (seed, tick, cellIndex, eventType) or (seed, tick, sourceIndex, destIndex),
 * ensuring traversal order across update strategies never alters generated random values.
 */
public final class EventKeyedRandom implements RandomSource {

    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    @Override
    public long nextLong(long seed, long tick, int cellIndex, RandomEventType eventType) {
        long h = seed;
        h = mix64(h ^ (tick * 0xBF58476D1CE4E5B9L));
        h = mix64(h ^ (((long) cellIndex) * 0x94D049BB133111EBL));
        h = mix64(h ^ (((long) eventType.ordinal()) + 1L) * GOLDEN_GAMMA);
        return h;
    }

    @Override
    public long conflictPriority(long seed, long tick, int sourceIndex, int destIndex) {
        long h = seed;
        h = mix64(h ^ (tick * 0xBF58476D1CE4E5B9L));
        long packedIndices = (((long) sourceIndex) << 32) | (destIndex & 0xFFFFFFFFL);
        h = mix64(h ^ packedIndices);
        h = mix64(h ^ (((long) RandomEventType.CONFLICT_PRIORITY.ordinal()) + 1L) * GOLDEN_GAMMA);
        return h;
    }

    /**
     * Standard SplitMix64 finalizer avalanche function.
     */
    public static long mix64(long z) {
        z += GOLDEN_GAMMA;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
