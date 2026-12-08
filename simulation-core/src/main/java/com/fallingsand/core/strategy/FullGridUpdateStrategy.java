package com.fallingsand.core.strategy;

import com.fallingsand.core.engine.DiagnosticCollector;
import com.fallingsand.core.engine.SparseIntentBuffer;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.material.MaterialRules;
import com.fallingsand.core.random.RandomSource;

/**
 * Baseline update strategy that scans every cell in the grid each tick.
 * Uses the shared synchronous Read-Intent-Resolve-Apply pipeline via {@link MaterialRules}
 * and {@link SparseIntentBuffer}.
 */
public final class FullGridUpdateStrategy implements UpdateStrategy {

    private SparseIntentBuffer intentBuffer;
    private DiagnosticCollector diagnosticCollector;
    private final SparseIntentBuffer.MoveListener moveListener = this::onDiagnosticMove;

    @Override
    public String name() {
        return "FullGrid";
    }

    @Override
    public StrategyType type() {
        return StrategyType.FULL_GRID;
    }

    @Override
    public void initialize(SimulationGrid grid) {
        int size = grid.size();
        if (intentBuffer == null) {
            intentBuffer = new SparseIntentBuffer(size);
        } else {
            intentBuffer.ensureCapacity(size);
        }
    }

    @Override
    public void setDiagnosticCollector(DiagnosticCollector collector) {
        diagnosticCollector = collector;
    }

    @Override
    public void onCellMutated(SimulationGrid grid, int index, MaterialRegistry registry) {
        // Full grid scans all cells every tick; no per-cell tracking needed.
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
        int expansionCountBefore = intentBuffer != null ? intentBuffer.getExpansionCount() : 0;
        if (intentBuffer == null) {
            initialize(grid);
        } else {
            intentBuffer.ensureCapacity(grid.size());
        }

        int width = grid.getWidth();
        int height = grid.getHeight();
        int candidateCells = width * height;
        int activeMovableCells = 0;

        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (diagnosticCollector != null) diagnosticCollector.onCandidateCell(index);
                byte mat = grid.getCellUnchecked(index);
                if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
                    activeMovableCells++;
                    if (diagnosticCollector != null) diagnosticCollector.onActiveCell(index);
                    int target = MaterialRules.computeTargetIndex(
                            grid, x, y, index, mat, tick, seed, random, registry);
                    if (target != index) {
                        long priority = random.conflictPriority(seed, tick, index, target);
                        intentBuffer.propose(index, target, priority);
                    }
                }
                index++;
            }
        }

        int changedCells = intentBuffer.applyAndReset(grid,
                diagnosticCollector == null ? null : moveListener);
        metrics.setCandidateCells(candidateCells);
        metrics.setActiveCells(activeMovableCells);
        metrics.setNextActiveCells(0);
        metrics.setSuccessfulMoves(changedCells);
        metrics.setChangedGridCells(Math.multiplyExact(changedCells, 2));
        metrics.setWakeupCalls(0);
        metrics.setDeduplicatedAdditions(0);
        metrics.setBufferExpansionsThisTick(intentBuffer.getExpansionCount() - expansionCountBefore);
        metrics.setBufferExpansionsCumulative(intentBuffer.getExpansionCount());
        metrics.setActiveChunks(0);
        metrics.setProcessedChunks(0);
    }

    private void onDiagnosticMove(int sourceIndex, int destinationIndex) {
        if (diagnosticCollector != null) {
            diagnosticCollector.onMove(sourceIndex, destinationIndex);
        }
    }
}
