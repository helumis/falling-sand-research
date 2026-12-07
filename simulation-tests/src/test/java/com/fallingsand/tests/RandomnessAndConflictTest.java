package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.random.RandomEventType;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RandomnessAndConflictTest {

    @Test
    void eventKeyedRandomIsOrderIndependent() {
        EventKeyedRandom random = new EventKeyedRandom();
        long a1 = random.nextLong(12345L, 10L, 42, RandomEventType.SAND_DIAGONAL_CHOICE);
        long b1 = random.nextLong(12345L, 10L, 99, RandomEventType.WATER_HORIZONTAL_CHOICE);

        // Call in reverse order
        long b2 = random.nextLong(12345L, 10L, 99, RandomEventType.WATER_HORIZONTAL_CHOICE);
        long a2 = random.nextLong(12345L, 10L, 42, RandomEventType.SAND_DIAGONAL_CHOICE);

        assertEquals(a1, a2);
        assertEquals(b1, b2);
    }

    @Test
    void conflictResolutionConservesMaterialsAndIsDeterministicAcrossRuns() {
        SimulationEngine engineA = buildConflictScenario(98765L);
        SimulationEngine engineB = buildConflictScenario(98765L);
        GridSnapshot initial = engineA.snapshot();

        int initialSand = countMaterial(initial, MaterialId.SAND);
        int initialWater = countMaterial(initial, MaterialId.WATER);

        engineA.step(20);
        engineB.step(20);

        assertEquals(StateHasher.hash64(engineA.getGrid()), StateHasher.hash64(engineB.getGrid()));
        assertEquals(initialSand, countMaterial(engineA.snapshot(), MaterialId.SAND));
        assertEquals(initialWater, countMaterial(engineA.snapshot(), MaterialId.WATER));
    }

    private static SimulationEngine buildConflictScenario(long seed) {
        SimulationEngine engine = new SimulationEngine(9, 9, seed);
        // Funnel with competing sand and water cells targeting shared center gap
        for (int x = 0; x < 9; x++) {
            engine.setCell(x, 0, MaterialId.WALL);
            if (x != 4) {
                engine.setCell(x, 3, MaterialId.WALL);
            }
        }
        engine.setCell(3, 4, MaterialId.SAND);
        engine.setCell(5, 4, MaterialId.SAND);
        engine.setCell(4, 5, MaterialId.WATER);
        engine.setCell(2, 4, MaterialId.WATER);
        engine.setCell(6, 4, MaterialId.WATER);
        return engine;
    }

    private static int countMaterial(GridSnapshot snapshot, byte materialId) {
        int count = 0;
        for (int y = 0; y < snapshot.getHeight(); y++) {
            for (int x = 0; x < snapshot.getWidth(); x++) {
                if (snapshot.getCell(x, y) == materialId) {
                    count++;
                }
            }
        }
        return count;
    }
}
