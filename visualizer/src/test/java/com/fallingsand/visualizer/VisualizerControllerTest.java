package com.fallingsand.visualizer;

import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.strategy.StrategyType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisualizerControllerTest {

    @Test
    void paintsEraseResetAndRandomizesWithoutExposingGridMutationInternals() {
        VisualizerController controller = new VisualizerController(20, 12, 1234L);

        controller.paintSelected(5, 6);
        assertEquals(MaterialId.SAND, controller.engine().getGrid().getCell(5, 6));

        controller.setSelectedMaterial(VisualizerController.MaterialBrush.WATER);
        controller.paintSelected(6, 6);
        assertEquals(MaterialId.WATER, controller.engine().getGrid().getCell(6, 6));

        controller.paint(6, 6, MaterialId.AIR);
        assertEquals(MaterialId.AIR, controller.engine().getGrid().getCell(6, 6));

        controller.paint(0, 0, MaterialId.WALL);
        controller.reset();
        assertEquals(MaterialId.AIR, controller.engine().getGrid().getCell(0, 0));
        assertEquals(0L, controller.engine().getTickCount());

        controller.randomize(42L, 0.20, 0.10);
        int sand = 0;
        int water = 0;
        for (int y = 0; y < 12; y++) {
            for (int x = 0; x < 20; x++) {
                byte material = controller.engine().getGrid().getCell(x, y);
                if (material == MaterialId.SAND) sand++;
                if (material == MaterialId.WATER) water++;
            }
        }
        assertTrue(sand > 0);
        assertTrue(water > 0);
        assertTrue(sand + water <= 20 * 12);
    }

    @Test
    void supportsPauseStepSpeedAndStrategySwitching() {
        VisualizerController controller = new VisualizerController(20, 12, 9L);
        assertFalse(controller.paused());

        controller.togglePaused();
        assertTrue(controller.paused());
        controller.togglePaused();
        assertFalse(controller.paused());

        controller.step();
        assertEquals(1L, controller.engine().getTickCount());

        controller.setTicksPerSecond(60.0f);
        assertEquals(60.0f, controller.ticksPerSecond(), 0.001f);

        assertEquals(StrategyType.FULL_GRID, controller.strategyType());
        controller.cycleStrategy();
        assertEquals(StrategyType.DIRTY_CELL, controller.strategyType());
        controller.cycleStrategy();
        assertEquals(StrategyType.CHUNK_DIRTY, controller.strategyType());
        controller.cycleStrategy();
        assertEquals(StrategyType.FULL_GRID, controller.strategyType());
    }

    @Test
    void ignoresOutOfBoundsPainting() {
        VisualizerController controller = new VisualizerController(8, 8, 1L);
        controller.paint(-1, 0, MaterialId.WALL);
        controller.paint(8, 0, MaterialId.WALL);
        controller.paint(0, -1, MaterialId.SAND);
        controller.paint(0, 8, MaterialId.WATER);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                assertEquals(MaterialId.AIR, controller.engine().getGrid().getCell(x, y));
            }
        }
    }
}
