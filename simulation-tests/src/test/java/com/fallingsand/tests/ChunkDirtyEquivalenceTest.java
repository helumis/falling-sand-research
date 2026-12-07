package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.UpdateStrategy;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkDirtyEquivalenceTest {

    private static final int[] CHUNK_SIZES = {8, 16, 32, 64, 128};

    @Test
    void emptyWorldAndSingleSandMatchForEveryChunkSize() {
        SimulationGrid empty = new SimulationGrid(37, 29);
        assertAllChunkSizesMatch(empty.snapshot(), 2026L, 24);

        SimulationGrid singleSand = new SimulationGrid(37, 29);
        singleSand.setCell(18, 27, MaterialId.SAND);
        assertAllChunkSizesMatch(singleSand.snapshot(), 42L, 80);
    }

    @Test
    void denseSandPileAndMultipleSimultaneouslyActiveChunksMatch() {
        SimulationGrid grid = borderedGrid(73, 61);
        for (int y = 18; y < 54; y++) {
            for (int x = 8; x < 65; x++) {
                if ((x + y) % 4 != 0) {
                    grid.setCell(x, y, (x + 2 * y) % 5 == 0 ? MaterialId.WATER : MaterialId.SAND);
                }
            }
        }
        assertAllChunkSizesMatch(grid.snapshot(), 987654321L, 180);
    }

    @Test
    void waterHorizontalSpreadAndLongDistanceCompetitionMatch() {
        SimulationGrid grid = new SimulationGrid(83, 13);
        for (int x = 0; x < grid.getWidth(); x++) {
            grid.setCell(x, 0, MaterialId.WALL);
            if (x != 12 && x != 20 && x != 35 && x != 68) {
                grid.setCell(x, 5, MaterialId.WALL);
            }
        }
        for (int x = 8; x <= 16; x++) {
            grid.setCell(x, 6, MaterialId.WATER);
        }
        // Two water sources with a shared distant horizontal destination.
        grid.setCell(30, 1, MaterialId.WATER);
        grid.setCell(40, 1, MaterialId.WATER);
        grid.setCell(29, 1, MaterialId.WALL);
        grid.setCell(41, 1, MaterialId.WALL);
        assertAllChunkSizesMatch(grid.snapshot(), 777L, 160);
    }

    @Test
    void crossChunkMovementAndNonDivisibleGridDimensionsMatch() {
        SimulationGrid grid = borderedGrid(35, 29);
        // Shelves and openings straddle x/y chunk boundaries for sizes 8, 16, and 32.
        for (int x = 3; x < 32; x++) {
            if (x != 7 && x != 8 && x != 15 && x != 16 && x != 31) {
                grid.setCell(x, 17, MaterialId.WALL);
            }
        }
        for (int y = 19; y < 27; y++) {
            for (int x = 4; x < 31; x++) {
                if ((x + y) % 3 == 0) {
                    grid.setCell(x, y, MaterialId.SAND);
                } else if ((x * 3 + y) % 4 == 0) {
                    grid.setCell(x, y, MaterialId.WATER);
                }
            }
        }
        assertAllChunkSizesMatch(grid.snapshot(), 1337L, 260);
    }

    @Test
    void externalMutationAndSnapshotRestoreRebuildChunkActivity() {
        SimulationGrid grid = borderedGrid(41, 35);
        for (int x = 8; x < 34; x++) {
            grid.setCell(x, 12, MaterialId.WALL);
            grid.setCell(x, 28, MaterialId.WALL);
        }
        for (int x = 12; x < 30; x++) {
            grid.setCell(x, 13, MaterialId.SAND);
            grid.setCell(x, 29, MaterialId.WATER);
        }
        GridSnapshot initial = grid.snapshot();

        for (int chunkSize : CHUNK_SIZES) {
            SimulationEngine full = createEngine(initial, 55L, new FullGridUpdateStrategy());
            SimulationEngine dirty = createEngine(initial, 55L, new DirtyCellUpdateStrategy());
            ChunkDirtyUpdateStrategy strategy = new ChunkDirtyUpdateStrategy(chunkSize);
            SimulationEngine chunk = createEngine(initial, 55L, strategy);
            stepAndAssert(full, dirty, chunk, 30);

            GridSnapshot restorePoint = chunk.snapshot();
            full.setCell(20, 12, MaterialId.AIR);
            dirty.setCell(20, 12, MaterialId.AIR);
            chunk.setCell(20, 12, MaterialId.AIR);
            stepAndAssert(full, dirty, chunk, 50);

            // Restore after deliberately diverging activity sets; all strategies must rebuild from the snapshot.
            full.restore(restorePoint);
            dirty.restore(restorePoint);
            chunk.restore(restorePoint);
            stepAndAssert(full, dirty, chunk, 70);

            assertNoDuplicatesAndValidChunkMembership(strategy, chunk.getGrid());
        }
    }

    @Test
    void inactiveChunkIsWokenAfterExternalSupportRemoval() {
        SimulationGrid grid = new SimulationGrid(40, 24);
        for (int x = 0; x < grid.getWidth(); x++) {
            grid.setCell(x, 0, MaterialId.WALL);
            grid.setCell(x, 5, MaterialId.WALL);
        }
        for (int y = 6; y < 15; y++) {
            for (int x = 6; x < 34; x++) {
                grid.setCell(x, y, MaterialId.SAND);
            }
        }
        GridSnapshot initial = grid.snapshot();

        for (int chunkSize : CHUNK_SIZES) {
            SimulationEngine full = createEngine(initial, 909L, new FullGridUpdateStrategy());
            SimulationEngine dirty = createEngine(initial, 909L, new DirtyCellUpdateStrategy());
            SimulationEngine chunk = createEngine(initial, 909L, new ChunkDirtyUpdateStrategy(chunkSize));
            stepAndAssert(full, dirty, chunk, 80);
            assertEquals(0, dirty.getLastTickMetrics().getCandidateCells());
            assertEquals(0, chunk.getLastTickMetrics().getCandidateCells());

            full.setCell(16, 5, MaterialId.AIR);
            dirty.setCell(16, 5, MaterialId.AIR);
            chunk.setCell(16, 5, MaterialId.AIR);
            assertOneTickEquivalent(full, dirty, chunk, 80);
            assertTrue(chunk.getLastTickMetrics().getWakeupCalls() > 0);
            assertTrue(chunk.getLastTickMetrics().getCandidateCells() > 0);
            stepAndAssert(full, dirty, chunk, 120);
        }
    }

    @Test
    void randomInitialDistributionsMatchAllStrategiesAcrossChunkSizes() {
        for (long layoutSeed = 19L; layoutSeed <= 21L; layoutSeed++) {
            SimulationGrid grid = randomGrid(43, 37, layoutSeed);
            for (long simulationSeed : new long[]{7L, 20261205L}) {
                assertAllChunkSizesMatch(grid.snapshot(), simulationSeed, 120);
            }
        }
    }

    @Test
    void mixedWorldMatchesForAtLeast2500Ticks() {
        SimulationGrid grid = borderedGrid(39, 31);
        for (int x = 4; x < 35; x++) {
            if (x != 15 && x != 16 && x != 31) {
                grid.setCell(x, 14, MaterialId.WALL);
            }
        }
        for (int y = 16; y < 28; y++) {
            for (int x = 5; x < 34; x++) {
                if ((x * 5 + y * 3) % 5 == 0) {
                    grid.setCell(x, y, MaterialId.SAND);
                } else if ((x * 7 + y * 11) % 6 == 1) {
                    grid.setCell(x, y, MaterialId.WATER);
                }
            }
        }
        GridSnapshot initial = grid.snapshot();

        for (int chunkSize : CHUNK_SIZES) {
            SimulationEngine full = createEngine(initial, 20261204L, new FullGridUpdateStrategy());
            SimulationEngine dirty = createEngine(initial, 20261204L, new DirtyCellUpdateStrategy());
            ChunkDirtyUpdateStrategy chunkStrategy = new ChunkDirtyUpdateStrategy(chunkSize);
            SimulationEngine chunk = createEngine(initial, 20261204L, chunkStrategy);
            for (int tick = 0; tick < 2500; tick++) {
                if (tick == 900) {
                    full.setCell(15, 14, MaterialId.AIR);
                    dirty.setCell(15, 14, MaterialId.AIR);
                    chunk.setCell(15, 14, MaterialId.AIR);
                }
                assertOneTickEquivalent(full, dirty, chunk, tick);
                assertTrue(chunk.getLastTickMetrics().getCandidateCells() <= grid.size());
                assertTrue(chunk.getLastTickMetrics().getProcessedChunks() <= chunkStrategy.getTotalChunks());
                assertTrue(chunk.getLastTickMetrics().getProcessedChunks()
                        <= chunk.getLastTickMetrics().getCandidateCells());
            }
            assertTrue(chunkStrategy.estimateTrackingMemoryBytes() > 0L);
        }
    }

    @Test
    void metricsSeparateCandidateCellsFromProcessedChunksAndMemoryScalesWithChunkCount() {
        SimulationGrid grid = new SimulationGrid(65, 49);
        grid.setCell(61, 48, MaterialId.SAND);
        grid.setCell(62, 48, MaterialId.SAND);
        grid.setCell(63, 48, MaterialId.SAND);
        long previousMemory = -1L;
        for (int chunkSize : CHUNK_SIZES) {
            ChunkDirtyUpdateStrategy strategy = new ChunkDirtyUpdateStrategy(chunkSize);
            SimulationEngine engine = createEngine(grid.snapshot(), 1L, strategy);
            TickMetrics metrics = engine.step();
            assertEquals(3, metrics.getCandidateCells());
            assertEquals(3, metrics.getActiveCells());
            assertEquals(1, metrics.getProcessedChunks());
            assertEquals(1, metrics.getActiveChunks());
            assertTrue(metrics.getCandidateCells() != metrics.getProcessedChunks());
            assertTrue(strategy.getTotalChunks() > 0);
            assertTrue(strategy.estimateTrackingMemoryBytes() > 0L);
            if (previousMemory >= 0L && chunkSize < 128) {
                assertTrue(strategy.estimateTrackingMemoryBytes() <= previousMemory);
            }
            previousMemory = strategy.estimateTrackingMemoryBytes();
        }
    }

    private static void assertAllChunkSizesMatch(GridSnapshot initial, long seed, int ticks) {
        for (int chunkSize : CHUNK_SIZES) {
            SimulationEngine full = createEngine(initial, seed, new FullGridUpdateStrategy());
            SimulationEngine dirty = createEngine(initial, seed, new DirtyCellUpdateStrategy());
            SimulationEngine chunk = createEngine(initial, seed, new ChunkDirtyUpdateStrategy(chunkSize));
            stepAndAssert(full, dirty, chunk, ticks);
        }
    }

    private static void stepAndAssert(
            SimulationEngine full,
            SimulationEngine dirty,
            SimulationEngine chunk,
            int ticks
    ) {
        for (int tick = 0; tick < ticks; tick++) {
            assertOneTickEquivalent(full, dirty, chunk, tick);
        }
    }

    private static void assertOneTickEquivalent(
            SimulationEngine full,
            SimulationEngine dirty,
            SimulationEngine chunk,
            int tick
    ) {
        full.step();
        dirty.step();
        chunk.step();
        assertEquals(full.getTickCount(), dirty.getTickCount(), "Full/dirty tick count at " + tick);
        assertEquals(full.getTickCount(), chunk.getTickCount(), "Full/chunk tick count at " + tick);
        long fullHash = StateHasher.hash64(full.getGrid());
        assertEquals(fullHash, StateHasher.hash64(dirty.getGrid()), "Full/dirty hash at " + tick);
        assertEquals(fullHash, StateHasher.hash64(chunk.getGrid()), "Full/chunk hash at " + tick);
        int[] fullCounts = countMaterials(full.getGrid());
        assertArrayEquals(fullCounts, countMaterials(dirty.getGrid()), "Full/dirty counts at " + tick);
        assertArrayEquals(fullCounts, countMaterials(chunk.getGrid()), "Full/chunk counts at " + tick);
        assertEquals(full.getLastTickMetrics().getChangedCells(), dirty.getLastTickMetrics().getChangedCells());
        assertEquals(full.getLastTickMetrics().getChangedCells(), chunk.getLastTickMetrics().getChangedCells());
    }

    private static SimulationEngine createEngine(GridSnapshot initial, long seed, UpdateStrategy strategy) {
        SimulationGrid grid = new SimulationGrid(initial.getWidth(), initial.getHeight());
        grid.restore(initial);
        return new SimulationEngine(
                grid,
                MaterialRegistry.createDefault(),
                new EventKeyedRandom(),
                strategy,
                seed
        );
    }

    private static SimulationGrid borderedGrid(int width, int height) {
        SimulationGrid grid = new SimulationGrid(width, height);
        for (int x = 0; x < width; x++) {
            grid.setCell(x, 0, MaterialId.WALL);
        }
        for (int y = 0; y < height; y++) {
            grid.setCell(0, y, MaterialId.WALL);
            grid.setCell(width - 1, y, MaterialId.WALL);
        }
        return grid;
    }

    private static SimulationGrid randomGrid(int width, int height, long seed) {
        Random random = new Random(seed);
        SimulationGrid grid = new SimulationGrid(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double value = random.nextDouble();
                if (value < 0.18) {
                    grid.setCell(x, y, MaterialId.WALL);
                } else if (value < 0.48) {
                    grid.setCell(x, y, MaterialId.SAND);
                } else if (value < 0.72) {
                    grid.setCell(x, y, MaterialId.WATER);
                }
            }
        }
        return grid;
    }

    private static int[] countMaterials(SimulationGrid grid) {
        int[] counts = new int[MaterialId.BUILTIN_COUNT];
        for (int i = 0; i < grid.size(); i++) {
            counts[grid.getCellUnchecked(i)]++;
        }
        return counts;
    }

    private static void assertNoDuplicatesAndValidChunkMembership(
            ChunkDirtyUpdateStrategy strategy,
            SimulationGrid grid
    ) {
        int[] activeCells = strategy.copyActiveCells();
        Set<Integer> cells = new HashSet<>();
        for (int index : activeCells) {
            assertTrue(index >= 0 && index < grid.size());
            assertTrue(cells.add(index), "Duplicate active cell: " + index);
        }
        int[] activeChunks = strategy.copyActiveChunks();
        Set<Integer> chunks = new HashSet<>();
        for (int chunkId : activeChunks) {
            assertTrue(chunkId >= 0 && chunkId < strategy.getTotalChunks());
            assertTrue(chunks.add(chunkId), "Duplicate active chunk: " + chunkId);
        }
        assertEquals(strategy.getTotalActiveCellCount(), activeCells.length);
    }
}
