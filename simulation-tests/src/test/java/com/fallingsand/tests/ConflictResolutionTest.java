package com.fallingsand.tests;

import com.fallingsand.core.engine.SparseIntentBuffer;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.material.MaterialRules;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.random.RandomEventType;
import com.fallingsand.core.random.RandomSource;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConflictResolutionTest {

    private record Intent(int src, int dst, long prio) {
    }

    @Test
    void traversalOrderInvarianceAcrossForwardReverseAndShuffledOrders() {
        SimulationGrid baseGrid = new SimulationGrid(16, 16);
        for (int x = 0; x < 16; x++) {
            baseGrid.setCell(x, 0, MaterialId.WALL);
            if (x != 8) {
                baseGrid.setCell(x, 5, MaterialId.WALL);
            }
        }
        for (int y = 6; y < 14; y++) {
            for (int x = 4; x < 12; x++) {
                baseGrid.setCell(x, y, (x + y) % 2 == 0 ? MaterialId.SAND : MaterialId.WATER);
            }
        }
        GridSnapshot initial = baseGrid.snapshot();
        MaterialRegistry registry = MaterialRegistry.createDefault();
        RandomSource random = new EventKeyedRandom();
        long seed = 4242L;
        long tick = 3L;

        // Collect all intents from MaterialRules in forward row-major order
        List<Intent> intents = new ArrayList<>();
        for (int y = 0; y < baseGrid.getHeight(); y++) {
            for (int x = 0; x < baseGrid.getWidth(); x++) {
                int idx = baseGrid.indexUnchecked(x, y);
                byte mat = baseGrid.getCellUnchecked(idx);
                if (mat != MaterialId.AIR && mat != MaterialId.WALL) {
                    int dst = MaterialRules.computeTargetIndex(
                            baseGrid, x, y, idx, mat, tick, seed, random, registry);
                    if (dst != idx) {
                        intents.add(new Intent(idx, dst, random.conflictPriority(seed, tick, idx, dst)));
                    }
                }
            }
        }

        long expectedHash = applyIntentsOnCopy(initial, intents);

        // Reverse traversal order
        List<Intent> reversed = new ArrayList<>(intents);
        Collections.reverse(reversed);
        assertEquals(expectedHash, applyIntentsOnCopy(initial, reversed));

        // 10 random permutation orders
        Random shuffler = new Random(1337L);
        for (int trial = 0; trial < 10; trial++) {
            List<Intent> shuffled = new ArrayList<>(intents);
            Collections.shuffle(shuffled, shuffler);
            assertEquals(expectedHash, applyIntentsOnCopy(initial, shuffled));
        }
    }

    @Test
    void tieBreakingResolvesIdenticalPrioritiesBySmallestSourceIndex() {
        RandomSource constantPriorityRandom = new RandomSource() {
            @Override
            public long nextLong(long seed, long tick, int cellIndex, RandomEventType eventType) {
                return 0L;
            }

            @Override
            public long conflictPriority(long seed, long tick, int sourceIndex, int destIndex) {
                // Force 100% priority collision across all competing movers
                return 0L;
            }
        };

        SimulationGrid grid = new SimulationGrid(5, 3);
        grid.setCell(1, 1, MaterialId.SAND); // index = 6
        grid.setCell(3, 1, MaterialId.WATER); // index = 8
        grid.setCell(2, 1, MaterialId.SAND); // index = 7
        GridSnapshot initial = grid.snapshot();

        int dest = grid.index(2, 0); // index = 2
        List<Intent> orderA = List.of(
                new Intent(grid.index(3, 1), dest, constantPriorityRandom.conflictPriority(1L, 0L, 8, dest)),
                new Intent(grid.index(1, 1), dest, constantPriorityRandom.conflictPriority(1L, 0L, 6, dest)),
                new Intent(grid.index(2, 1), dest, constantPriorityRandom.conflictPriority(1L, 0L, 7, dest))
        );
        List<Intent> orderB = List.of(orderA.get(1), orderA.get(2), orderA.get(0));

        SimulationGrid gridA = new SimulationGrid(5, 3);
        gridA.restore(initial);
        SparseIntentBuffer bufA = new SparseIntentBuffer(gridA.size());
        for (Intent intent : orderA) {
            bufA.propose(intent.src(), intent.dst(), intent.prio());
        }
        assertEquals(grid.index(1, 1), bufA.peekWinnerForDestination(dest));
        bufA.applyAndReset(gridA);

        SimulationGrid gridB = new SimulationGrid(5, 3);
        gridB.restore(initial);
        SparseIntentBuffer bufB = new SparseIntentBuffer(gridB.size());
        for (Intent intent : orderB) {
            bufB.propose(intent.src(), intent.dst(), intent.prio());
        }
        assertEquals(grid.index(1, 1), bufB.peekWinnerForDestination(dest));
        bufB.applyAndReset(gridB);

        assertEquals(StateHasher.hash64(gridA), StateHasher.hash64(gridB));
        assertEquals(MaterialId.SAND, gridA.getCell(2, 0));
        assertEquals(MaterialId.AIR, gridA.getCell(1, 1));
        assertEquals(MaterialId.SAND, gridA.getCell(2, 1));
        assertEquals(MaterialId.WATER, gridA.getCell(3, 1));
    }

    @Test
    void signedLongBoundaryPrioritiesCompareCorrectly() {
        SimulationGrid grid = new SimulationGrid(4, 1);
        grid.setCell(0, 0, MaterialId.SAND);
        grid.setCell(1, 0, MaterialId.WATER);

        SparseIntentBuffer buffer = new SparseIntentBuffer(4);
        buffer.propose(0, 3, Long.MIN_VALUE);
        buffer.propose(1, 3, Long.MAX_VALUE);
        assertEquals(1, buffer.peekWinnerForDestination(3));

        buffer.reset();
        buffer.propose(0, 3, -1L);
        buffer.propose(1, 3, 0L);
        assertEquals(1, buffer.peekWinnerForDestination(3));
    }

    private static long applyIntentsOnCopy(GridSnapshot initial, List<Intent> intents) {
        SimulationGrid grid = new SimulationGrid(initial.getWidth(), initial.getHeight());
        grid.restore(initial);
        SparseIntentBuffer buffer = new SparseIntentBuffer(grid.size());
        for (Intent intent : intents) {
            buffer.propose(intent.src(), intent.dst(), intent.prio());
        }
        buffer.applyAndReset(grid);
        return StateHasher.hash64(grid);
    }
}
