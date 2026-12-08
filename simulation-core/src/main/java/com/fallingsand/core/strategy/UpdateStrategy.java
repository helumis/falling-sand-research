package com.fallingsand.core.strategy;

import com.fallingsand.core.engine.DiagnosticCollector;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.random.RandomSource;

/**
 * Strategy abstraction for locating and updating candidate cells during a simulation tick.
 * All strategies must delegate movement evaluation to {@code MaterialRules} and conflict
 * resolution to {@code SparseIntentBuffer} so simulation semantics remain identical.
 */
public interface UpdateStrategy {

    String name();

    StrategyType type();

    /**
     * Initializes or resets strategy-internal tracking state to match the current {@code grid}.
     * Called when attaching to a grid, clearing, or restoring from a snapshot.
     */
    void initialize(SimulationGrid grid);

    /**
     * Notifies the strategy that a single cell was mutated externally (e.g., user brush input).
     */
    void onCellMutated(SimulationGrid grid, int index, MaterialRegistry registry);

    /** Optional coordinate diagnostics; default implementations do not collect. */
    default void setDiagnosticCollector(DiagnosticCollector collector) {
    }

    /**
     * Advances the simulation by one tick and populates {@code metrics}.
     */
    void step(
            SimulationGrid grid,
            long tick,
            long seed,
            RandomSource random,
            MaterialRegistry registry,
            TickMetrics metrics
    );
}
