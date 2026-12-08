package com.fallingsand.core.engine;

import java.util.Arrays;

/** Reusable primitive diagnostic recorder. Disabled by default at Engine level. */
public final class PrimitiveDiagnosticCollector implements DiagnosticCollector {
    private int[] candidateCells;
    private int candidateCount;
    private int[] activeCells;
    private int activeCount;
    private int[] wakeupCells;
    private int wakeupCount;
    private int[] moveSources;
    private int[] moveDestinations;
    private int moveCount;
    private int[] processedChunks;
    private int processedChunkCount;
    private int[] activeChunks;
    private int activeChunkCount;

    private long tickIndex;

    public PrimitiveDiagnosticCollector(int gridCapacity) {
        candidateCells = new int[gridCapacity];
        activeCells = new int[gridCapacity];
        wakeupCells = new int[gridCapacity];
        moveSources = new int[gridCapacity];
        moveDestinations = new int[gridCapacity];
        processedChunks = new int[256];
        activeChunks = new int[256];
    }

    @Override
    public void beginTick(long tickIndex) {
        candidateCount = 0;
        activeCount = 0;
        wakeupCount = 0;
        moveCount = 0;
        processedChunkCount = 0;
        activeChunkCount = 0;
        this.tickIndex = tickIndex;
    }

    @Override
    public void onCandidateCell(int index) {
        candidateCells = ensure(candidateCells, candidateCount + 1);
        candidateCells[candidateCount++] = index;
    }

    @Override
    public void onActiveCell(int index) {
        activeCells = ensure(activeCells, activeCount + 1);
        activeCells[activeCount++] = index;
    }

    @Override
    public void onWakeupCell(int index) {
        wakeupCells = ensure(wakeupCells, wakeupCount + 1);
        wakeupCells[wakeupCount++] = index;
    }

    @Override
    public void onMove(int sourceIndex, int destinationIndex) {
        moveSources = ensure(moveSources, moveCount + 1);
        moveDestinations = ensure(moveDestinations, moveCount + 1);
        moveSources[moveCount] = sourceIndex;
        moveDestinations[moveCount] = destinationIndex;
        moveCount++;
    }

    @Override
    public void onProcessedChunk(int chunkId) {
        processedChunks = ensure(processedChunks, processedChunkCount + 1);
        processedChunks[processedChunkCount++] = chunkId;
    }

    @Override
    public void onActiveChunk(int chunkId) {
        activeChunks = ensure(activeChunks, activeChunkCount + 1);
        activeChunks[activeChunkCount++] = chunkId;
    }

    public DiagnosticSnapshot snapshot() {
        return new DiagnosticSnapshot(
                tickIndex,
                Arrays.copyOf(candidateCells, candidateCount),
                Arrays.copyOf(activeCells, activeCount),
                Arrays.copyOf(wakeupCells, wakeupCount),
                Arrays.copyOf(moveSources, moveCount),
                Arrays.copyOf(moveDestinations, moveCount),
                Arrays.copyOf(processedChunks, processedChunkCount),
                Arrays.copyOf(activeChunks, activeChunkCount)
        );
    }

    private static int[] ensure(int[] values, int required) {
        if (values.length >= required) return values;
        int grown = Math.max(required, values.length * 2);
        return Arrays.copyOf(values, grown);
    }

    public record DiagnosticSnapshot(
            long tickIndex,
            int[] candidateCells,
            int[] activeCells,
            int[] wakeupCells,
            int[] moveSources,
            int[] moveDestinations,
            int[] processedChunks,
            int[] activeChunks
    ) {
    }
}
