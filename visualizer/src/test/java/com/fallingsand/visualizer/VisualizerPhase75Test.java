package com.fallingsand.visualizer;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.StrategyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisualizerPhase75Test {
    @TempDir
    Path tempDirectory;

    @Test
    void viewportMapsYUpCoordinatesAndRejectsOutside() {
        GridViewport viewport = new GridViewport(20.0f, 70.0f, 960.0f, 540.0f);
        GridViewport.GridPoint bottomLeft = viewport.worldToGrid(20.0f, 70.0f, 160, 90);
        GridViewport.GridPoint topRight = viewport.worldToGrid(979.0f, 609.0f, 160, 90);
        assertEquals(0, bottomLeft.x());
        assertEquals(0, bottomLeft.y());
        assertEquals(159, topRight.x());
        assertEquals(89, topRight.y());
        assertEquals(null, viewport.worldToGrid(19.0f, 70.0f, 160, 90));
        assertEquals(null, viewport.worldToGrid(980.0f, 610.0f, 160, 90));
    }

    @Test
    void cameraPanAndZoomRoundTripKeepsGridCoordinatesStable() {
        GdxNativesLoader.load();
        int screenWidth = 1280;
        int screenHeight = 720;
        OrthographicCamera camera = new OrthographicCamera();
        camera.setToOrtho(false, screenWidth, screenHeight);
        camera.position.set(713.0f, 392.0f, 0.0f);
        camera.zoom = 1.65f;
        camera.update();
        GridViewport viewport = new GridViewport(20.0f, 70.0f, 960.0f, 540.0f);

        for (GridViewport.GridPoint expected : new GridViewport.GridPoint[]{
                new GridViewport.GridPoint(0, 0),
                new GridViewport.GridPoint(159, 89),
                new GridViewport.GridPoint(37, 61)
        }) {
            float worldX = viewport.worldX() + (expected.x() + 0.5f) * viewport.worldWidth() / 160.0f;
            float worldY = viewport.worldY() + (expected.y() + 0.5f) * viewport.worldHeight() / 90.0f;
                Vector3 screen = new Vector3(worldX, worldY, 0.0f).prj(camera.combined);
                screen.x = (screen.x + 1.0f) * screenWidth * 0.5f;
                screen.y = (1.0f - screen.y) * screenHeight * 0.5f;
                screen.x = screen.x * 2.0f / screenWidth - 1.0f;
                screen.y = (screenHeight - screen.y) * 2.0f / screenHeight - 1.0f;
                screen.z = screen.z * 2.0f - 1.0f;
                Vector3 restoredWorld = screen.prj(new Matrix4(camera.combined).inv());
            assertEquals(expected, viewport.worldToGrid(restoredWorld.x, restoredWorld.y, 160, 90));
        }
    }

    @Test
    void continuousBrushRasterLineHasNoGaps() {
        java.util.List<GridViewport.GridPoint> diagonal = new java.util.ArrayList<>();
        BrushStroke.rasterLine(1, 1, 30, 20,
                (x, y) -> diagonal.add(new GridViewport.GridPoint(x, y)));
        assertEquals(30, diagonal.size());
        for (int i = 1; i < diagonal.size(); i++) {
            GridViewport.GridPoint previous = diagonal.get(i - 1);
            GridViewport.GridPoint current = diagonal.get(i);
            assertTrue(Math.abs(current.x() - previous.x()) <= 1);
            assertTrue(Math.abs(current.y() - previous.y()) <= 1);
            assertTrue(current.x() != previous.x() || current.y() != previous.y());
        }

        int[] seen = new int[40 * 40];
        int eastWestCount = 0;
        BrushStroke.rasterLine(2, 5, 35, 5,
                (x, y) -> seen[y * 40 + x]++);
        eastWestCount = 0;
        for (int x = 2; x <= 35; x++) eastWestCount += seen[5 * 40 + x] > 0 ? 1 : 0;
        assertEquals(34, eastWestCount);
    }

    @Test
    void brushShapeAndRadiusAreDeterministic() {
        VisualizerController controller = new VisualizerController(20, 20, 1L);
        BrushStroke.paintBrush(controller, 10, 10, 1, BrushStroke.Shape.CIRCLE,
                MaterialId.SAND);
        assertEquals(MaterialId.SAND, controller.engine().getGrid().getCell(10, 10));
        assertEquals(MaterialId.SAND, controller.engine().getGrid().getCell(10, 11));
        assertEquals(MaterialId.AIR, controller.engine().getGrid().getCell(8, 8));

        BrushStroke.paintBrush(controller, 10, 10, 1, BrushStroke.Shape.SQUARE,
                MaterialId.WATER);
        assertEquals(MaterialId.WATER, controller.engine().getGrid().getCell(9, 9));
        assertEquals(MaterialId.WATER, controller.engine().getGrid().getCell(11, 11));
    }

    @Test
    void simulationClockDoesNotLeakPausedAccumulatorAndSupportsSingleTickController() {
        SimulationClock clock = new SimulationClock();
        assertEquals(0, clock.advance(0.010f, 30.0f));
        assertEquals(1, clock.advance(0.040f, 30.0f));
        clock.reset();
        assertEquals(0.0f, clock.accumulator(), 0.0001f);
        assertEquals(20, clock.advance(5.0f, 120.0f));
        assertEquals(0.0f, clock.accumulator(), 0.0001f);
        assertEquals(1, clock.advance(1.0f / 120.0f, 120.0f));

        VisualizerController controller = new VisualizerController(8, 8, 5L);
        controller.setPaused(true);
        controller.step();
        assertEquals(1L, controller.engine().getTickCount());
    }

    @Test
    void snapshotSaveLoadRestorePreservesGridTickSeedHashAndFailureIsAtomic() throws Exception {
        VisualizerController controller = new VisualizerController(12, 12, 777L);
        controller.paint(5, 6, MaterialId.SAND);
        controller.paint(6, 6, MaterialId.WATER);
        controller.step();

        GridSnapshot before = controller.engine().snapshot();
        byte[] beforeBytes = before.toByteArray();
        long beforeHash = StateHasher.hash64(before);
        Path archive = tempDirectory.resolve("visualizer.fssnap");
        SnapshotArchive.ArchiveMetadata metadata = controller.saveSnapshot(archive);
        assertEquals(before.getTickCount(), metadata.tickCount());
        assertEquals(beforeHash, metadata.stateHash64());

        controller.paint(3, 3, MaterialId.WALL);
        byte[] changedBytes = new byte[beforeBytes.length];
        controller.engine().getGrid().copyCellsInto(changedBytes);
        assertFalse(java.util.Arrays.equals(beforeBytes, changedBytes));

        SnapshotArchive.ArchiveMetadata loaded = controller.loadSnapshot(archive);
        assertEquals(metadata.tickCount(), loaded.tickCount());
        assertEquals(metadata.stateHash64(), loaded.stateHash64());
        assertEquals(metadata.seed(), loaded.seed());
        assertEquals(metadata.stateHash64(), controller.initialSnapshotHash());
        byte[] restored = new byte[beforeBytes.length];
        controller.engine().getGrid().copyCellsInto(restored);
        assertArrayEquals(beforeBytes, restored);

        controller.engine().step(25);
        long continuedHash = StateHasher.hash64(controller.engine().snapshot());
        long continuedTickCount = controller.engine().getTickCount();
        controller.loadSnapshot(archive);
        controller.engine().step(25);
        assertEquals(continuedTickCount, controller.engine().getTickCount());
        assertEquals(continuedHash, StateHasher.hash64(controller.engine().snapshot()));

        controller.paint(9, 9, MaterialId.SAND);
        Path bad = tempDirectory.resolve("bad.fssnap");
        Files.write(bad, new byte[]{1, 2, 3});
        byte[] atomicBefore = new byte[restored.length];
        controller.engine().getGrid().copyCellsInto(atomicBefore);
        long atomicTickCount = controller.engine().getTickCount();
        long atomicSeed = controller.engine().getSeed();
        long atomicHash = controller.currentGridHash();
        assertThrows(java.io.IOException.class, () -> controller.loadSnapshot(bad));
        byte[] atomicAfter = new byte[restored.length];
        controller.engine().getGrid().copyCellsInto(atomicAfter);
        assertArrayEquals(atomicBefore, atomicAfter);
        assertEquals(atomicTickCount, controller.engine().getTickCount());
        assertEquals(atomicSeed, controller.engine().getSeed());
        assertEquals(atomicHash, controller.currentGridHash());
    }

    @Test
    void strategySwitchPreservesGridAndDiagnosticToggleDoesNotChangeState() {
        VisualizerController offController = new VisualizerController(16, 16, 88L);
        VisualizerController onController = new VisualizerController(16, 16, 88L);
        offController.paint(8, 8, MaterialId.SAND);
        onController.paint(8, 8, MaterialId.SAND);

        offController.setStrategy(StrategyType.DIRTY_CELL);
        onController.setStrategy(StrategyType.DIRTY_CELL);
        onController.setDiagnosticsEnabled(true);

        for (int i = 0; i < 20; i++) {
            offController.step();
            onController.step();
        }

        byte[] off = new byte[16 * 16];
        byte[] on = new byte[16 * 16];
        offController.engine().getGrid().copyCellsInto(off);
        onController.engine().getGrid().copyCellsInto(on);
        assertArrayEquals(off, on);

        long tickBeforeSwitches = onController.engine().getTickCount();
        long seedBeforeSwitches = onController.engine().getSeed();
        byte[] beforeSwitch = new byte[16 * 16];
        onController.engine().getGrid().copyCellsInto(beforeSwitch);
        for (StrategyType type : new StrategyType[]{
            StrategyType.CHUNK_DIRTY, StrategyType.FULL_GRID,
            StrategyType.DIRTY_CELL, StrategyType.CHUNK_DIRTY
        }) {
            onController.setStrategy(type);
            byte[] afterSwitch = new byte[16 * 16];
            onController.engine().getGrid().copyCellsInto(afterSwitch);
            assertArrayEquals(beforeSwitch, afterSwitch);
            assertEquals(tickBeforeSwitches, onController.engine().getTickCount());
            assertEquals(seedBeforeSwitches, onController.engine().getSeed());
        }

        assertNotEquals(null, onController.diagnosticSnapshot());
        onController.setDiagnosticsEnabled(false);
        assertTrue(onController.diagnosticSnapshot() == null);
    }
}
