package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LongRunningInvariantTest {

    @Test
    void longRunningMixedSimulationConservesAllMaterialsAndValidBounds() {
        int width = 64;
        int height = 64;
        SimulationEngine engine = new SimulationEngine(width, height, 20261204L);

        // Build enclosed chamber with staggered walls, sand piles, and water reservoirs
        for (int x = 0; x < width; x++) {
            engine.setCell(x, 0, MaterialId.WALL);
            engine.setCell(x, height - 1, MaterialId.WALL);
        }
        for (int y = 0; y < height; y++) {
            engine.setCell(0, y, MaterialId.WALL);
            engine.setCell(width - 1, y, MaterialId.WALL);
        }
        for (int x = 8; x < 42; x++) {
            engine.setCell(x, 40, MaterialId.WALL);
        }
        for (int x = 22; x < 56; x++) {
            engine.setCell(x, 22, MaterialId.WALL);
        }

        for (int y = 44; y < 60; y++) {
            for (int x = 6; x < 58; x++) {
                if ((x * 7 + y * 13) % 5 == 0) {
                    engine.setCell(x, y, MaterialId.SAND);
                } else if ((x * 11 + y * 3) % 5 == 1) {
                    engine.setCell(x, y, MaterialId.WATER);
                }
            }
        }

        int[] initialCounts = countAllMaterials(engine.getGrid());
        int totalCells = width * height;
        assertEquals(totalCells,
                initialCounts[MaterialId.AIR]
                        + initialCounts[MaterialId.WALL]
                        + initialCounts[MaterialId.SAND]
                        + initialCounts[MaterialId.WATER]);

        int ticks = 2500;
        for (int t = 0; t < ticks; t++) {
            TickMetrics metrics = engine.step();
            assertEquals(totalCells, metrics.getCandidateCells());
            assertTrue(metrics.getChangedCells() >= 0 && metrics.getChangedCells() <= metrics.getActiveCells());

            int[] currentCounts = countAllMaterials(engine.getGrid());
            assertEquals(initialCounts[MaterialId.AIR], currentCounts[MaterialId.AIR], "AIR count drifted at tick " + t);
            assertEquals(initialCounts[MaterialId.WALL], currentCounts[MaterialId.WALL], "WALL count drifted at tick " + t);
            assertEquals(initialCounts[MaterialId.SAND], currentCounts[MaterialId.SAND], "SAND count drifted at tick " + t);
            assertEquals(initialCounts[MaterialId.WATER], currentCounts[MaterialId.WATER], "WATER count drifted at tick " + t);
        }
    }

    private static int[] countAllMaterials(SimulationGrid grid) {
        int[] counts = new int[MaterialId.BUILTIN_COUNT];
        int size = grid.size();
        for (int i = 0; i < size; i++) {
            byte mat = grid.getCellUnchecked(i);
            assertTrue(MaterialId.isBuiltin(mat), "Illegal material ID encountered: " + mat);
            counts[mat]++;
        }
        return counts;
    }
}
