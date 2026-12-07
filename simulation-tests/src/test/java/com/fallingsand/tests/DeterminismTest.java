package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.random.RandomEventType;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeterminismTest {

    @Test
    void sameSeedProducesIdenticalStateAcrossRuns() {
        SimulationEngine engineA = createMixedWorld(32, 32, 2026L);
        SimulationEngine engineB = createMixedWorld(32, 32, 2026L);

        engineA.step(250);
        engineB.step(250);

        assertEquals(StateHasher.hash64(engineA.getGrid()), StateHasher.hash64(engineB.getGrid()));
        assertEquals(StateHasher.sha256(engineA.snapshot()), StateHasher.sha256(engineB.snapshot()));
    }

    @Test
    void differentSeedsProduceDistinctRandomStreamsAndDivergeOnStochasticChoices() {
        EventKeyedRandom random = new EventKeyedRandom();
        boolean sawDifferenceInRandom = false;
        for (int i = 0; i < 32; i++) {
            long r1 = random.nextLong(100L, 0L, i, RandomEventType.SAND_DIAGONAL_CHOICE);
            long r2 = random.nextLong(999L, 0L, i, RandomEventType.SAND_DIAGONAL_CHOICE);
            if (r1 != r2) {
                sawDifferenceInRandom = true;
                break;
            }
        }
        assertTrue(sawDifferenceInRandom, "Different seeds should produce distinct random values");

        // Construct a scenario with many symmetric diagonal/horizontal choices
        boolean sawDivergentWorld = false;
        for (long altSeed = 1L; altSeed <= 10L; altSeed++) {
            SimulationEngine base = createStochasticSymmetricWorld(100L);
            SimulationEngine alt = createStochasticSymmetricWorld(100L + altSeed);
            base.step(60);
            alt.step(60);
            if (StateHasher.hash64(base.getGrid()) != StateHasher.hash64(alt.getGrid())) {
                sawDivergentWorld = true;
                break;
            }
        }
        assertTrue(sawDivergentWorld, "Different seeds should affect stochastic simulation outcomes");
    }

    @Test
    void crossTickDeterminismMatchesAtEveryTick() {
        int ticks = 200;
        SimulationEngine engineA = createMixedWorld(24, 24, 55555L);
        SimulationEngine engineB = createMixedWorld(24, 24, 55555L);

        long[] hashesA = new long[ticks];
        long[] hashesB = new long[ticks];

        for (int t = 0; t < ticks; t++) {
            engineA.step();
            engineB.step();
            hashesA[t] = StateHasher.hash64(engineA.getGrid());
            hashesB[t] = StateHasher.hash64(engineB.getGrid());
        }

        assertArrayEquals(hashesA, hashesB);
    }

    @Test
    void snapshotRestoreDeterminismMatchesPostSnapshotContinuation() {
        int preSnapshotTicks = 45;
        int postSnapshotTicks = 120;

        SimulationEngine engine = createMixedWorld(28, 28, 88888L);
        engine.step(preSnapshotTicks);

        GridSnapshot midSnapshot = engine.snapshot();
        assertEquals(preSnapshotTicks, midSnapshot.getTickCount());

        long[] expectedHashes = new long[postSnapshotTicks];
        for (int t = 0; t < postSnapshotTicks; t++) {
            engine.step();
            expectedHashes[t] = StateHasher.hash64(engine.getGrid());
        }
        String expectedSha = StateHasher.sha256(engine.snapshot());

        // Restore mid-run snapshot and re-execute the exact same postSnapshotTicks
        engine.restore(midSnapshot);
        assertEquals(preSnapshotTicks, engine.getTickCount());
        assertNotEquals(expectedHashes[postSnapshotTicks - 1], StateHasher.hash64(engine.getGrid()));

        long[] actualHashes = new long[postSnapshotTicks];
        for (int t = 0; t < postSnapshotTicks; t++) {
            engine.step();
            actualHashes[t] = StateHasher.hash64(engine.getGrid());
        }

        assertArrayEquals(expectedHashes, actualHashes);
        assertEquals(expectedSha, StateHasher.sha256(engine.snapshot()));
    }

    private static SimulationEngine createMixedWorld(int width, int height, long seed) {
        SimulationEngine engine = new SimulationEngine(width, height, seed);
        for (int x = 0; x < width; x++) {
            engine.setCell(x, 0, MaterialId.WALL);
        }
        for (int y = 0; y < height; y++) {
            engine.setCell(0, y, MaterialId.WALL);
            engine.setCell(width - 1, y, MaterialId.WALL);
        }
        // Funnel shelf with gap in center
        int shelfY = height / 2;
        for (int x = 2; x < width - 2; x++) {
            if (Math.abs(x - width / 2) > 1) {
                engine.setCell(x, shelfY, MaterialId.WALL);
            }
        }
        for (int y = shelfY + 2; y < height - 2; y++) {
            for (int x = 3; x < width - 3; x++) {
                if ((x + y) % 3 == 0) {
                    engine.setCell(x, y, MaterialId.SAND);
                } else if ((x + y) % 3 == 1) {
                    engine.setCell(x, y, MaterialId.WATER);
                }
            }
        }
        return engine;
    }

    private static SimulationEngine createStochasticSymmetricWorld(long seed) {
        SimulationEngine engine = new SimulationEngine(21, 21, seed);
        for (int x = 0; x < 21; x++) {
            engine.setCell(x, 0, MaterialId.WALL);
        }
        // Single-cell pegs that force symmetric diagonal choices
        for (int y = 2; y <= 12; y += 2) {
            engine.setCell(10, y, MaterialId.WALL);
        }
        for (int y = 14; y <= 19; y++) {
            engine.setCell(10, y, MaterialId.SAND);
            engine.setCell(9, y, MaterialId.WATER);
            engine.setCell(11, y, MaterialId.WATER);
        }
        return engine;
    }
}
