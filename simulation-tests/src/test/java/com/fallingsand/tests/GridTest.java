package com.fallingsand.tests;

import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GridTest {

    @Test
    void rejectsNonPositiveDimensions() {
        assertThrows(IllegalArgumentException.class, () -> new SimulationGrid(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new SimulationGrid(10, -1));
    }

    @Test
    void computesRowMajorYUpIndexCorrectly() {
        SimulationGrid grid = new SimulationGrid(5, 4);
        assertEquals(20, grid.size());
        assertEquals(0, grid.index(0, 0));
        assertEquals(4, grid.index(4, 0));
        assertEquals(5, grid.index(0, 1));
        assertEquals(18, grid.index(3, 3));
    }

    @Test
    void enforcesBoundaryChecks() {
        SimulationGrid grid = new SimulationGrid(4, 3);
        assertTrue(grid.isInside(0, 0));
        assertTrue(grid.isInside(3, 2));
        assertFalse(grid.isInside(-1, 0));
        assertFalse(grid.isInside(4, 0));
        assertFalse(grid.isInside(0, -1));
        assertFalse(grid.isInside(0, 3));

        assertThrows(IndexOutOfBoundsException.class, () -> grid.getCell(-1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> grid.setCell(4, 2, MaterialId.WALL));
    }

    @Test
    void supportsSetGetFillClearAndCopy() {
        SimulationGrid grid = new SimulationGrid(3, 3);
        grid.fill(MaterialId.WALL);
        assertEquals(MaterialId.WALL, grid.getCell(1, 1));

        grid.setCell(2, 1, MaterialId.SAND);
        assertEquals(MaterialId.SAND, grid.getCell(2, 1));
        assertEquals(MaterialId.SAND, grid.getCellUnchecked(grid.index(2, 1)));

        byte[] copy = new byte[grid.size()];
        grid.copyCellsInto(copy);
        assertEquals(MaterialId.SAND, copy[1 * 3 + 2]);

        grid.clear();
        byte[] expectedAir = new byte[grid.size()];
        grid.copyCellsInto(copy);
        assertArrayEquals(expectedAir, copy);
    }
}
