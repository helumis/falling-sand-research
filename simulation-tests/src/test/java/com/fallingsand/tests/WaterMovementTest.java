package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.material.MaterialId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterMovementTest {

    @Test
    void waterFallsStraightDownAndSlidesDiagonally() {
        SimulationEngine engine = new SimulationEngine(5, 5, 7L);
        engine.setCell(2, 3, MaterialId.WATER);
        engine.setCell(2, 0, MaterialId.WALL);
        engine.setCell(1, 0, MaterialId.WALL);

        engine.step(2); // (2,3) -> (2,2) -> (2,1)
        assertEquals(MaterialId.WATER, engine.getCell(2, 1));

        engine.step(); // blocked at (2,0) and (1,0), slides to (3,0)
        assertEquals(MaterialId.WATER, engine.getCell(3, 0));
    }

    @Test
    void waterSpreadsHorizontallyWithinDispersionLimit() {
        SimulationEngine engine = new SimulationEngine(25, 4, 123L);
        for (int x = 0; x < 25; x++) {
            engine.setCell(x, 0, MaterialId.WALL);
        }
        int startX = 12;
        engine.setCell(startX, 1, MaterialId.WATER);
        int maxDispersion = engine.getRegistry().get(MaterialId.WATER).dispersionRate();

        TickMetrics metrics = engine.step();
        assertEquals(1, metrics.getChangedCells());

        int foundX = -1;
        for (int x = 0; x < 25; x++) {
            if (engine.getCell(x, 1) == MaterialId.WATER) {
                foundX = x;
                break;
            }
        }
        assertTrue(foundX >= 0 && foundX != startX, "Water should have spread horizontally");
        assertTrue(Math.abs(foundX - startX) <= maxDispersion,
                "Horizontal dispersion must not exceed dispersionRate");
    }

    @Test
    void waterFlowsTowardDropWithinDispersionLimit() {
        SimulationEngine engine = new SimulationEngine(15, 4, 99L);
        // Ledge at y=1 except hole at x=10; wall blocking left at x=4
        for (int x = 0; x < 15; x++) {
            if (x != 10) {
                engine.setCell(x, 1, MaterialId.WALL);
            }
        }
        engine.setCell(4, 2, MaterialId.WALL);
        // Water at x=7, drop at x=10 (distance 3 <= dispersionRate 5)
        engine.setCell(7, 2, MaterialId.WATER);

        engine.step();
        assertEquals(MaterialId.WATER, engine.getCell(10, 2));

        engine.step();
        assertEquals(MaterialId.WATER, engine.getCell(10, 1));
    }

    @Test
    void waterSettlesCompletelyInsideWalledBasin() {
        SimulationEngine engine = new SimulationEngine(6, 5, 11L);
        for (int x = 0; x < 6; x++) {
            engine.setCell(x, 0, MaterialId.WALL);
        }
        for (int y = 0; y < 5; y++) {
            engine.setCell(0, y, MaterialId.WALL);
            engine.setCell(5, y, MaterialId.WALL);
        }
        // Fill row y=1 completely with water
        for (int x = 1; x <= 4; x++) {
            engine.setCell(x, 1, MaterialId.WATER);
        }

        TickMetrics metrics = engine.step();
        assertEquals(0, metrics.getChangedCells());
    }
}
