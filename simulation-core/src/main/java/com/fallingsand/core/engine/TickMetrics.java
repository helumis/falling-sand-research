package com.fallingsand.core.engine;

/**
 * Reusable per-tick telemetry container updated in place to avoid per-tick heap allocations.
 */
public final class TickMetrics {

    private long tickIndex;
    private long tickTimeNs;
    private int candidateCells;
    private int activeCells;
    private int nextActiveCells;
    private int successfulMoves;
    private int changedGridCells;
    private int wakeupCalls;
    private int deduplicatedAdditions;
    private int deduplicatedChunkAdditions;
    private int bufferExpansionsThisTick;
    private int bufferExpansionsCumulative;
    private int activeChunks;
    private int processedChunks;
    private int nextActiveChunks;

    public void resetForTick(long tickIndex) {
        this.tickIndex = tickIndex;
        this.tickTimeNs = 0L;
        this.candidateCells = 0;
        this.activeCells = 0;
        this.nextActiveCells = 0;
        this.successfulMoves = 0;
        this.changedGridCells = 0;
        this.wakeupCalls = 0;
        this.deduplicatedAdditions = 0;
        this.deduplicatedChunkAdditions = 0;
        this.bufferExpansionsThisTick = 0;
        this.bufferExpansionsCumulative = 0;
        this.activeChunks = 0;
        this.processedChunks = 0;
        this.nextActiveChunks = 0;
    }

    public long getTickIndex() {
        return tickIndex;
    }

    public long getTickTimeNs() {
        return tickTimeNs;
    }

    public void setTickTimeNs(long tickTimeNs) {
        this.tickTimeNs = tickTimeNs;
    }

    public int getCandidateCells() {
        return candidateCells;
    }

    public void setCandidateCells(int candidateCells) {
        this.candidateCells = candidateCells;
    }

    public int getActiveCells() {
        return activeCells;
    }

    /** Number of movable material cells actually evaluated during this tick. */
    public int getEvaluatedMovableCells() {
        return activeCells;
    }

    public void setActiveCells(int activeCells) {
        this.activeCells = activeCells;
    }

    public int getNextActiveCells() {
        return nextActiveCells;
    }

    public void setNextActiveCells(int nextActiveCells) {
        this.nextActiveCells = nextActiveCells;
    }

    public int getChangedCells() {
        return successfulMoves;
    }

    public void setChangedCells(int changedCells) {
        this.successfulMoves = changedCells;
        this.changedGridCells = Math.multiplyExact(changedCells, 2);
    }

    public int getSuccessfulMoves() {
        return successfulMoves;
    }

    public void setSuccessfulMoves(int successfulMoves) {
        this.successfulMoves = successfulMoves;
    }

    public int getChangedGridCells() {
        return changedGridCells;
    }

    public void setChangedGridCells(int changedGridCells) {
        this.changedGridCells = changedGridCells;
    }

    public int getWakeupCalls() {
        return wakeupCalls;
    }

    public void setWakeupCalls(int wakeupCalls) {
        this.wakeupCalls = wakeupCalls;
    }

    public int getDeduplicatedAdditions() {
        return deduplicatedAdditions;
    }

    public int getDeduplicatedCellAdditions() {
        return deduplicatedAdditions;
    }

    public void setDeduplicatedAdditions(int deduplicatedAdditions) {
        this.deduplicatedAdditions = deduplicatedAdditions;
    }

    public int getDeduplicatedChunkAdditions() {
        return deduplicatedChunkAdditions;
    }

    public void setDeduplicatedChunkAdditions(int deduplicatedChunkAdditions) {
        this.deduplicatedChunkAdditions = deduplicatedChunkAdditions;
    }

    public int getBufferExpansionCount() {
        return bufferExpansionsCumulative;
    }

    public void setBufferExpansionCount(int bufferExpansionCount) {
        this.bufferExpansionsCumulative = bufferExpansionCount;
    }

    public int getBufferExpansionsThisTick() {
        return bufferExpansionsThisTick;
    }

    public void setBufferExpansionsThisTick(int expansions) {
        this.bufferExpansionsThisTick = expansions;
    }

    public int getBufferExpansionsCumulative() {
        return bufferExpansionsCumulative;
    }

    public void setBufferExpansionsCumulative(int expansions) {
        this.bufferExpansionsCumulative = expansions;
    }

    public int getActiveChunks() {
        return activeChunks;
    }

    public void setActiveChunks(int activeChunks) {
        this.activeChunks = activeChunks;
    }

    public int getProcessedChunks() {
        return processedChunks;
    }

    public void setProcessedChunks(int processedChunks) {
        this.processedChunks = processedChunks;
    }

    public int getNextActiveChunks() {
        return nextActiveChunks;
    }

    public void setNextActiveChunks(int nextActiveChunks) {
        this.nextActiveChunks = nextActiveChunks;
    }
}
