package com.fallingsand.tests;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SnapshotTest {

    @Test
    void snapshotIsImmutableAndRestoreMatchesExactStateAndHash() {
        SimulationEngine engine = new SimulationEngine(8, 8, 777L);
        engine.setCell(3, 7, MaterialId.SAND);
        engine.setCell(4, 6, MaterialId.WATER);
        engine.setCell(3, 0, MaterialId.WALL);

        GridSnapshot initial = engine.snapshot();
        long initialHash64 = StateHasher.hash64(initial);
        String initialSha = StateHasher.sha256(initial);
        assertEquals(initialHash64, StateHasher.hash64(engine.getGrid()));

        engine.step(5);
        assertNotEquals(initialHash64, StateHasher.hash64(engine.getGrid()));

        engine.restore(initial);
        assertEquals(initialHash64, StateHasher.hash64(engine.getGrid()));
        assertEquals(initialSha, StateHasher.sha256(engine.snapshot()));
        assertEquals(initial, engine.snapshot());
    }

    @Test
    void restoreRejectsMismatchedDimensions() {
        SimulationEngine small = new SimulationEngine(4, 4, 1L);
        SimulationEngine large = new SimulationEngine(5, 4, 1L);
        GridSnapshot snap = small.snapshot();

        assertThrows(IllegalArgumentException.class, () -> large.restore(snap));
    }
}
