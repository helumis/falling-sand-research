package com.fallingsand.core.strategy;

import com.fallingsand.core.engine.DiagnosticCollector;
import com.fallingsand.core.engine.SparseIntentBuffer;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.material.MaterialRules;
import com.fallingsand.core.random.RandomSource;

import java.util.Arrays;

/**
 * Two-level Chunk + Dirty Cell update strategy using pre-allocated flat primitive arrays.
 * <p>
 * Level 1 tracks only currently active chunks ({@code activeChunks[]}, {@code nextActiveChunks[]}).
 * Level 2 tracks only active cells belonging to each chunk inside contiguous flat slices
 * ({@code activeCellsByChunk[]}, {@code nextCellsByChunk[]}) indexed by {@code chunkOffsets[]}.
 * Neither all chunks nor all cells inside an active chunk are scanned on a tick.
 */
public final class ChunkDirtyUpdateStrategy implements UpdateStrategy {

    public static final int DEFAULT_CHUNK_SIZE = 32;

    private final int chunkSize;
    private final int chunkShift;
    private final boolean powerOfTwoChunkSize;

    private int gridWidth;
    private int gridHeight;
    private int cellCapacity;

    private int chunkCols;
    private int chunkRows;
    private int totalChunks;
    private int chunkCapacity;
    private int[] chunkOffsets;

    // Buffer A (current tick)
    private int[] activeCellsByChunk;
    private int[] activeCountByChunk;
    private boolean[] inActiveCell;
    private int[] activeChunks;
    private boolean[] inActiveChunk;
    private int activeChunkCount;

    // Buffer B (next tick)
    private int[] nextCellsByChunk;
    private int[] nextCountByChunk;
    private boolean[] inNextActiveCell;
    private int[] nextActiveChunks;
    private boolean[] inNextActiveChunk;
    private int nextActiveChunkCount;

    private SparseIntentBuffer intentBuffer;
    private DiagnosticCollector diagnosticCollector;
    private int arrayExpansionCount;

    // Per-step / callback working state (no per-tick allocations)
    private SimulationGrid currentGrid;
    private MaterialRegistry activeRegistryForStep;
    private int tickWakeupCalls;
    private int tickDeduplicatedCellAdditions;
    private int tickDeduplicatedChunkAdditions;

    private final MaterialRules.CellIndexConsumer nextActiveWakeupConsumer = this::enqueueNextActiveIfMovable;
    private final MaterialRules.CellIndexConsumer activeWakeupConsumer = this::enqueueActiveIfMovable;
    private final SparseIntentBuffer.ConflictLoserListener conflictLoserListener = this::enqueueNextActiveByIndex;
    private final SparseIntentBuffer.MoveListener moveListener = this::onCellMoved;

    public ChunkDirtyUpdateStrategy() {
        this(DEFAULT_CHUNK_SIZE);
    }

