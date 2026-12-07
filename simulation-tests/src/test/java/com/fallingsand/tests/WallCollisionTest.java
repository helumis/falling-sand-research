package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.material.MaterialId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WallCollisionTest {

    @Test
    void wallRemainsStaticAndBlocksMovableMaterials() {
        SimulationEngine engine = new SimulationEngine(5, 5, 1L);
        // Suspended wall platform
        engine.setCell(1, 2, MaterialId.WALL);
        engine.setCell(2, 2, MaterialId.WALL);
        engine.setCell(3, 2, MaterialId.WALL);

        // Sand above middle of platform with walls at sides to block diagonal escape
        engine.setCell(1, 3, MaterialId.WALL);
        engine.setCell(3, 3, MaterialId.WALL);
        engine.setCell(2, 3, MaterialId.SAND);

        engine.step(5);
        TickMetrics metrics = engine.getLastTickMetrics();
        assertEquals(0, metrics.getChangedCells());
        assertEquals(MaterialId.WALL, engine.getCell(2, 2));
        assertEquals(MaterialId.SAND, engine.getCell(2, 3));
        assertEquals(MaterialId.AIR, engine.getCell(2, 1));
    }
}
