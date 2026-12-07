package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.material.MaterialRules;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirtyCellTrackingTest {

    @Test
    void activeAndNextActiveSetsContainNoDuplicatesOrOutOfBoundsIndices() {
        DirtyCellUpdateStrategy dirty = new DirtyCellUpdateStrategy();
        SimulationEngine engine = new SimulationEngine(
                new SimulationGrid(20, 20),
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                dirty,
                1234L
        );

        // Repeatedly paint overlapping cells via setCell before stepping
        for (int round = 0; round < 3; round++) {
            for (int y = 10; y < 18; y++) {
                for (int x = 5; x < 15; x++) {
                    engine.setCell(x, y, (x + y) % 2 == 0 ? MaterialId.SAND : MaterialId.WATER);
                }
            }
        }
        assertNoDuplicatesInBounds(dirty.copyActiveCells(), engine.getGrid().size());

        for (int t = 0; t < 60; t++) {
            TickMetrics metrics = engine.step();
            int[] nextAsActive = dirty.copyActiveCells();
            assertEquals(metrics.getNextActiveCells(), nextAsActive.length);
            assertNoDuplicatesInBounds(nextAsActive, engine.getGrid().size());
            assertEquals(0, dirty.getArrayExpansionCount(),
                    "No reallocation should happen on fixed-size grid after initialize");
        }
    }

    @Test
    void resetAndRestoreRebuildActiveSetCleanlyAndMatchFullGrid() {
        DirtyCellUpdateStrategy dirty = new DirtyCellUpdateStrategy();
        SimulationEngine dirtyEngine = new SimulationEngine(
                new SimulationGrid(16, 16),
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                dirty,
                555L
        );

        for (int y = 8; y < 14; y++) {
            for (int x = 4; x < 12; x++) {
                dirtyEngine.setCell(x, y, MaterialId.SAND);
            }
        }
        dirtyEngine.step(10);
        GridSnapshot midSnap = dirtyEngine.snapshot();

        SimulationGrid fullGrid = new SimulationGrid(16, 16);
        fullGrid.restore(midSnap);
        SimulationEngine fullEngine = new SimulationEngine(
                fullGrid,
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                new FullGridUpdateStrategy(),
                555L
        );
        fullEngine.restore(midSnap);

        // Run dirtyEngine forward, mutate/clear, then restore midSnap
        dirtyEngine.step(20);
        dirtyEngine.clear();
        assertEquals(0, dirty.getActiveCount());

        dirtyEngine.restore(midSnap);
        assertTrue(dirty.getActiveCount() > 0);
        assertNoDuplicatesInBounds(dirty.copyActiveCells(), dirtyEngine.getGrid().size());

        for (int t = 0; t < 30; t++) {
            dirtyEngine.step();
            fullEngine.step();
            assertEquals(
                    StateHasher.hash64(fullEngine.getGrid()),
                    StateHasher.hash64(dirtyEngine.getGrid()),
                    "Post-restore state mismatch at step " + t
            );
        }
    }

    @Test
    void sandWithSingleOpenDiagonalNeverSleepsPrematurely() {
        // Specifically exercises Section 1 edge case: SAND resting above WALL + blocked left diagonal,
        // with only right diagonal AIR, across multiple ticks and seeds.
        for (long seed = 1L; seed <= 10L; seed++) {
            SimulationGrid grid = new SimulationGrid(5, 5);
            grid.setCell(2, 1, MaterialId.WALL);
            grid.setCell(1, 1, MaterialId.WALL);
            grid.setCell(2, 2, MaterialId.SAND);
            GridSnapshot initial = grid.snapshot();

            SimulationEngine full = new SimulationEngine(
                    new SimulationGrid(5, 5), MaterialRegistry.createDefault(),
                    new EventKeyedRandom(), new FullGridUpdateStrategy(), seed);
            full.restore(initial);

            DirtyCellUpdateStrategy dirty = new DirtyCellUpdateStrategy();
            SimulationEngine dirtyEng = new SimulationEngine(
                    new SimulationGrid(5, 5), MaterialRegistry.createDefault(),
                    new EventKeyedRandom(), dirty, seed);
            dirtyEng.restore(initial);

            for (int t = 0; t < 5; t++) {
                full.step();
                dirtyEng.step();
                assertEquals(StateHasher.hash64(full.getGrid()), StateHasher.hash64(dirtyEng.getGrid()));
            }
            assertEquals(MaterialId.SAND, dirtyEng.getCell(3, 0));
        }
    }

    @Test
    void deduplicationAndWakeupTelemetryAreRecorded() {
        DirtyCellUpdateStrategy dirty = new DirtyCellUpdateStrategy();
        SimulationEngine engine = new SimulationEngine(
                new SimulationGrid(16, 16),
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                dirty,
                99L
        );

        for (int y = 10; y < 14; y++) {
            for (int x = 6; x < 10; x++) {
                engine.setCell(x, y, MaterialId.SAND);
            }
        }

        TickMetrics metrics = engine.step();
        assertTrue(metrics.getChangedCells() > 0);
        assertTrue(metrics.getWakeupCalls() > 0);
        assertTrue(metrics.getDeduplicatedAdditions() >= 0);
        assertTrue(metrics.getCandidateCells() < 16 * 16);
    }

    @Test
    void potentialMoveDetectsSingleDiagonalAndHorizontalOpenings() {
        SimulationGrid grid = new SimulationGrid(5, 5);
        MaterialRegistry registry = MaterialRegistry.createDefault();

        // SAND blocked below and bottom-left, only bottom-right AIR -> hasPotentialMove == true
        grid.setCell(2, 1, MaterialId.WALL);
        grid.setCell(1, 1, MaterialId.WALL);
        grid.setCell(2, 2, MaterialId.SAND);
        assertTrue(MaterialRules.hasPotentialMove(
                grid, 2, 2, grid.index(2, 2), MaterialId.SAND, registry));

        // Block bottom-right as well -> hasPotentialMove == false
        grid.setCell(3, 1, MaterialId.WALL);
        assertTrue(!MaterialRules.hasPotentialMove(
                grid, 2, 2, grid.index(2, 2), MaterialId.SAND, registry));

        // WATER blocked below/diagonals and left, only right AIR -> hasPotentialMove == true
        grid.setCell(2, 2, MaterialId.WATER);
        grid.setCell(1, 2, MaterialId.WALL);
        assertTrue(MaterialRules.hasPotentialMove(
                grid, 2, 2, grid.index(2, 2), MaterialId.WATER, registry));

        // Block right as well -> hasPotentialMove == false
        grid.setCell(3, 2, MaterialId.WALL);
        assertTrue(!MaterialRules.hasPotentialMove(
                grid, 2, 2, grid.index(2, 2), MaterialId.WATER, registry));
    }

    private static void assertNoDuplicatesInBounds(int[] indices, int gridSize) {
        Set<Integer> seen = new HashSet<>(indices.length * 2);
        for (int idx : indices) {
            assertTrue(idx >= 0 && idx < gridSize, "Out of bounds active index: " + idx);
            assertTrue(seen.add(idx), "Duplicate active index detected: " + idx);
        }
    }
}
