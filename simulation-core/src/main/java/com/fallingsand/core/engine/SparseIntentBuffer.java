package com.fallingsand.core.engine;

import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;

import java.util.Arrays;
import java.util.Objects;

/**
 * Sparse primitive scratch buffer for movement intent collection and deterministic conflict resolution.
 * <p>
 * Lifecycle per tick:
 * <ol>
 *   <li>Pre-size via {@link #ensureCapacity(int)} before entering timed benchmark regions.</li>
 *   <li>Collect at most one intent per source cell via {@link #propose(int, int, long)}.</li>
 *   <li>Resolve and apply winners via {@link #applyAndReset(SimulationGrid)} (or with a
 *       {@link MoveListener}), which automatically clears only touched indices in
 *       {@code O(touchedSources + touchedDestinations)} time without full-array {@code Arrays.fill}.</li>
 * </ol>
 * <p>
 * Conflict Resolution Rule (Total Order):
 * <ol>
 *   <li>Higher 64-bit signed {@code priority} wins.</li>
 *   <li>On exact priority tie, smaller {@code sourceIndex} wins.</li>
 * </ol>
 * Since each {@code sourceIndex} may submit at most one intent per tick, all contenders for a
 * given {@code destIndex} have distinct {@code sourceIndex} values, guaranteeing a unique winner
 * independent of proposal order.
 */
public final class SparseIntentBuffer {

    /**
     * Callback notified for each winning move after it is applied to the grid.
     */
    @FunctionalInterface
    public interface MoveListener {
        void onCellMoved(int sourceIndex, int destIndex);
    }

    /**
     * Callback notified immediately when a proposed source loses destination contention.
     */
    @FunctionalInterface
    public interface ConflictLoserListener {
        void onConflictLost(int sourceIndex);
    }

    private int capacity;
    private int[] bestSource;
    private long[] bestPriority;
    private int[] touchedDestinations;
    private int touchedDestinationCount;

    private boolean[] sourceRegistered;
    private int[] touchedSources;
    private int touchedSourceCount;

    private int expansionCount;

