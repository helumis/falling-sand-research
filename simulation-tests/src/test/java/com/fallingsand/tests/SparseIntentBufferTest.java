package com.fallingsand.tests;

import com.fallingsand.core.engine.SparseIntentBuffer;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SparseIntentBufferTest {

    @Test
    void rejectsNonPositiveCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new SparseIntentBuffer(0));
        assertThrows(IllegalArgumentException.class, () -> new SparseIntentBuffer(-4));
    }

    @Test
    void emptyBufferProducesZeroMovesAndLeavesGridIntact() {
        SimulationGrid grid = new SimulationGrid(3, 3);
        grid.setCell(1, 1, MaterialId.SAND);
        SparseIntentBuffer buffer = new SparseIntentBuffer(9);

        int moved = buffer.applyAndReset(grid);
        assertEquals(0, moved);
        assertEquals(0, buffer.getTouchedDestinationCount());
        assertEquals(0, buffer.getTouchedSourceCount());
        assertEquals(MaterialId.SAND, grid.getCell(1, 1));
    }

    @Test
    void singleIntentAndExactCapacityWorkWithoutExpansion() {
        SimulationGrid grid = new SimulationGrid(4, 2); // size 8
        grid.setCell(0, 1, MaterialId.SAND);
        grid.setCell(1, 1, MaterialId.WATER);
        grid.setCell(2, 1, MaterialId.SAND);
        grid.setCell(3, 1, MaterialId.WATER);

        SparseIntentBuffer buffer = new SparseIntentBuffer(8);
        buffer.propose(4, 0, 10L);
        buffer.propose(5, 1, 10L);
        buffer.propose(6, 2, 10L);
        buffer.propose(7, 3, 10L);

        assertEquals(0, buffer.getExpansionCount());
        assertEquals(4, buffer.getTouchedDestinationCount());
        assertEquals(4, buffer.getTouchedSourceCount());

        List<String> moves = new ArrayList<>();
        int moved = buffer.applyAndReset(grid, (src, dst) -> moves.add(src + "->" + dst));
        assertEquals(4, moved);
        assertEquals(4, moves.size());
        assertEquals(0, buffer.getTouchedDestinationCount());
        assertEquals(0, buffer.getTouchedSourceCount());
        assertEquals(MaterialId.SAND, grid.getCell(0, 0));
        assertEquals(MaterialId.AIR, grid.getCell(0, 1));
    }

    @Test
    void exceedingInitialCapacityExpandsSafelyAndTracksExpansionCount() {
        SimulationGrid grid = new SimulationGrid(5, 4); // size 20
        grid.setCell(0, 3, MaterialId.SAND); // index 15

        SparseIntentBuffer buffer = new SparseIntentBuffer(4);
        assertEquals(4, buffer.getCapacity());
        assertEquals(0, buffer.getExpansionCount());

        buffer.propose(15, 10, 50L);
        assertTrue(buffer.getCapacity() >= 16);
        assertEquals(1, buffer.getExpansionCount());
        assertEquals(15, buffer.peekWinnerForDestination(10));

        int moved = buffer.applyAndReset(grid);
        assertEquals(1, moved);
        assertEquals(MaterialId.SAND, grid.getCell(0, 2));
        assertEquals(MaterialId.AIR, grid.getCell(0, 3));
    }

    @Test
    void rejectsDuplicateSourceSelfMoveAndNegativeIndices() {
        SparseIntentBuffer buffer = new SparseIntentBuffer(8);
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.propose(-1, 2, 1L));
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.propose(1, -2, 1L));
        assertThrows(IllegalArgumentException.class, () -> buffer.propose(3, 3, 1L));

        buffer.propose(1, 2, 10L);
        assertThrows(IllegalStateException.class, () -> buffer.propose(1, 4, 20L));
        buffer.reset();
        assertEquals(-1, buffer.peekWinnerForDestination(2));
    }

    @Test
    void duplicateDestinationResolvesDeterministicallyAndResetsForReuse() {
        SimulationGrid grid = new SimulationGrid(4, 2);
        grid.setCell(0, 1, MaterialId.SAND);  // idx 4
        grid.setCell(1, 1, MaterialId.WATER); // idx 5

        SparseIntentBuffer buffer = new SparseIntentBuffer(8);
        buffer.propose(4, 1, 100L);
        buffer.propose(5, 1, 250L);
        assertEquals(5, buffer.peekWinnerForDestination(1));

        int moved = buffer.applyAndReset(grid);
        assertEquals(1, moved);
        assertEquals(MaterialId.WATER, grid.getCell(1, 0));
        assertEquals(MaterialId.AIR, grid.getCell(1, 1));
        assertEquals(MaterialId.SAND, grid.getCell(0, 1));
        assertEquals(-1, buffer.peekWinnerForDestination(1));

        // Reuse buffer on second tick
        buffer.propose(4, 0, 50L);
        int secondMoved = buffer.applyAndReset(grid);
        assertEquals(1, secondMoved);
        assertEquals(MaterialId.SAND, grid.getCell(0, 0));
        assertEquals(MaterialId.AIR, grid.getCell(0, 1));
    }

    @Test
    void invalidDestinationOrOutOfBoundsFailsAtomicallyAndResetsBuffer() {
        SimulationGrid grid = new SimulationGrid(2, 2); // size 4
        grid.setCell(0, 1, MaterialId.SAND); // idx 2
        grid.setCell(0, 0, MaterialId.WALL); // idx 0 (non-AIR)

        SparseIntentBuffer buffer = new SparseIntentBuffer(8);
        buffer.propose(2, 0, 10L);
        assertThrows(IllegalStateException.class, () -> buffer.applyAndReset(grid));
        assertEquals(MaterialId.SAND, grid.getCell(0, 1));
        assertEquals(MaterialId.WALL, grid.getCell(0, 0));
        assertEquals(0, buffer.getTouchedDestinationCount());

        buffer.propose(2, 7, 10L); // out of grid bounds [0, 4)
        assertThrows(IndexOutOfBoundsException.class, () -> buffer.applyAndReset(grid));
        assertEquals(0, buffer.getTouchedDestinationCount());
    }
}
