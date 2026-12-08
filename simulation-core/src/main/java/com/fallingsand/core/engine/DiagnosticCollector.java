package com.fallingsand.core.engine;

/** Optional zero-simulation-semantics observer for strategy diagnostic coordinates. */
public interface DiagnosticCollector {
    default void beginTick(long tickIndex) {}

    void onCandidateCell(int index);
    void onActiveCell(int index);
    default void onWakeupCell(int index) {}
    default void onMove(int sourceIndex, int destinationIndex) {}
    default void onProcessedChunk(int chunkId) {}
    default void onActiveChunk(int chunkId) {}

    default void endTick() {}
}
