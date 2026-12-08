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
 * Dirty Cell update strategy using double-buffered primitive active lists and O(1) boolean membership
 * arrays to evaluate only potentially active cells while maintaining bit-for-bit tick equivalence
 * with {@link FullGridUpdateStrategy}.
 */
public final class DirtyCellUpdateStrategy implements UpdateStrategy {

    private int capacity;
    private int[] activeCells;
    private boolean[] inActive;
    private int activeCount;

    private int[] nextActiveCells;
    private boolean[] inNextActive;
    private int nextActiveCount;

    private SparseIntentBuffer intentBuffer;
    private DiagnosticCollector diagnosticCollector;
    private int arrayExpansionCount;

    // Reusable per-step state for the zero-allocation wake-up callbacks
    private SimulationGrid currentGrid;
    private int currentGridWidth;
    private int currentGridHeight;
    private int tickWakeupCalls;
    private int tickDeduplicatedAdditions;

    private final MaterialRules.CellIndexConsumer nextActiveWakeupConsumer = this::enqueueNextActiveIfMovable;
    private final MaterialRules.CellIndexConsumer activeWakeupConsumer = this::enqueueActiveIfMovable;
    private final SparseIntentBuffer.ConflictLoserListener conflictLoserListener = this::enqueueNextActive;
    private final SparseIntentBuffer.MoveListener moveListener = this::onCellMoved;

    @Override
    public String name() {
        return "DirtyCell";
    }

    @Override
    public StrategyType type() {
        return StrategyType.DIRTY_CELL;
    }

    @Override
    public void initialize(SimulationGrid grid) {
        int size = grid.size();
        ensureCapacity(size, false);
        clearTrackingArrays();

        if (intentBuffer == null) {
            intentBuffer = new SparseIntentBuffer(size);
        } else {
            intentBuffer.ensureCapacity(size);
        }

        int width = grid.getWidth();
        int height = grid.getHeight();
        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                byte mat = grid.getCellUnchecked(index);
                if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
                    enqueueActive(index);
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
        int size = grid.size();
        if (capacity < size) {
            initialize(grid);
            return;
        }
        this.currentGrid = grid;
        this.currentGridWidth = grid.getWidth();
        this.currentGridHeight = grid.getHeight();

        int y = index / currentGridWidth;
        int x = index - y * currentGridWidth;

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
        int size = grid.size();
        if (intentBuffer == null || capacity < size) {
            initialize(grid);
        }

        int width = grid.getWidth();
        int height = grid.getHeight();
        this.currentGrid = grid;
        this.currentGridWidth = width;
        this.currentGridHeight = height;
        this.tickWakeupCalls = 0;
        this.tickDeduplicatedAdditions = 0;

        int candidateCells = activeCount;
        int activeMovableCells = 0;

        // 1. Read Current State & Generate Movement Intents (strictly from activeCells)
        for (int i = 0; i < candidateCells; i++) {
            int index = activeCells[i];
            if (diagnosticCollector != null) diagnosticCollector.onCandidateCell(index);
            inActive[index] = false;

            byte mat = grid.getCellUnchecked(index);
            if (mat == MaterialId.AIR || mat == MaterialId.WALL) {
                continue;
            }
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
                // Cell has a potential valid move even though it did not move this tick; do not sleep.
                enqueueNextActive(index);
            }
        }

        // 2. Resolve Conflicts & Apply State Changes, then Wake-up affected neighbors
        this.activeRegistryForStep = registry;
        int changedCells = intentBuffer.applyAndReset(grid, moveListener);
        this.activeRegistryForStep = null;

        // 3. Swap Active / Next Active buffers in O(1)
        int[] tmpCells = activeCells;
        activeCells = nextActiveCells;
        nextActiveCells = tmpCells;

        boolean[] tmpFlags = inActive;
        inActive = inNextActive;
        inNextActive = tmpFlags;

        activeCount = nextActiveCount;
        nextActiveCount = 0;

