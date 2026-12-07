package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirtyCellEquivalenceTest {

    private static final long[] TEST_SEEDS = {1L, 42L, 2026L, 987654321L};

    @Test
    void emptyWorldMatchesFullGridAndEvaluatesZeroCandidates() {
        SimulationGrid grid = new SimulationGrid(50, 50);
        GridSnapshot initial = grid.snapshot();

        assertTickByTickEquivalent(initial, 42L, 50, true);
    }

    @Test
    void singleSandFallsAndSettlesWithMinimalCandidates() {
        SimulationGrid grid = new SimulationGrid(32, 32);
        grid.setCell(16, 30, MaterialId.SAND);
        GridSnapshot initial = grid.snapshot();

        for (long seed : TEST_SEEDS) {
            SimulationEngine full = createEngine(initial, seed, true);
            SimulationEngine dirty = createEngine(initial, seed, false);

            for (int t = 0; t < 40; t++) {
                TickMetrics fm = full.step();
                TickMetrics dm = dirty.step();
                assertTickEquivalent(full, dirty, t);

                if (t < 30) {
                    assertEquals(1, dm.getCandidateCells(), "Only 1 active sand cell while falling");
                }
                assertTrue(dm.getCandidateCells() < fm.getCandidateCells());
            }
            assertEquals(0, dirty.getLastTickMetrics().getCandidateCells(),
                    "Settled single sand must sleep with 0 candidates");
        }
    }

    @Test
    void largeSandPileSettlesEquivalentlyAcrossSeeds() {
        SimulationGrid grid = new SimulationGrid(48, 48);
        for (int x = 0; x < 48; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
        }
        for (int y = 20; y < 44; y++) {
            for (int x = 10; x < 38; x++) {
                grid.setCell(x, y, MaterialId.SAND);
            }
        }
        GridSnapshot initial = grid.snapshot();

        for (long seed : TEST_SEEDS) {
            assertTickByTickEquivalent(initial, seed, 160, false);
        }
    }

    @Test
    void blockedSandWakesUpWhenSupportIsRemoved() {
        SimulationGrid grid = new SimulationGrid(16, 16);
        for (int x = 0; x < 16; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
            grid.setCell(x, 5, MaterialId.WALL);
        }
        for (int y = 6; y < 12; y++) {
            for (int x = 4; x < 12; x++) {
                grid.setCell(x, y, MaterialId.SAND);
            }
        }
        GridSnapshot initial = grid.snapshot();

        SimulationEngine full = createEngine(initial, 777L, true);
        SimulationEngine dirty = createEngine(initial, 777L, false);

        // Let sand settle completely on the shelf at y=5
        for (int t = 0; t < 40; t++) {
            full.step();
            dirty.step();
            assertTickEquivalent(full, dirty, t);
        }
        assertEquals(0, dirty.getLastTickMetrics().getCandidateCells(),
                "Blocked sand pile should sleep before support removal");

        // Open a drain hole in the shelf at (8, 5)
        full.setCell(8, 5, MaterialId.AIR);
        dirty.setCell(8, 5, MaterialId.AIR);
        assertEquals(StateHasher.hash64(full.getGrid()), StateHasher.hash64(dirty.getGrid()));

        for (int t = 40; t < 150; t++) {
            full.step();
            dirty.step();
            assertTickEquivalent(full, dirty, t);
        }
        assertEquals(0, dirty.getLastTickMetrics().getCandidateCells(),
                "Sand pile should settle again after draining");
    }

    @Test
    void waterHorizontalSpreadAndMaxDispersionDistanceMatchFullGrid() {
        SimulationGrid grid = new SimulationGrid(40, 12);
        for (int x = 0; x < 40; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
        }
        // Ledge at y=5 with drops at exact max dispersion distances (distance 5 from x=15 -> x=10 and x=20)
        for (int x = 0; x < 40; x++) {
            if (x != 10 && x != 20 && x != 35) {
                grid.setCell(x, 5, MaterialId.WALL);
            }
        }
        for (int x = 13; x <= 17; x++) {
            grid.setCell(x, 6, MaterialId.WATER);
            grid.setCell(x, 7, MaterialId.WATER);
        }
        // Also place water 5 cells from edge and across region boundary x=16
        grid.setCell(14, 10, MaterialId.WATER);
        grid.setCell(15, 10, MaterialId.WATER);
        grid.setCell(16, 10, MaterialId.WATER);

        GridSnapshot initial = grid.snapshot();
        for (long seed : TEST_SEEDS) {
            assertTickByTickEquivalent(initial, seed, 120, false);
        }
    }

    @Test
    void waterMaxDispersionCompetitionAndLoserReevaluationMatchFullGrid() {
        SimulationGrid grid = new SimulationGrid(32, 6);
        for (int x = 0; x < 32; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
        }
        // Competing water cells separated by 2 * dispersionRate (10 cells) targeting shared center x=15
        grid.setCell(10, 1, MaterialId.WATER);
        grid.setCell(20, 1, MaterialId.WATER);
        grid.setCell(9, 1, MaterialId.WALL);
        grid.setCell(21, 1, MaterialId.WALL);
        // Second basin with multiple water rows competing
        for (int x = 2; x <= 6; x++) {
            grid.setCell(x, 3, MaterialId.WATER);
        }
        for (int x = 1; x <= 7; x++) {
            if (x != 4) {
                grid.setCell(x, 2, MaterialId.WALL);
            }
        }

        GridSnapshot initial = grid.snapshot();
        for (long seed : TEST_SEEDS) {
            assertTickByTickEquivalent(initial, seed, 100, false);
        }
    }

    @Test
    void mixedMaterialsAndRegionBoundaryCrossingsMatchFullGrid() {
        SimulationGrid grid = new SimulationGrid(48, 48);
        for (int x = 0; x < 48; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
        }
        for (int y = 0; y < 48; y++) {
            grid.setCell(0, y, MaterialId.WALL);
            grid.setCell(47, y, MaterialId.WALL);
        }
        // Create shelves straddling x=16 and x=32 region boundaries
        for (int x = 4; x < 24; x++) {
            if (x != 15 && x != 16) {
                grid.setCell(x, 28, MaterialId.WALL);
            }
        }
        for (int x = 20; x < 44; x++) {
            if (x != 31 && x != 32) {
                grid.setCell(x, 16, MaterialId.WALL);
            }
        }
        for (int y = 30; y < 44; y++) {
            for (int x = 6; x < 42; x++) {
                if ((x + y) % 3 == 0) {
                    grid.setCell(x, y, MaterialId.SAND);
                } else if ((x + y) % 3 == 1) {
                    grid.setCell(x, y, MaterialId.WATER);
                }
            }
        }

        GridSnapshot initial = grid.snapshot();
        for (long seed : TEST_SEEDS) {
            assertTickByTickEquivalent(initial, seed, 300, false);
        }
    }

    @Test
    void randomInitialDistributionsMatchFullGridAcrossMultipleSeeds() {
        for (long layoutSeed = 10L; layoutSeed <= 14L; layoutSeed++) {
            SimulationGrid grid = createRandomGrid(40, 40, layoutSeed, 0.35, 0.25, 0.15);
            GridSnapshot initial = grid.snapshot();
            for (long simSeed : new long[]{7L, 1337L}) {
                assertTickByTickEquivalent(initial, simSeed, 150, false);
            }
        }
    }

    @Test
    void longRunningMixedSimulationWithDelayedWakeupMatchesFullGridFor2600Ticks() {
        SimulationGrid grid = new SimulationGrid(56, 56);
        for (int x = 0; x < 56; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
            grid.setCell(x, 55, MaterialId.WALL);
            if (x >= 10 && x <= 45) {
                grid.setCell(x, 30, MaterialId.WALL);
            }
        }
        for (int y = 0; y < 56; y++) {
            grid.setCell(0, y, MaterialId.WALL);
            grid.setCell(55, y, MaterialId.WALL);
        }
        for (int y = 32; y < 50; y++) {
            for (int x = 12; x < 44; x++) {
                if ((x * 5 + y * 3) % 4 == 0) {
                    grid.setCell(x, y, MaterialId.SAND);
                } else if ((x * 7 + y * 11) % 4 == 1) {
                    grid.setCell(x, y, MaterialId.WATER);
                }
            }
        }
        GridSnapshot initial = grid.snapshot();

        SimulationEngine full = createEngine(initial, 20261204L, true);
        SimulationEngine dirty = createEngine(initial, 20261204L, false);

        for (int t = 0; t < 2600; t++) {
            if (t == 600) {
                // Wake sleeping sand and water after settling by opening wall plugs
                full.setCell(20, 30, MaterialId.AIR);
                dirty.setCell(20, 30, MaterialId.AIR);
                full.setCell(35, 30, MaterialId.AIR);
                dirty.setCell(35, 30, MaterialId.AIR);
            }
            full.step();
            dirty.step();
            assertTickEquivalent(full, dirty, t);
        }
    }

    private static void assertTickByTickEquivalent(
            GridSnapshot initial,
            long seed,
            int ticks,
            boolean assertZeroCandidates
    ) {
        SimulationEngine full = createEngine(initial, seed, true);
        SimulationEngine dirty = createEngine(initial, seed, false);

        for (int t = 0; t < ticks; t++) {
            TickMetrics fm = full.step();
            TickMetrics dm = dirty.step();
            assertTickEquivalent(full, dirty, t);
            assertTrue(dm.getCandidateCells() <= fm.getCandidateCells());
            if (assertZeroCandidates) {
                assertEquals(0, dm.getCandidateCells());
            }
        }
    }

    private static SimulationEngine createEngine(GridSnapshot initial, long seed, boolean fullGrid) {
        SimulationGrid grid = new SimulationGrid(initial.getWidth(), initial.getHeight());
        grid.restore(initial);
        return new SimulationEngine(
                grid,
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                fullGrid ? new FullGridUpdateStrategy() : new DirtyCellUpdateStrategy(),
                seed
        );
    }

    private static void assertTickEquivalent(SimulationEngine full, SimulationEngine dirty, int tick) {
        assertEquals(full.getTickCount(), dirty.getTickCount(), "Tick count mismatch at tick " + tick);
        assertEquals(
                StateHasher.hash64(full.getGrid()),
                StateHasher.hash64(dirty.getGrid()),
                "Grid hash mismatch at tick " + tick
        );
        assertEquals(
                full.getLastTickMetrics().getChangedCells(),
                dirty.getLastTickMetrics().getChangedCells(),
                "Changed cell count mismatch at tick " + tick
        );

        int[] fullCounts = countMaterials(full.getGrid());
        int[] dirtyCounts = countMaterials(dirty.getGrid());
        assertArrayEquals(fullCounts, dirtyCounts, "Material count mismatch at tick " + tick);
    }

    private static int[] countMaterials(SimulationGrid grid) {
        int[] counts = new int[MaterialId.BUILTIN_COUNT];
        int size = grid.size();
        for (int i = 0; i < size; i++) {
            byte mat = grid.getCellUnchecked(i);
            assertTrue(MaterialId.isBuiltin(mat), "Illegal material ID: " + mat);
            counts[mat]++;
        }
        return counts;
    }

    private static SimulationGrid createRandomGrid(
            int width,
            int height,
            long seed,
            double sandProb,
            double waterProb,
            double wallProb
    ) {
        Random rng = new Random(seed);
        SimulationGrid grid = new SimulationGrid(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double r = rng.nextDouble();
                if (r < wallProb) {
                    grid.setCell(x, y, MaterialId.WALL);
                } else if (r < wallProb + sandProb) {
                    grid.setCell(x, y, MaterialId.SAND);
                } else if (r < wallProb + sandProb + waterProb) {
                    grid.setCell(x, y, MaterialId.WATER);
                }
            }
        }
        return grid;
    }
}
