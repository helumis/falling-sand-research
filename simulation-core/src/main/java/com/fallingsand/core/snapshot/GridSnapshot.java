package com.fallingsand.core.snapshot;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable snapshot of a simulation grid state and its associated tick index.
 * Defensively copies the underlying byte array so subsequent grid mutations never affect saved snapshots.
 */
public final class GridSnapshot {

    private final int width;
    private final int height;
    private final long tickCount;
    private final byte[] cells;

    public GridSnapshot(int width, int height, byte[] sourceCells) {
        this(width, height, sourceCells, 0L);
    }

    public GridSnapshot(int width, int height, byte[] sourceCells, long tickCount) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Grid dimensions must be positive");
        }
        if (tickCount < 0) {
            throw new IllegalArgumentException("tickCount must be >= 0: " + tickCount);
        }
        Objects.requireNonNull(sourceCells, "sourceCells must not be null");
        int expectedLength = Math.multiplyExact(width, height);
        if (sourceCells.length != expectedLength) {
            throw new IllegalArgumentException(
                    "Expected " + expectedLength + " cells, got " + sourceCells.length);
        }
        this.width = width;
        this.height = height;
        this.tickCount = tickCount;
        this.cells = Arrays.copyOf(sourceCells, sourceCells.length);
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public long getTickCount() {
        return tickCount;
    }

    public int size() {
        return cells.length;
    }

    public byte getCell(int x, int y) {
        if (x < 0 || x >= width || y < 0 || y >= height) {
            throw new IndexOutOfBoundsException("Coordinates out of bounds: (" + x + ", " + y + ")");
        }
        return cells[y * width + x];
    }

    /**
     * Copies snapshot cells into the provided destination buffer without allocating a new array.
     */
    public void copyCellsInto(byte[] destination) {
        Objects.requireNonNull(destination, "destination must not be null");
        if (destination.length != cells.length) {
            throw new IllegalArgumentException(
                    "Destination length " + destination.length + " does not match " + cells.length);
        }
        System.arraycopy(cells, 0, destination, 0, cells.length);
    }

    /**
     * Returns a defensive copy of the snapshot's cells.
     */
    public byte[] toByteArray() {
        return Arrays.copyOf(cells, cells.length);
    }

    /**
     * Checks whether this snapshot has identical dimensions and cell contents to {@code other},
     * ignoring {@code tickCount}.
     */
    public boolean hasSameGridState(GridSnapshot other) {
        if (other == null) {
            return false;
        }
        return width == other.width
                && height == other.height
                && Arrays.equals(cells, other.cells);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof GridSnapshot that)) {
            return false;
        }
        return width == that.width
                && height == that.height
                && tickCount == that.tickCount
                && Arrays.equals(cells, that.cells);
    }

    @Override
    public int hashCode() {
        int result = 31 * width + height;
        result = 31 * result + Long.hashCode(tickCount);
        result = 31 * result + Arrays.hashCode(cells);
        return result;
    }
}