    public ChunkDirtyUpdateStrategy(int chunkSize) {
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("chunkSize must be positive: " + chunkSize);
        }
        this.chunkSize = chunkSize;
        this.powerOfTwoChunkSize = (chunkSize & (chunkSize - 1)) == 0;
        this.chunkShift = powerOfTwoChunkSize ? Integer.numberOfTrailingZeros(chunkSize) : -1;
    }

    public int getChunkSize() {
        return chunkSize;
    }

    public int getChunkCols() {
        return chunkCols;
    }

    public int getChunkRows() {
        return chunkRows;
    }

    public int getTotalChunks() {
        return totalChunks;
    }

    @Override
    public String name() {
        return "ChunkDirty(" + chunkSize + ")";
    }

    @Override
    public StrategyType type() {
        return StrategyType.CHUNK_DIRTY;
    }

    @Override
    public void initialize(SimulationGrid grid) {
        int w = grid.getWidth();
        int h = grid.getHeight();
        int size = grid.size();
        int cols = (w + chunkSize - 1) / chunkSize;
        int rows = (h + chunkSize - 1) / chunkSize;
        int chunks = cols * rows;

        clearTrackingArrays();
        ensureCellCapacity(size);
        ensureChunkCapacity(chunks);

        this.gridWidth = w;
        this.gridHeight = h;
        this.chunkCols = cols;
        this.chunkRows = rows;
        this.totalChunks = chunks;

        int offset = 0;
        int chunkId = 0;
        for (int cy = 0; cy < rows; cy++) {
            int chunkH = Math.min(chunkSize, h - cy * chunkSize);
            for (int cx = 0; cx < cols; cx++) {
                int chunkW = Math.min(chunkSize, w - cx * chunkSize);
                chunkOffsets[chunkId++] = offset;
                offset += chunkW * chunkH;
            }
        }

        if (intentBuffer == null) {
            intentBuffer = new SparseIntentBuffer(size);
        } else {
            intentBuffer.ensureCapacity(size);
        }

        int index = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                byte mat = grid.getCellUnchecked(index);
                if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
                    enqueueActive(index, x, y);
                }
                index++;
            }
        }
    }

    @Override
    public void setDiagnosticCollector(DiagnosticCollector collector) {
        diagnosticCollector = collector;
    }

    @Override
    public void onCellMutated(SimulationGrid grid, int index, MaterialRegistry registry) {
        if (intentBuffer == null
                || gridWidth != grid.getWidth()
                || gridHeight != grid.getHeight()) {
            initialize(grid);
            return;
        }
        this.currentGrid = grid;
        int y = index / gridWidth;
        int x = index - y * gridWidth;

        enqueueActiveIfMovable(index);
        MaterialRules.forEachDependentOnVacatedCell(grid, x, y, registry, activeWakeupConsumer);
    }

    @Override
    public void step(
            SimulationGrid grid,
            long tick,
            long seed,
            RandomSource random,
            MaterialRegistry registry,
            TickMetrics metrics
    ) {
        int expansionCountBefore = getArrayExpansionCount();
        if (intentBuffer == null
                || gridWidth != grid.getWidth()
                || gridHeight != grid.getHeight()) {
            initialize(grid);
        }

        int width = gridWidth;
        this.currentGrid = grid;
        this.tickWakeupCalls = 0;
        this.tickDeduplicatedCellAdditions = 0;
        this.tickDeduplicatedChunkAdditions = 0;

        int processedChunks = activeChunkCount;
        int activeChunksWithMovables = 0;
        int candidateCells = 0;
        int activeMovableCells = 0;

        // 1. Iterate only Active Chunks and only Active Cells within those chunks
        for (int ci = 0; ci < processedChunks; ci++) {
            int chunkId = activeChunks[ci];
            if (diagnosticCollector != null) diagnosticCollector.onProcessedChunk(chunkId);
            inActiveChunk[chunkId] = false;

            int count = activeCountByChunk[chunkId];
            activeCountByChunk[chunkId] = 0;
            candidateCells += count;

            int start = chunkOffsets[chunkId];
            int end = start + count;
            boolean chunkHadMovable = false;

            for (int p = start; p < end; p++) {
                int index = activeCellsByChunk[p];
                if (diagnosticCollector != null) diagnosticCollector.onCandidateCell(index);
                inActiveCell[index] = false;

                byte mat = grid.getCellUnchecked(index);
                if (mat == MaterialId.AIR || mat == MaterialId.WALL) {
                    continue;
                }
                chunkHadMovable = true;
                activeMovableCells++;
                if (diagnosticCollector != null) diagnosticCollector.onActiveCell(index);

                int y = index / width;
                int x = index - y * width;

                int target = MaterialRules.computeTargetIndex(
                        grid, x, y, index, mat, tick, seed, random, registry);
                if (target != index) {
                    long priority = random.conflictPriority(seed, tick, index, target);
                    intentBuffer.propose(index, target, priority, conflictLoserListener);
                } else if (MaterialRules.hasPotentialMove(grid, x, y, index, mat, registry)) {
                    enqueueNextActive(index, x, y);
                }
            }

            if (chunkHadMovable) {
                activeChunksWithMovables++;
                if (diagnosticCollector != null) diagnosticCollector.onActiveChunk(chunkId);
            }
        }

        // 2. Resolve Conflicts, Apply State Changes & Wake-up across chunk boundaries
        this.activeRegistryForStep = registry;
        int changedCells = intentBuffer.applyAndReset(grid, moveListener);
        this.activeRegistryForStep = null;

        // 3. Swap Double Buffers in O(1)
        int[] tmpCells = activeCellsByChunk;
        activeCellsByChunk = nextCellsByChunk;
        nextCellsByChunk = tmpCells;

        int[] tmpCounts = activeCountByChunk;
        activeCountByChunk = nextCountByChunk;
        nextCountByChunk = tmpCounts;

        boolean[] tmpInCell = inActiveCell;
        inActiveCell = inNextActiveCell;
        inNextActiveCell = tmpInCell;

        int[] tmpChunks = activeChunks;
        activeChunks = nextActiveChunks;
        nextActiveChunks = tmpChunks;

        boolean[] tmpInChunk = inActiveChunk;
        inActiveChunk = inNextActiveChunk;
        inNextActiveChunk = tmpInChunk;

        activeChunkCount = nextActiveChunkCount;
        nextActiveChunkCount = 0;

        // 4. Update Metrics
        metrics.setCandidateCells(candidateCells);
        metrics.setActiveCells(activeMovableCells);
        metrics.setNextActiveCells(countTotalActiveCells());
        metrics.setSuccessfulMoves(changedCells);
        metrics.setChangedGridCells(Math.multiplyExact(changedCells, 2));
        metrics.setWakeupCalls(tickWakeupCalls);
        metrics.setDeduplicatedAdditions(tickDeduplicatedCellAdditions);
        metrics.setDeduplicatedChunkAdditions(tickDeduplicatedChunkAdditions);
        int expansionCount = getArrayExpansionCount();
        metrics.setBufferExpansionsThisTick(expansionCount - expansionCountBefore);
        metrics.setBufferExpansionsCumulative(expansionCount);
        metrics.setProcessedChunks(processedChunks);
        metrics.setActiveChunks(activeChunksWithMovables);
        metrics.setNextActiveChunks(activeChunkCount);
    }

    private void onCellMoved(int sourceIndex, int destIndex) {
        if (diagnosticCollector != null) diagnosticCollector.onMove(sourceIndex, destIndex);
        enqueueNextActiveIfMovable(destIndex);

        int sy = sourceIndex / gridWidth;
        int sx = sourceIndex - sy * gridWidth;
        MaterialRules.forEachDependentOnVacatedCell(
                currentGrid, sx, sy, activeRegistryForStep, nextActiveWakeupConsumer);
    }

    private int chunkIdFor(int x, int y) {
        int cx = powerOfTwoChunkSize ? (x >> chunkShift) : (x / chunkSize);
        int cy = powerOfTwoChunkSize ? (y >> chunkShift) : (y / chunkSize);
        return cy * chunkCols + cx;
    }

    private void enqueueActive(int index, int x, int y) {
        if (!inActiveCell[index]) {
            inActiveCell[index] = true;
            int chunkId = chunkIdFor(x, y);
            int writePos = chunkOffsets[chunkId] + activeCountByChunk[chunkId];
            activeCellsByChunk[writePos] = index;
            activeCountByChunk[chunkId]++;
            if (!inActiveChunk[chunkId]) {
                inActiveChunk[chunkId] = true;
                activeChunks[activeChunkCount++] = chunkId;
            } else {
                tickDeduplicatedChunkAdditions++;
            }
        } else {
            tickDeduplicatedCellAdditions++;
        }
    }

    private void enqueueActiveIfMovable(int index) {
        tickWakeupCalls++;
        byte mat = currentGrid.getCellUnchecked(index);
        if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
            int y = index / gridWidth;
            int x = index - y * gridWidth;
            enqueueActive(index, x, y);
        }
    }

    private void enqueueNextActiveByIndex(int index) {
        int y = index / gridWidth;
        int x = index - y * gridWidth;
        enqueueNextActive(index, x, y);
    }

    private void enqueueNextActive(int index, int x, int y) {
        if (!inNextActiveCell[index]) {
            inNextActiveCell[index] = true;
            int chunkId = chunkIdFor(x, y);
            int writePos = chunkOffsets[chunkId] + nextCountByChunk[chunkId];
            nextCellsByChunk[writePos] = index;
            nextCountByChunk[chunkId]++;
            if (diagnosticCollector != null) diagnosticCollector.onWakeupCell(index);
            if (!inNextActiveChunk[chunkId]) {
                inNextActiveChunk[chunkId] = true;
                nextActiveChunks[nextActiveChunkCount++] = chunkId;
            } else {
                tickDeduplicatedChunkAdditions++;
            }
        } else {
            tickDeduplicatedCellAdditions++;
        }
    }

    private void enqueueNextActiveIfMovable(int index) {
        tickWakeupCalls++;
        byte mat = currentGrid.getCellUnchecked(index);
        if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
            int y = index / gridWidth;
            int x = index - y * gridWidth;
            enqueueNextActive(index, x, y);
        }
    }

    private void ensureCellCapacity(int requiredCells) {
        if (cellCapacity >= requiredCells) {
            return;
        }
        if (cellCapacity > 0) {
            arrayExpansionCount++;
        }
        this.cellCapacity = requiredCells;
        this.activeCellsByChunk = new int[requiredCells];
        this.inActiveCell = new boolean[requiredCells];
        this.nextCellsByChunk = new int[requiredCells];
        this.inNextActiveCell = new boolean[requiredCells];
    }

    private void ensureChunkCapacity(int requiredChunks) {
        if (chunkCapacity >= requiredChunks) {
            return;
        }
        if (chunkCapacity > 0) {
            arrayExpansionCount++;
        }
        this.chunkCapacity = requiredChunks;
        this.chunkOffsets = new int[requiredChunks];
        this.activeCountByChunk = new int[requiredChunks];
        this.activeChunks = new int[requiredChunks];
        this.inActiveChunk = new boolean[requiredChunks];
        this.nextCountByChunk = new int[requiredChunks];
        this.nextActiveChunks = new int[requiredChunks];
        this.inNextActiveChunk = new boolean[requiredChunks];
    }

    private void clearTrackingArrays() {
        for (int ci = 0; ci < activeChunkCount; ci++) {
            int chunkId = activeChunks[ci];
            int count = activeCountByChunk[chunkId];
            int start = chunkOffsets[chunkId];
            for (int p = start; p < start + count; p++) {
                inActiveCell[activeCellsByChunk[p]] = false;
            }
            activeCountByChunk[chunkId] = 0;
            inActiveChunk[chunkId] = false;
        }
        activeChunkCount = 0;

        for (int ci = 0; ci < nextActiveChunkCount; ci++) {
            int chunkId = nextActiveChunks[ci];
            int count = nextCountByChunk[chunkId];
            int start = chunkOffsets[chunkId];
            for (int p = start; p < start + count; p++) {
                inNextActiveCell[nextCellsByChunk[p]] = false;
            }
            nextCountByChunk[chunkId] = 0;
            inNextActiveChunk[chunkId] = false;
        }
        nextActiveChunkCount = 0;
    }

    private int countTotalActiveCells() {
        int total = 0;
        for (int i = 0; i < activeChunkCount; i++) {
            total += activeCountByChunk[activeChunks[i]];
        }
        return total;
    }

    public int getActiveChunkCount() {
        return activeChunkCount;
    }

    public int getTotalActiveCellCount() {
        return countTotalActiveCells();
    }

    public int[] copyActiveChunks() {
        return Arrays.copyOf(activeChunks, activeChunkCount);
    }

    public int[] copyActiveCells() {
        int total = countTotalActiveCells();
        int[] result = new int[total];
        int out = 0;
        for (int ci = 0; ci < activeChunkCount; ci++) {
            int chunkId = activeChunks[ci];
            int count = activeCountByChunk[chunkId];
            int start = chunkOffsets[chunkId];
            System.arraycopy(activeCellsByChunk, start, result, out, count);
            out += count;
        }
        return result;
    }

    public int getArrayExpansionCount() {
        return arrayExpansionCount + (intentBuffer != null ? intentBuffer.getExpansionCount() : 0);
    }

    /**
     * Estimates primitive array memory footprint (bytes) allocated for chunk + cell tracking
     * plus {@link SparseIntentBuffer}. Excludes JVM object headers.
     */
    public long estimateTrackingMemoryBytes() {
        long cellBytes = 10L * cellCapacity; // 2x int[] (8B) + 2x boolean[] (2B)
        long chunkBytes = 22L * chunkCapacity; // 5x int[] (20B) + 2x boolean[] (2B)
        long intentBytes = intentBuffer != null ? 21L * intentBuffer.getCapacity() : 0L;
        return cellBytes + chunkBytes + intentBytes;
    }
}
