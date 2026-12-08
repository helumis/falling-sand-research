package com.fallingsand.visualizer;

/** Pure pixel/world-to-grid mapping independent of LibGDX. */
public final class GridViewport {
    private float worldX;
    private float worldY;
    private float worldWidth;
    private float worldHeight;

    public GridViewport(float worldX, float worldY, float worldWidth, float worldHeight) {
        set(worldX, worldY, worldWidth, worldHeight);
    }

    public void set(float worldX, float worldY, float worldWidth, float worldHeight) {
        if (worldWidth <= 0.0f || worldHeight <= 0.0f) {
            throw new IllegalArgumentException("Viewport dimensions must be positive");
        }
        this.worldX = worldX;
        this.worldY = worldY;
        this.worldWidth = worldWidth;
        this.worldHeight = worldHeight;
    }

    public boolean containsWorld(float worldPixelX, float worldPixelY) {
        return worldPixelX >= worldX && worldPixelX < worldX + worldWidth
                && worldPixelY >= worldY && worldPixelY < worldY + worldHeight;
    }

    public GridPoint worldToGrid(float worldPixelX, float worldPixelY,
                                 int gridWidth, int gridHeight) {
        if (!containsWorld(worldPixelX, worldPixelY)) return null;
        int gridX = (int) ((worldPixelX - worldX) * gridWidth / worldWidth);
        int gridY = (int) ((worldPixelY - worldY) * gridHeight / worldHeight);
        gridX = Math.max(0, Math.min(gridWidth - 1, gridX));
        gridY = Math.max(0, Math.min(gridHeight - 1, gridY));
        return new GridPoint(gridX, gridY);
    }

    public float worldX() { return worldX; }
    public float worldY() { return worldY; }
    public float worldWidth() { return worldWidth; }
    public float worldHeight() { return worldHeight; }

    public record GridPoint(int x, int y) {
    }
}