        // 4. Update Metrics
        metrics.setCandidateCells(candidateCells);
        metrics.setActiveCells(activeMovableCells);
        metrics.setNextActiveCells(activeCount);
        metrics.setSuccessfulMoves(changedCells);
        metrics.setChangedGridCells(Math.multiplyExact(changedCells, 2));
        metrics.setWakeupCalls(tickWakeupCalls);
        metrics.setDeduplicatedAdditions(tickDeduplicatedAdditions);
        int expansionCount = getArrayExpansionCount();
        metrics.setBufferExpansionsThisTick(expansionCount - expansionCountBefore);
        metrics.setBufferExpansionsCumulative(expansionCount);
        metrics.setActiveChunks(0);
        metrics.setProcessedChunks(0);
    }

    private MaterialRegistry activeRegistryForStep;

    private void onCellMoved(int sourceIndex, int destIndex) {
        if (diagnosticCollector != null) diagnosticCollector.onMove(sourceIndex, destIndex);
        // Destination now contains the moved SAND or WATER cell and must remain active.
        enqueueNextActiveIfMovable(destIndex);

        int sy = sourceIndex / currentGridWidth;
        int sx = sourceIndex - sy * currentGridWidth;
        MaterialRules.forEachDependentOnVacatedCell(
                currentGrid, sx, sy, activeRegistryForStep, nextActiveWakeupConsumer);
    }

    private void enqueueActive(int index) {
        if (!inActive[index]) {
            inActive[index] = true;
            activeCells[activeCount++] = index;
        } else {
            tickDeduplicatedAdditions++;
        }
    }

    private void enqueueActiveIfMovable(int index) {
        tickWakeupCalls++;
        byte mat = currentGrid.getCellUnchecked(index);
        if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
            enqueueActive(index);
        }
    }

    private void enqueueNextActive(int index) {
        if (!inNextActive[index]) {
            inNextActive[index] = true;
            nextActiveCells[nextActiveCount++] = index;
            if (diagnosticCollector != null) diagnosticCollector.onWakeupCell(index);
        } else {
            tickDeduplicatedAdditions++;
        }
    }

    private void enqueueNextActiveIfMovable(int index) {
        tickWakeupCalls++;
        byte mat = currentGrid.getCellUnchecked(index);
        if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
            enqueueNextActive(index);
        }
    }

    private void ensureCapacity(int requiredCapacity, boolean preserve) {
        if (capacity >= requiredCapacity) {
            return;
        }
        if (capacity == 0 || !preserve) {
            boolean replacingAllocatedArrays = capacity > 0;
            this.capacity = requiredCapacity;
            this.activeCells = new int[requiredCapacity];
            this.inActive = new boolean[requiredCapacity];
            this.nextActiveCells = new int[requiredCapacity];
            this.inNextActive = new boolean[requiredCapacity];
            this.activeCount = 0;
            this.nextActiveCount = 0;
            if (replacingAllocatedArrays) {
                this.arrayExpansionCount++;
            }
        } else {
            this.activeCells = Arrays.copyOf(this.activeCells, requiredCapacity);
            this.inActive = Arrays.copyOf(this.inActive, requiredCapacity);
            this.nextActiveCells = Arrays.copyOf(this.nextActiveCells, requiredCapacity);
            this.inNextActive = Arrays.copyOf(this.inNextActive, requiredCapacity);
            this.capacity = requiredCapacity;
            this.arrayExpansionCount++;
        }
    }

    private void clearTrackingArrays() {
        for (int i = 0; i < activeCount; i++) {
            inActive[activeCells[i]] = false;
        }
        for (int i = 0; i < nextActiveCount; i++) {
            inNextActive[nextActiveCells[i]] = false;
        }
        activeCount = 0;
        nextActiveCount = 0;
    }

    public int getActiveCount() {
        return activeCount;
    }

    public int getNextActiveCount() {
        return nextActiveCount;
    }

    public int[] copyActiveCells() {
        return Arrays.copyOf(activeCells, activeCount);
    }

    public int getArrayExpansionCount() {
        return arrayExpansionCount + (intentBuffer != null ? intentBuffer.getExpansionCount() : 0);
    }
}
