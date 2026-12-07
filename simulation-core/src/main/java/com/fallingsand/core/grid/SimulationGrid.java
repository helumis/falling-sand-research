package com.fallingsand.core.grid;

import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;

import java.util.Arrays;
import java.util.Objects;

/**
 * Contiguous 1D primitive array representation of a 2D material grid.
 * <p>
 * Uses a Y-up coordinate system ({@code y = 0} at bottom, {@code y = height - 1} at top)
 * with row-major indexing {@code index = y * width + x}.
 */
public final class SimulationGrid {

    private final int width;
    private final int height;
    private final byte[] cells;

    public SimulationGrid(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException(
                    "Grid dimensions must be positive: " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
        this.cells = new byte[Math.multiplyExact(width, height)];
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int size() {
        return cells.length;
    }

    public boolean isInside(int x, int y) {
        return x >= 0 && x < width && y >= 0 && y < height;
    }

    public int index(int x, int y) {
        if (!isInside(x, y)) {
            throw new IndexOutOfBoundsException(
                    "Coordinates (" + x + ", " + y + ") out of bounds for " + width + "x" + height);
        }
        return y * width + x;
    }

    public int indexUnchecked(int x, int y) {
        return y * width + x;
    }

    public byte getCell(int x, int y) {
        return cells[index(x, y)];
    }

    public void setCell(int x, int y, byte materialId) {
        cells[index(x, y)] = materialId;
    }

    public byte getCellUnchecked(int index) {
        return cells[index];
    }

    public void setCellUnchecked(int index, byte materialId) {
        cells[index] = materialId;
    }

    public void clear() {
        Arrays.fill(cells, MaterialId.AIR);
    }

    public void fill(byte materialId) {
        Arrays.fill(cells, materialId);
    }

    /**
     * Creates an immutable deep-copy snapshot of the current grid state with tick index 0.
     */
    public GridSnapshot snapshot() {
        return new GridSnapshot(width, height, cells, 0L);
    }

    /**
     * Creates an immutable deep-copy snapshot of the current grid state tagged with {@code tickCount}.
     */
    public GridSnapshot snapshot(long tickCount) {
        return new GridSnapshot(width, height, cells, tickCount);
    }

    /**
     * Restores the grid state from an immutable snapshot of matching dimensions.
     */
    public void restore(GridSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        if (snapshot.getWidth() != width || snapshot.getHeight() != height) {
            throw new IllegalArgumentException(
                    "Snapshot dimensions " + snapshot.getWidth() + "x" + snapshot.getHeight()
                            + " do not match grid " + width + "x" + height);
        }
        snapshot.copyCellsInto(cells);
    }

    /**
     * Copies raw cell bytes into a pre-allocated destination buffer without allocating.
     */
    public void copyCellsInto(byte[] destination) {
        Objects.requireNonNull(destination, "destination must not be null");
        if (destination.length != cells.length) {
            throw new IllegalArgumentException(
                    "Destination length " + destination.length + " does not match " + cells.length);
        }
        System.arraycopy(cells, 0, destination, 0, cells.length);
    }
}
