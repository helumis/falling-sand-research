package com.fallingsand.visualizer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;

public final class GridRenderer implements AutoCloseable {
    private static final Color AIR = new Color(0.055f, 0.070f, 0.090f, 1.0f);
    private static final Color WALL = new Color(0.35f, 0.38f, 0.42f, 1.0f);
    private static final Color SAND = new Color(0.90f, 0.74f, 0.32f, 1.0f);
    private static final Color WATER = new Color(0.20f, 0.48f, 0.95f, 1.0f);

    private final Pixmap pixmap;
    private final Texture texture;

    public GridRenderer(int gridWidth, int gridHeight) {
        pixmap = new Pixmap(gridWidth, gridHeight, Pixmap.Format.RGBA8888);
        texture = new Texture(pixmap);
        texture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
    }

    public void upload(SimulationGrid grid) {
        for (int y = 0; y < grid.getHeight(); y++) {
            int pixmapY = grid.getHeight() - 1 - y;
            for (int x = 0; x < grid.getWidth(); x++) {
                byte material = grid.getCellUnchecked(y * grid.getWidth() + x);
                pixmap.setColor(colorFor(material));
                pixmap.drawPixel(x, pixmapY);
            }
        }
        texture.draw(pixmap, 0, 0);
    }

    public void draw(SpriteBatch batch, float x, float y, float width, float height) {
        batch.draw(texture, x, y, width, height);
    }

    private static Color colorFor(byte material) {
        return switch (material) {
            case MaterialId.WALL -> WALL;
            case MaterialId.SAND -> SAND;
            case MaterialId.WATER -> WATER;
            default -> AIR;
        };
    }

    @Override
    public void close() {
        texture.dispose();
        pixmap.dispose();
    }
}
