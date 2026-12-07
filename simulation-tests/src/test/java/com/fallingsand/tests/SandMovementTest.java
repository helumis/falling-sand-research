package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.material.MaterialId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SandMovementTest {

    @Test
    void sandFallsStraightDownToFloor() {
        SimulationEngine engine = new SimulationEngine(5, 6, 42L);
        engine.setCell(2, 4, MaterialId.SAND);

        engine.step(4);

        assertEquals(MaterialId.AIR, engine.getCell(2, 4));
        assertEquals(MaterialId.SAND, engine.getCell(2, 0));

        // Additional ticks keep sand resting on bottom boundary
        TickMetrics settled = engine.step();
        assertEquals(0, settled.getChangedCells());
        assertEquals(MaterialId.SAND, engine.getCell(2, 0));
    }

    @Test
    void sandSlidesDiagonallyWhenBlockedBelow() {
        SimulationEngine engine = new SimulationEngine(5, 5, 42L);
        engine.setCell(2, 0, MaterialId.WALL);
        engine.setCell(3, 0, MaterialId.WALL);
        engine.setCell(2, 1, MaterialId.SAND);

        // Directly below (2, 0) is WALL, right-below (3, 0) is WALL, only left-below (1, 0) is AIR
        TickMetrics metrics = engine.step();
        assertEquals(1, metrics.getChangedCells());
        assertEquals(MaterialId.AIR, engine.getCell(2, 1));
        assertEquals(MaterialId.SAND, engine.getCell(1, 0));
    }

    @Test
    void sandDoesNotSwapWithWaterInPhaseOne() {
        SimulationEngine engine = new SimulationEngine(3, 4, 42L);
        // Bounded walls on left and right, water on floor, sand directly above water
        for (int y = 0; y < 4; y++) {
            engine.setCell(0, y, MaterialId.WALL);
            engine.setCell(2, y, MaterialId.WALL);
        }
        engine.setCell(1, 0, MaterialId.WATER);
        engine.setCell(1, 1, MaterialId.SAND);

        TickMetrics metrics = engine.step();
        assertEquals(0, metrics.getChangedCells());
        assertEquals(MaterialId.SAND, engine.getCell(1, 1));
        assertEquals(MaterialId.WATER, engine.getCell(1, 0));
    }
}
