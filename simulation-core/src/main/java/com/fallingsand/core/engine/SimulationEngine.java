package com.fallingsand.core.engine;

import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.random.RandomSource;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.UpdateStrategy;

import java.util.Objects;

/**
 * Coordinates simulation ticks, grid state, material registry, randomness, and update strategies.
 */
public final class SimulationEngine {

    private final SimulationGrid grid;
    private final MaterialRegistry registry;
    private final RandomSource random;
    private final TickMetrics lastTickMetrics = new TickMetrics();

    private UpdateStrategy strategy;
    private long seed;
    private long tickCount;
    private PrimitiveDiagnosticCollector diagnosticCollector;

    public SimulationEngine(int width, int height, long seed) {
        this(new SimulationGrid(width, height), MaterialRegistry.createDefault(),
                new EventKeyedRandom(), new FullGridUpdateStrategy(), seed);
    }

    public SimulationEngine(
            SimulationGrid grid,
            MaterialRegistry registry,
            RandomSource random,
            UpdateStrategy strategy,
            long seed
    ) {
        this.grid = Objects.requireNonNull(grid, "grid must not be null");
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
        this.random = Objects.requireNonNull(random, "random must not be null");
        this.strategy = Objects.requireNonNull(strategy, "strategy must not be null");
        this.seed = seed;
        this.tickCount = 0L;
        this.strategy.initialize(this.grid);
    }

    /**
     * Advances the simulation by exactly one tick and updates {@link #getLastTickMetrics()}.
     */
    public TickMetrics step() {
        long currentTick = tickCount;
        lastTickMetrics.resetForTick(currentTick);

        if (diagnosticCollector != null) diagnosticCollector.beginTick(currentTick);
        long startNs = System.nanoTime();
        strategy.step(grid, currentTick, seed, random, registry, lastTickMetrics);
        long elapsedNs = System.nanoTime() - startNs;
        if (diagnosticCollector != null) diagnosticCollector.endTick();

        lastTickMetrics.setTickTimeNs(elapsedNs);
        tickCount = currentTick + 1L;
        return lastTickMetrics;
    }

    /**
     * Advances the simulation by {@code ticks} consecutive ticks.
     */
    public void step(int ticks) {
        if (ticks < 0) {
            throw new IllegalArgumentException("ticks must be >= 0: " + ticks);
        }
        for (int i = 0; i < ticks; i++) {
            step();
        }
    }

    public void setCell(int x, int y, byte materialId) {
        if (!registry.isRegistered(materialId)) {
            throw new IllegalArgumentException("Unregistered material ID: " + (materialId & 0xFF));
        }
        grid.setCell(x, y, materialId);
        strategy.onCellMutated(grid, grid.indexUnchecked(x, y), registry);
    }

    public byte getCell(int x, int y) {
        return grid.getCell(x, y);
    }

    public void clear() {
        grid.clear();
        tickCount = 0L;
        strategy.initialize(grid);
    }

    public GridSnapshot snapshot() {
        return grid.snapshot(tickCount);
    }

    /**
     * Restores both the grid state and the tick index recorded in {@code snapshot}.
     */
    public void restore(GridSnapshot snapshot) {
        grid.restore(snapshot);
        this.tickCount = snapshot.getTickCount();
        strategy.initialize(grid);
    }

    /**
     * Restores the grid state from {@code snapshot} and sets {@code seed} while restoring the
     * snapshot's recorded tick index.
     */
    public void restore(GridSnapshot snapshot, long seed) {
        this.seed = seed;
        restore(snapshot);
    }

    /**
     * Restores the grid state from {@code snapshot} with explicit {@code seed} and {@code tickCount}.
     */
    public void restore(GridSnapshot snapshot, long seed, long tickCount) {
        if (tickCount < 0) {
            throw new IllegalArgumentException("tickCount must be >= 0: " + tickCount);
        }
        grid.restore(snapshot);
        this.seed = seed;
        this.tickCount = tickCount;
        strategy.initialize(grid);
    }

    public void setStrategy(UpdateStrategy newStrategy) {
        this.strategy = Objects.requireNonNull(newStrategy, "newStrategy must not be null");
        this.strategy.initialize(grid);
        this.strategy.setDiagnosticCollector(diagnosticCollector);
    }

    public void setDiagnosticsEnabled(boolean enabled) {
        if (enabled) {
            if (diagnosticCollector == null) {
                diagnosticCollector = new PrimitiveDiagnosticCollector(grid.size());
            }
            strategy.setDiagnosticCollector(diagnosticCollector);
        } else {
            strategy.setDiagnosticCollector(null);
            diagnosticCollector = null;
        }
    }

    public boolean diagnosticsEnabled() {
        return diagnosticCollector != null;
    }

    public PrimitiveDiagnosticCollector.DiagnosticSnapshot diagnosticSnapshot() {
        return diagnosticCollector == null ? null : diagnosticCollector.snapshot();
    }

    public UpdateStrategy getStrategy() {
        return strategy;
    }

    public SimulationGrid getGrid() {
        return grid;
    }

    public MaterialRegistry getRegistry() {
        return registry;
    }

    public RandomSource getRandom() {
        return random;
    }

    public long getSeed() {
        return seed;
    }

    public void setSeed(long seed) {
        this.seed = seed;
    }

    public long getTickCount() {
        return tickCount;
    }

    public TickMetrics getLastTickMetrics() {
        return lastTickMetrics;
    }
}
