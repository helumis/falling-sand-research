package com.fallingsand.visualizer;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.fallingsand.core.strategy.StrategyType;

public final class FallingSandApp extends ApplicationAdapter {
    public static final int GRID_WIDTH = 160;
    public static final int GRID_HEIGHT = 90;

    private static final float GRID_X = 20.0f;
    private static final float GRID_Y = 90.0f;
    private static final float GRID_WIDTH_PX = 960.0f;
    private static final float GRID_HEIGHT_PX = 540.0f;
    private static final float PANEL_X = 1000.0f;

    private OrthographicCamera camera;
    private SpriteBatch batch;
    private ShapeRenderer shapes;
    private BitmapFont font;
    private GridRenderer gridRenderer;
    private VisualizerController controller;
    private float accumulator;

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
    }

    @Override
    public void render() {
        handleKeyboard();
        handleMouse();

        if (!controller.paused()) {
            accumulator += Gdx.graphics.getDeltaTime();
            float tickInterval = 1.0f / controller.ticksPerSecond();
            int guard = 0;
            while (accumulator >= tickInterval && guard++ < 20) {
                accumulator -= tickInterval;
                controller.step();
            }
            if (guard >= 20) accumulator = 0.0f;
        }

        Gdx.gl.glClearColor(0.025f, 0.030f, 0.040f, 1.0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        gridRenderer.upload(controller.engine().getGrid());

        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0.08f, 0.09f, 0.11f, 1.0f);
        shapes.rect(PANEL_X, 0.0f, 280.0f, Gdx.graphics.getHeight());
        shapes.setColor(0.06f, 0.06f, 0.08f, 1.0f);
        shapes.rect(GRID_X - 4.0f, GRID_Y - 4.0f, GRID_WIDTH_PX + 8.0f, GRID_HEIGHT_PX + 8.0f);
        drawButtons();
        shapes.end();

        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        gridRenderer.draw(batch, GRID_X, GRID_Y, GRID_WIDTH_PX, GRID_HEIGHT_PX);
        drawOverlay();
        batch.end();
    }

    private void handleKeyboard() {
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) controller.togglePaused();
        if (Gdx.input.isKeyJustPressed(Input.Keys.N)) controller.step();
        if (Gdx.input.isKeyJustPressed(Input.Keys.R)) controller.reset();
        if (Gdx.input.isKeyJustPressed(Input.Keys.E)) controller.randomize(424242L, 0.18, 0.12);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_1)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.AIR);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_2)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.WALL);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_3)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.SAND);
        if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_4)) controller.setSelectedMaterial(VisualizerController.MaterialBrush.WATER);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F1)) controller.setStrategy(StrategyType.FULL_GRID);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F2)) controller.setStrategy(StrategyType.DIRTY_CELL);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F3)) controller.setStrategy(StrategyType.CHUNK_DIRTY);
        if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS) || Gdx.input.isKeyJustPressed(Input.Keys.LEFT_BRACKET)) {
            setSpeedIndex(Math.max(0, speedIndex() - 1));
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS) || Gdx.input.isKeyJustPressed(Input.Keys.RIGHT_BRACKET)) {
            setSpeedIndex(Math.min(5, speedIndex() + 1));
        }
    }

    private void handleMouse() {
        if (Gdx.input.justTouched()) {
            int screenX = Gdx.input.getX();
            int screenY = Gdx.graphics.getHeight() - Gdx.input.getY();
            if (screenX >= 1020 && screenX <= 1260) {
                if (screenY >= 620 && screenY <= 652) controller.togglePaused();
                else if (screenY >= 580 && screenY <= 612) controller.step();
                else if (screenY >= 540 && screenY <= 572) controller.reset();
                else if (screenY >= 500 && screenY <= 532) controller.randomize(424242L, 0.18, 0.12);
                else if (screenY >= 460 && screenY <= 492) setSpeedIndex((speedIndex() + 1) % 6);
                else if (screenY >= 420 && screenY <= 452) controller.cycleStrategy();
                else if (screenY >= 300 && screenY <= 332) controller.setSelectedMaterial(VisualizerController.MaterialBrush.AIR);
                else if (screenY >= 260 && screenY <= 292) controller.setSelectedMaterial(VisualizerController.MaterialBrush.WALL);
                else if (screenY >= 220 && screenY <= 252) controller.setSelectedMaterial(VisualizerController.MaterialBrush.SAND);
                else if (screenY >= 180 && screenY <= 212) controller.setSelectedMaterial(VisualizerController.MaterialBrush.WATER);
            }
        }

        boolean left = Gdx.input.isButtonPressed(Input.Buttons.LEFT);
        boolean right = Gdx.input.isButtonPressed(Input.Buttons.RIGHT);
        if (!left && !right) return;

        int screenX = Gdx.input.getX();
        int screenY = Gdx.graphics.getHeight() - Gdx.input.getY();
        if (screenX < GRID_X || screenX >= GRID_X + GRID_WIDTH_PX
                || screenY < GRID_Y || screenY >= GRID_Y + GRID_HEIGHT_PX) return;

        int gridX = (int) ((screenX - GRID_X) / (GRID_WIDTH_PX / GRID_WIDTH));
        int gridY = (int) ((screenY - GRID_Y) / (GRID_HEIGHT_PX / GRID_HEIGHT));
        if (right) controller.paint(gridX, gridY, com.fallingsand.core.material.MaterialId.AIR);
        else controller.paintSelected(gridX, gridY);
    }

    private static final float[] SPEEDS = {1.0f, 5.0f, 15.0f, 30.0f, 60.0f, 120.0f};

    private int speedIndex() {
        float value = controller.ticksPerSecond();
        int closest = 0;
        float distance = Float.MAX_VALUE;
        for (int i = 0; i < SPEEDS.length; i++) {
            float candidate = Math.abs(SPEEDS[i] - value);
            if (candidate < distance) {
                distance = candidate;
                closest = i;
            }
        }
        return closest;
    }

    private void setSpeedIndex(int index) {
        controller.setTicksPerSecond(SPEEDS[index]);
        accumulator = 0.0f;
    }

    private void drawButtons() {
        shapes.setColor(controller.paused() ? 0.35f : 0.20f, 0.55f, 0.45f, 1.0f);
        shapes.rect(1020.0f, 620.0f, 240.0f, 32.0f);
        shapes.setColor(0.25f, 0.28f, 0.34f, 1.0f);
        shapes.rect(1020.0f, 580.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 540.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 500.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 460.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 420.0f, 240.0f, 32.0f);

        shapes.setColor(0.20f, 0.22f, 0.25f, 1.0f);
        shapes.rect(1020.0f, 300.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 260.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 220.0f, 240.0f, 32.0f);
        shapes.rect(1020.0f, 180.0f, 240.0f, 32.0f);

        shapes.setColor(0.10f, 0.10f, 0.12f, 1.0f); shapes.rect(1028.0f, 306.0f, 20.0f, 20.0f);
        shapes.setColor(0.35f, 0.38f, 0.42f, 1.0f); shapes.rect(1028.0f, 266.0f, 20.0f, 20.0f);
        shapes.setColor(0.90f, 0.74f, 0.32f, 1.0f); shapes.rect(1028.0f, 226.0f, 20.0f, 20.0f);
        shapes.setColor(0.20f, 0.48f, 0.95f, 1.0f); shapes.rect(1028.0f, 186.0f, 20.0f, 20.0f);
    }

    private void drawOverlay() {
        var metrics = controller.lastMetrics();
        font.draw(batch, "Falling Sand Visualizer", 1020.0f, 690.0f);
        font.draw(batch, controller.paused() ? "State: PAUSED" : "State: RUNNING", 1020.0f, 660.0f);
        font.draw(batch, controller.paused() ? "Resume" : "Pause", 1038.0f, 642.0f);
        font.draw(batch, "Step (N)", 1038.0f, 602.0f);
        font.draw(batch, "Reset (R)", 1038.0f, 562.0f);
        font.draw(batch, "Random (E)", 1038.0f, 522.0f);
        font.draw(batch, "Speed: " + (int) controller.ticksPerSecond() + " TPS", 1038.0f, 482.0f);
        font.draw(batch, "Strategy: " + strategyName(), 1038.0f, 442.0f);
        font.draw(batch, "AIR (1)", 1056.0f, 322.0f);
        font.draw(batch, "WALL (2)", 1056.0f, 282.0f);
        font.draw(batch, "SAND (3)", 1056.0f, 242.0f);
        font.draw(batch, "WATER (4)", 1056.0f, 202.0f);
        font.draw(batch, "Brush: " + controller.selectedMaterial().name(), 1020.0f, 150.0f);
        font.draw(batch, "Tick: " + controller.engine().getTickCount(), 1020.0f, 130.0f);
        font.draw(batch, "FPS: " + Gdx.graphics.getFramesPerSecond(), 1020.0f, 110.0f);
        font.draw(batch, "Tick Time: " + metrics.getTickTimeNs() / 1000.0 + " us", 1020.0f, 90.0f);
        font.draw(batch, "Candidates: " + metrics.getCandidateCells(), 1020.0f, 70.0f);
        font.draw(batch, "Moves: " + metrics.getSuccessfulMoves(), 1020.0f, 50.0f);
        font.draw(batch, "LMB paint  RMB erase  Space pause", 1020.0f, 30.0f);
    }

    private String strategyName() {
        return switch (controller.strategyType()) {
            case FULL_GRID -> "FULL_GRID";
            case DIRTY_CELL -> "DIRTY_CELL";
            case CHUNK_DIRTY -> "CHUNK_DIRTY(32)";
        };
    }

    @Override
    public void dispose() {
        gridRenderer.close();
        batch.dispose();
        shapes.dispose();
        font.dispose();
    }
}
