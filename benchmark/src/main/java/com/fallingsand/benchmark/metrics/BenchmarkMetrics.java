package com.fallingsand.benchmark.metrics;

import com.fallingsand.core.engine.TickMetrics;

/** Preallocated primitive per-tick metrics buffer; copying occurs after the engine's tick timer ends. */
public final class BenchmarkMetrics {
    private final long[] tickTimeNs;
    private final int[] candidateCells;
    private final int[] evaluatedMovableCells;
    private final int[] successfulMoves;
    private final int[] changedGridCells;
    private final int[] activeChunks;
    private final int[] processedChunks;
    private final int[] wakeupCalls;
    private final int[] deduplicatedAdditions;
    private final int[] deduplicatedChunkAdditions;
    private final int[] bufferExpansionsThisTick;
    private final int[] bufferExpansionsCumulative;

    public BenchmarkMetrics(int tickCapacity) {
        if (tickCapacity < 0) {
            throw new IllegalArgumentException("tickCapacity must be >= 0");
        }
        tickTimeNs = new long[tickCapacity];
        candidateCells = new int[tickCapacity];
        evaluatedMovableCells = new int[tickCapacity];
        successfulMoves = new int[tickCapacity];
        changedGridCells = new int[tickCapacity];
        activeChunks = new int[tickCapacity];
        processedChunks = new int[tickCapacity];
        wakeupCalls = new int[tickCapacity];
        deduplicatedAdditions = new int[tickCapacity];
        deduplicatedChunkAdditions = new int[tickCapacity];
        bufferExpansionsThisTick = new int[tickCapacity];
        bufferExpansionsCumulative = new int[tickCapacity];
    }

    public void record(int index, TickMetrics metrics, boolean chunkStrategy) {
        if (index < 0 || index >= tickTimeNs.length) {
            throw new IndexOutOfBoundsException("Tick metric index out of range: " + index);
        }
        tickTimeNs[index] = metrics.getTickTimeNs();
        candidateCells[index] = metrics.getCandidateCells();
        evaluatedMovableCells[index] = metrics.getEvaluatedMovableCells();
        successfulMoves[index] = metrics.getSuccessfulMoves();
        changedGridCells[index] = metrics.getChangedGridCells();
        activeChunks[index] = chunkStrategy ? metrics.getActiveChunks() : -1;
        processedChunks[index] = chunkStrategy ? metrics.getProcessedChunks() : -1;
        wakeupCalls[index] = metrics.getWakeupCalls();
        deduplicatedAdditions[index] = metrics.getDeduplicatedCellAdditions();
        deduplicatedChunkAdditions[index] = chunkStrategy ? metrics.getDeduplicatedChunkAdditions() : -1;
        bufferExpansionsThisTick[index] = metrics.getBufferExpansionsThisTick();
        bufferExpansionsCumulative[index] = metrics.getBufferExpansionsCumulative();
    }

    public int size() { return tickTimeNs.length; }
    public long tickTimeNs(int i) { return tickTimeNs[i]; }
    public int candidateCells(int i) { return candidateCells[i]; }
    public int evaluatedMovableCells(int i) { return evaluatedMovableCells[i]; }
    public int activeCells(int i) { return evaluatedMovableCells(i); }
    public int successfulMoves(int i) { return successfulMoves[i]; }
    public int changedGridCells(int i) { return changedGridCells[i]; }
    public int changedCells(int i) { return successfulMoves(i); }
    public int activeChunks(int i) { return activeChunks[i]; }
    public int processedChunks(int i) { return processedChunks[i]; }
    public int wakeupCalls(int i) { return wakeupCalls[i]; }
    public int deduplicatedAdditions(int i) { return deduplicatedAdditions[i]; }
    public int deduplicatedChunkAdditions(int i) { return deduplicatedChunkAdditions[i]; }
    public int bufferExpansionsThisTick(int i) { return bufferExpansionsThisTick[i]; }
    public int bufferExpansionsCumulative(int i) { return bufferExpansionsCumulative[i]; }
    public int bufferExpansionCount(int i) { return bufferExpansionsCumulative(i); }

    public long totalTickTimeNs() {
        long total = 0L;
        for (long value : tickTimeNs) {
            total = Math.addExact(total, value);
        }
        return total;
    }
}