    public SparseIntentBuffer(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be positive: " + initialCapacity);
        }
        allocateInitial(initialCapacity);
    }

    private void allocateInitial(int initialCapacity) {
        this.capacity = initialCapacity;
        this.bestSource = new int[initialCapacity];
        this.bestPriority = new long[initialCapacity];
        this.touchedDestinations = new int[initialCapacity];
        this.sourceRegistered = new boolean[initialCapacity];
        this.touchedSources = new int[initialCapacity];
        Arrays.fill(this.bestSource, -1);
        this.touchedDestinationCount = 0;
        this.touchedSourceCount = 0;
        this.expansionCount = 0;
    }

    /**
     * Ensures internal primitive arrays can accommodate indices in {@code [0, requiredCapacity)}.
     * Preserves any in-flight proposals if called mid-tick and increments {@link #getExpansionCount()}
     * when reallocation occurs.
     */
    public void ensureCapacity(int requiredCapacity) {
        if (requiredCapacity <= 0) {
            throw new IllegalArgumentException("requiredCapacity must be positive: " + requiredCapacity);
        }
        if (requiredCapacity <= capacity) {
            return;
        }
        int oldCapacity = capacity;
        this.bestSource = Arrays.copyOf(this.bestSource, requiredCapacity);
        Arrays.fill(this.bestSource, oldCapacity, requiredCapacity, -1);
        this.bestPriority = Arrays.copyOf(this.bestPriority, requiredCapacity);
        this.touchedDestinations = Arrays.copyOf(this.touchedDestinations, requiredCapacity);
        this.sourceRegistered = Arrays.copyOf(this.sourceRegistered, requiredCapacity);
        this.touchedSources = Arrays.copyOf(this.touchedSources, requiredCapacity);
        this.capacity = requiredCapacity;
        this.expansionCount++;
    }

    /**
     * Proposes a single movement intent {@code sourceIndex -> destIndex} with deterministic {@code priority}.
     *
     * @throws IndexOutOfBoundsException if either index is negative
     * @throws IllegalArgumentException  if {@code sourceIndex == destIndex}
     * @throws IllegalStateException     if {@code sourceIndex} already submitted an intent in this tick
     */
    public void propose(int sourceIndex, int destIndex, long priority) {
        propose(sourceIndex, destIndex, priority, null);
    }

    /**
     * Proposes a single movement intent {@code sourceIndex -> destIndex} with deterministic {@code priority},
     * notifying {@code loserListener} immediately whenever a source loses contention for {@code destIndex}.
     */
    public void propose(
            int sourceIndex,
            int destIndex,
            long priority,
            ConflictLoserListener loserListener
    ) {
        if (sourceIndex < 0 || destIndex < 0) {
            throw new IndexOutOfBoundsException(
                    "Indices must be non-negative: src=" + sourceIndex + ", dst=" + destIndex);
        }
        if (sourceIndex == destIndex) {
            throw new IllegalArgumentException("Self-movement intent is invalid: index=" + sourceIndex);
        }
        int maxIndex = Math.max(sourceIndex, destIndex);
        if (maxIndex >= capacity) {
            int grown = Math.max(maxIndex + 1, capacity * 2);
            ensureCapacity(grown);
        }
        if (sourceRegistered[sourceIndex]) {
            throw new IllegalStateException(
                    "Duplicate movement intent for source index: " + sourceIndex);
        }

        sourceRegistered[sourceIndex] = true;
        touchedSources[touchedSourceCount++] = sourceIndex;

        int currentBest = bestSource[destIndex];
        if (currentBest == -1) {
            bestSource[destIndex] = sourceIndex;
            bestPriority[destIndex] = priority;
            touchedDestinations[touchedDestinationCount++] = destIndex;
        } else {
            long currentPrio = bestPriority[destIndex];
            if (priority > currentPrio || (priority == currentPrio && sourceIndex < currentBest)) {
                bestSource[destIndex] = sourceIndex;
                bestPriority[destIndex] = priority;
                if (loserListener != null) {
                    loserListener.onConflictLost(currentBest);
                }
            } else if (loserListener != null) {
                loserListener.onConflictLost(sourceIndex);
            }
        }
    }

    /**
     * Returns the current winning source index for {@code destIndex}, or {@code -1} if none.
     */
    public int peekWinnerForDestination(int destIndex) {
        if (destIndex < 0 || destIndex >= capacity) {
            return -1;
        }
        return bestSource[destIndex];
    }

    /**
     * Applies all winning movement intents to {@code grid} and resets touched buffer state.
     *
     * @return number of cells moved in this tick
     */
    public int applyAndReset(SimulationGrid grid) {
        return applyAndReset(grid, null);
    }

    /**
     * Applies all winning movement intents to {@code grid}, invokes {@code moveListener} for each
     * winning move, and resets only touched buffer entries.
     *
     * @return number of cells moved in this tick
     */
    public int applyAndReset(SimulationGrid grid, MoveListener moveListener) {
        Objects.requireNonNull(grid, "grid must not be null");
        int gridSize = grid.size();
        int dstCount = touchedDestinationCount;

        try {
            // Validate bounds and target-AIR invariant before mutating the grid so errors stay atomic.
            for (int i = 0; i < dstCount; i++) {
                int dst = touchedDestinations[i];
                int src = bestSource[dst];
                if (dst >= gridSize || src < 0 || src >= gridSize) {
                    throw new IndexOutOfBoundsException(
                            "Intent index out of grid bounds [0, " + gridSize + "): src=" + src + ", dst=" + dst);
                }
                if (grid.getCellUnchecked(dst) != MaterialId.AIR) {
                    throw new IllegalStateException(
                            "Destination index " + dst + " is not AIR: material=" + grid.getCellUnchecked(dst));
                }
                if (grid.getCellUnchecked(src) == MaterialId.AIR) {
                    throw new IllegalStateException(
                            "Source index " + src + " cannot be AIR");
                }
            }

            for (int i = 0; i < dstCount; i++) {
                int dst = touchedDestinations[i];
                int src = bestSource[dst];
                byte material = grid.getCellUnchecked(src);
                grid.setCellUnchecked(dst, material);
                grid.setCellUnchecked(src, MaterialId.AIR);
                if (moveListener != null) {
                    moveListener.onCellMoved(src, dst);
                }
            }
            return dstCount;
        } finally {
            reset();
        }
    }

    /**
     * Resets only the entries touched during the current tick without scanning the full capacity.
     */
    public void reset() {
        for (int i = 0; i < touchedDestinationCount; i++) {
            bestSource[touchedDestinations[i]] = -1;
        }
        for (int i = 0; i < touchedSourceCount; i++) {
            sourceRegistered[touchedSources[i]] = false;
        }
        touchedDestinationCount = 0;
        touchedSourceCount = 0;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getTouchedDestinationCount() {
        return touchedDestinationCount;
    }

    public int getTouchedSourceCount() {
        return touchedSourceCount;
    }

    public int getExpansionCount() {
        return expansionCount;
    }
}
