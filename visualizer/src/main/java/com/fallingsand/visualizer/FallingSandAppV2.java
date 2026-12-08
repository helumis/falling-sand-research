package com.fallingsand.visualizer;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;
import com.fallingsand.core.engine.PrimitiveDiagnosticCollector;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.strategy.StrategyType;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import java.awt.HeadlessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class FallingSandAppV2 extends ApplicationAdapter {
    public static final int GRID_WIDTH = 160;
    public static final int GRID_HEIGHT = 90;

    private static final float[] SPEEDS = {1.0f, 5.0f, 15.0f, 30.0f, 60.0f, 120.0f};

    private OrthographicCamera camera;
    private SpriteBatch batch;
    private ShapeRenderer shapes;
    private BitmapFont font;
    private GridRenderer gridRenderer;
    private GridViewport viewport;
    private VisualizerController controller;
    private SimulationClock simulationClock;

    private BrushStroke.Shape brushShape = BrushStroke.Shape.CIRCLE;
    private int brushRadius = 2;
    private Integer dragLastX;
    private Integer dragLastY;
    private boolean middlePanning;
    private int panLastX;
    private int panLastY;

    private boolean showCandidates;
    private boolean showActive;
    private boolean showWakeups;
    private boolean showMoves;
    private boolean showChunks;
    private boolean showProcessedChunks;
    private boolean showGridCoordinates;
    private PrimitiveDiagnosticCollector.DiagnosticSnapshot diagnosticSnapshot;
    private String statusMessage = "";

    @Override
    public void create() {
        camera = new OrthographicCamera();
        camera.setToOrtho(false, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        batch = new SpriteBatch();
        shapes = new ShapeRenderer();
        font = new BitmapFont();
        font.setColor(Color.WHITE);
        gridRenderer = new GridRenderer(GRID_WIDTH, GRID_HEIGHT);
        controller = new VisualizerController(GRID_WIDTH, GRID_HEIGHT, 424242L);
        simulationClock = new SimulationClock();
        updateLayout(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean scrolled(float amountX, float amountY) {
                zoomAtPointer(amountY > 0.0f ? 1.12f : 0.89f);
                return true;
            }
        });
    }

    @Override
    public void resize(int width, int height) {
        camera.setToOrtho(false, width, height);
        updateLayout(width, height);
    }

    private void updateLayout(int width, int height) {
        float gridX = 20.0f;
        float gridY = 70.0f;
        float panelWidth = 280.0f;
        float gridWidth = Math.max(100.0f, width - panelWidth - 40.0f);
        float gridHeight = Math.max(100.0f, height - gridY - 20.0f);
        viewport = new GridViewport(gridX, gridY, gridWidth, gridHeight);
        camera.position.set(width * 0.5f, height * 0.5f, 0.0f);
        camera.zoom = 1.0f;
        camera.update();
    }

    @Override
    public void render() {
        handleKeyboard();
        handleMouse();

        if (!controller.paused()) {
            int ticks = simulationClock.advance(Gdx.graphics.getDeltaTime(), controller.ticksPerSecond());
            for (int i = 0; i < ticks; i++) {
                controller.step();
                refreshDiagnosticSnapshot();
            }
        }

        Gdx.gl.glClearColor(0.025f, 0.030f, 0.040f, 1.0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        gridRenderer.upload(controller.engine().getGrid());

        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        gridRenderer.draw(batch, viewport.worldX(), viewport.worldY(), viewport.worldWidth(), viewport.worldHeight());
        batch.end();

        drawDiagnosticOverlay();
        drawScreenOverlay();
    }

    private void refreshDiagnosticSnapshot() {
        if (controller.diagnosticsEnabled()) {
            diagnosticSnapshot = controller.diagnosticSnapshot();
        } else {
            diagnosticSnapshot = null;
        }
    }

    private void handleKeyboard() {
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) {
            controller.togglePaused();
            simulationClock.reset();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.N)) {
            controller.setPaused(true);
            simulationClock.reset();
            controller.step();
            refreshDiagnosticSnapshot();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            controller.reset();
            simulationClock.reset();
            diagnosticSnapshot = null;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.E)) {
            controller.randomize(424242L, 0.18, 0.12);
            simulationClock.reset();
            refreshDiagnosticSnapshot();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_1)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.AIR);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_2)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.WALL);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_3)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.SAND);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_4)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.WATER);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F1)) setStrategy(StrategyType.FULL_GRID);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F2)) setStrategy(StrategyType.DIRTY_CELL);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F3)) setStrategy(StrategyType.CHUNK_DIRTY);
        if (Gdx.input.isKeyJustPressed(Input.Keys.B)) {
            brushShape = brushShape == BrushStroke.Shape.CIRCLE
                    ? BrushStroke.Shape.SQUARE : BrushStroke.Shape.CIRCLE;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT_BRACKET)) brushRadius = Math.max(0, brushRadius - 1);
        if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT_BRACKET)) brushRadius = Math.min(8, brushRadius + 1);
        if (Gdx.input.isKeyJustPressed(Input.Keys.C)) showGridCoordinates = !showGridCoordinates;
        if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS)) {
            setSpeedIndex(Math.max(0, speedIndex() - 1));
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS)) {
            setSpeedIndex(Math.min(SPEEDS.length - 1, speedIndex() + 1));
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.D)) {
            controller.setDiagnosticsEnabled(!controller.diagnosticsEnabled());
            if (!controller.diagnosticsEnabled()) {
                showCandidates = false;
                showActive = false;
                showWakeups = false;
                showMoves = false;
                showChunks = false;
                showProcessedChunks = false;
                diagnosticSnapshot = null;
            } else {
                refreshDiagnosticSnapshot();
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.S)) openSaveSnapshot();
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) openLoadSnapshot();
        if (Gdx.input.isKeyJustPressed(Input.Keys.V)) showWakeups = !showWakeups;
        if (Gdx.input.isKeyJustPressed(Input.Keys.H)) showProcessedChunks = !showProcessedChunks;
        if (Gdx.input.isKeyJustPressed(Input.Keys.K)) showMoves = !showMoves;
        if (Gdx.input.isKeyJustPressed(Input.Keys.J)) showCandidates = !showCandidates;
        if (Gdx.input.isKeyJustPressed(Input.Keys.X)) showActive = !showActive;
        if (Gdx.input.isKeyJustPressed(Input.Keys.Z)) showChunks = !showChunks;
    }

    private void setStrategy(StrategyType type) {
        controller.setStrategy(type);
        simulationClock.reset();
        diagnosticSnapshot = null;
    }

    private void handleMouse() {
        if (Gdx.input.isButtonPressed(Input.Buttons.MIDDLE)) {
            handlePan();
            return;
        }
        middlePanning = false;

        boolean left = Gdx.input.isButtonPressed(Input.Buttons.LEFT);
        boolean right = Gdx.input.isButtonPressed(Input.Buttons.RIGHT);
        if (!left && !right) {
            dragLastX = null;
            dragLastY = null;
            return;
        }

        GridViewport.GridPoint point = screenToGrid(Gdx.input.getX(), Gdx.input.getY());
        if (point == null) {
            dragLastX = null;
            dragLastY = null;
            return;
        }

        byte material = right ? MaterialId.AIR : controller.selectedMaterial().materialId();
        if (dragLastX == null) {
            BrushStroke.paintBrush(controller, point.x(), point.y(), brushRadius, brushShape, material);
        } else {
            BrushStroke.paintLine(controller, dragLastX, dragLastY,
                    point.x(), point.y(), brushRadius, brushShape, material);
        }
        dragLastX = point.x();
        dragLastY = point.y();
    }

    private GridViewport.GridPoint screenToGrid(int screenX, int screenY) {
        Vector3 world = new Vector3(screenX, screenY, 0.0f);
        camera.unproject(world);
        return viewport.worldToGrid(world.x, world.y, GRID_WIDTH, GRID_HEIGHT);
    }

    private void handlePan() {
        int screenX = Gdx.input.getX();
        int screenY = Gdx.input.getY();
        if (!middlePanning) {
            middlePanning = true;
            panLastX = screenX;
            panLastY = screenY;
            return;
        }
        float dx = screenX - panLastX;
        float dy = screenY - panLastY;
        camera.position.x -= dx * camera.zoom;
        camera.position.y += dy * camera.zoom;
        camera.update();
        panLastX = screenX;
        panLastY = screenY;
    }

    private void zoomAtPointer(float factor) {
        int screenX = Gdx.input.getX();
        int screenY = Gdx.input.getY();
        Vector3 before = new Vector3(screenX, screenY, 0.0f);
        camera.unproject(before);
        camera.zoom = Math.max(0.5f, Math.min(4.0f, camera.zoom * factor));
        camera.update();
        Vector3 after = new Vector3(screenX, screenY, 0.0f);
        camera.unproject(after);
        camera.position.add(before.x - after.x, before.y - after.y, 0.0f);
        camera.update();
    }

    private int speedIndex() {
        int closest = 0;
        float distance = Float.MAX_VALUE;
        for (int i = 0; i < SPEEDS.length; i++) {
            float candidate = Math.abs(SPEEDS[i] - controller.ticksPerSecond());
            if (candidate < distance) {
                distance = candidate;
                closest = i;
            }
        }
        return closest;
    }

    private void setSpeedIndex(int index) {
        controller.setTicksPerSecond(SPEEDS[index]);
        simulationClock.reset();
    }

    private void openSaveSnapshot() {
        String defaultFileName = "falling-sand-t" + controller.engine().getTickCount() + ".fssnap";
        SwingUtilities.invokeLater(() -> {
            try {
                Files.createDirectories(Path.of("experiments", "snapshots"));
                JFileChooser chooser = new JFileChooser(Path.of("experiments", "snapshots").toFile());
                chooser.setDialogTitle("Save Falling Sand Snapshot");
                chooser.setSelectedFile(new java.io.File(defaultFileName));
                if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                    Path path = chooser.getSelectedFile().toPath();
                    if (!path.getFileName().toString().toLowerCase().endsWith(".fssnap")) {
                        path = Path.of(path.toString() + ".fssnap");
                    }
                    Path selectedPath = path;
                    Gdx.app.postRunnable(() -> {
                        try {
                            SnapshotArchive.ArchiveMetadata metadata = controller.saveSnapshot(selectedPath);
                            statusMessage = "Saved: " + selectedPath.getFileName() + " hash=" + metadata.stateHash64();
                        } catch (IOException exception) {
                            statusMessage = "Save failed: " + exception.getMessage();
                        }
                    });
                }
            } catch (IOException | HeadlessException exception) {
                Gdx.app.postRunnable(() -> statusMessage = "Save failed: " + exception.getMessage());
            }
        });
    }

    private void openLoadSnapshot() {
        SwingUtilities.invokeLater(() -> {
            try {
                Files.createDirectories(Path.of("experiments", "snapshots"));
                JFileChooser chooser = new JFileChooser(Path.of("experiments", "snapshots").toFile());
                chooser.setDialogTitle("Load Falling Sand Snapshot");
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    Path selectedPath = chooser.getSelectedFile().toPath();
                    Gdx.app.postRunnable(() -> {
                        try {
                            SnapshotArchive.ArchiveMetadata metadata = controller.loadSnapshot(selectedPath);
                            statusMessage = "Loaded tick=" + metadata.tickCount() + " hash=" + metadata.stateHash64();
                            diagnosticSnapshot = null;
                        } catch (IOException exception) {
                            statusMessage = "Load failed: " + exception.getMessage();
                        }
                    });
                }
            } catch (IOException | HeadlessException exception) {
                Gdx.app.postRunnable(() -> statusMessage = "Load failed: " + exception.getMessage());
            }
        });
    }

    private void drawDiagnosticOverlay() {
        if (!controller.diagnosticsEnabled() || diagnosticSnapshot == null) return;

        float cellWidth = viewport.worldWidth() / GRID_WIDTH;
        float cellHeight = viewport.worldHeight() / GRID_HEIGHT;
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (showCandidates) {
            shapes.setColor(1.0f, 0.25f, 0.25f, 0.20f);
            for (int index : diagnosticSnapshot.candidateCells()) drawCell(index, cellWidth, cellHeight);
        }
        if (showActive) {
            shapes.setColor(0.20f, 0.85f, 1.0f, 0.45f);
            for (int index : diagnosticSnapshot.activeCells()) drawCell(index, cellWidth, cellHeight);
        }
        if (showWakeups) {
            shapes.setColor(1.0f, 0.85f, 0.15f, 0.55f);
            for (int index : diagnosticSnapshot.wakeupCells()) drawCell(index, cellWidth, cellHeight);
        }
        if (showMoves) {
            shapes.setColor(0.20f, 1.0f, 0.35f, 0.55f);
            for (int index : diagnosticSnapshot.moveDestinations()) drawCell(index, cellWidth, cellHeight);
        }
        shapes.end();

        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(1.0f, 1.0f, 1.0f, 0.12f);
        for (int chunkX = 32; chunkX < GRID_WIDTH; chunkX += 32) {
            shapes.line(viewport.worldX() + chunkX * cellWidth, viewport.worldY(),
                    viewport.worldX() + chunkX * cellWidth, viewport.worldY() + viewport.worldHeight());
        }
        for (int chunkY = 32; chunkY < GRID_HEIGHT; chunkY += 32) {
            shapes.line(viewport.worldX(), viewport.worldY() + chunkY * cellHeight,
                    viewport.worldX() + viewport.worldWidth(), viewport.worldY() + chunkY * cellHeight);
        }
        if (showProcessedChunks) {
            shapes.setColor(1.0f, 0.65f, 0.10f, 0.55f);
            for (int chunkId : diagnosticSnapshot.processedChunks()) drawChunk(chunkId, 32, cellWidth, cellHeight);
        }
        if (showChunks) {
            shapes.setColor(0.15f, 0.95f, 0.55f, 0.75f);
            for (int chunkId : diagnosticSnapshot.activeChunks()) drawChunk(chunkId, 32, cellWidth, cellHeight);
        }
        shapes.end();
    }

    private void drawCell(int index, float cellWidth, float cellHeight) {
        int x = index % GRID_WIDTH;
        int y = index / GRID_WIDTH;
        shapes.rect(viewport.worldX() + x * cellWidth,
                viewport.worldY() + y * cellHeight, cellWidth, cellHeight);
    }

    private void drawChunk(int chunkId, int chunkSize, float cellWidth, float cellHeight) {
        int chunkCols = (GRID_WIDTH + chunkSize - 1) / chunkSize;
        int chunkX = chunkId % chunkCols;
        int chunkY = chunkId / chunkCols;
        int startX = chunkX * chunkSize;
        int startY = chunkY * chunkSize;
        int width = Math.min(chunkSize, GRID_WIDTH - startX);
        int height = Math.min(chunkSize, GRID_HEIGHT - startY);
        shapes.rect(viewport.worldX() + startX * cellWidth,
                viewport.worldY() + startY * cellHeight,
                width * cellWidth, height * cellHeight);
    }

    private void drawScreenOverlay() {
        int width = Gdx.graphics.getWidth();
        int height = Gdx.graphics.getHeight();
        batch.setProjectionMatrix(batch.getProjectionMatrix().setToOrtho2D(0.0f, 0.0f, width, height));
        batch.begin();
        font.setColor(Color.WHITE);
        font.draw(batch, "D=diag J=candidate X=active V=wakeup K=moves Z/H=chunks C=coords S=save L=load", 20.0f, height - 20.0f);
        font.draw(batch, "Tick=" + controller.engine().getTickCount()
                + " FPS=" + Gdx.graphics.getFramesPerSecond()
                + " Tick=" + controller.lastMetrics().getTickTimeNs() / 1000.0 + "us",
                20.0f, height - 45.0f);
        font.draw(batch, "Brush=" + controller.selectedMaterial() + " " + brushShape + " r=" + brushRadius,
                20.0f, height - 70.0f);
        font.draw(batch, "Strategy=" + controller.strategyType() + " Speed=" + (int) controller.ticksPerSecond()
                + " Diagnostics=" + controller.diagnosticsEnabled(),
                20.0f, height - 95.0f);
        font.draw(batch, "Initial=" + controller.initialSnapshotHash()
                + " Current=" + controller.currentGridHash(),
                20.0f, height - 120.0f);
        if (!statusMessage.isEmpty()) font.draw(batch, statusMessage, 20.0f, 30.0f);
        batch.end();

        if (showGridCoordinates) {
            GridViewport.GridPoint point = screenToGrid(Gdx.input.getX(), Gdx.input.getY());
            if (point != null) {
                batch.begin();
                font.draw(batch, "Grid=" + point.x() + "," + point.y(), 20.0f, 55.0f);
                batch.end();
            }
        }
    }

    @Override
    public void dispose() {
        gridRenderer.close();
        batch.dispose();
        shapes.dispose();
        font.dispose();
    }
}
