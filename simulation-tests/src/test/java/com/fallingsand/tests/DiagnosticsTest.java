package com.fallingsand.tests;

import com.fallingsand.core.engine.PrimitiveDiagnosticCollector.DiagnosticSnapshot;
import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.StrategyType;
import com.fallingsand.core.strategy.UpdateStrategy;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiagnosticsTest {
    private static final int GRID_WIDTH = 16;
    private static final int GRID_HEIGHT = 16;
    private static final long SEED = 81723L;

    @Test
    void diagnosticsCaptureStrategyCoordinatesAndPreserveStateForEveryStrategy() {
        SimulationEngine initialEngine = new SimulationEngine(GRID_WIDTH, GRID_HEIGHT, SEED);
        initialEngine.setCell(8, 8, MaterialId.SAND);
        GridSnapshot initialSnapshot = initialEngine.snapshot();
        int sourceIndex = 8 * GRID_WIDTH + 8;
        int destinationIndex = sourceIndex - GRID_WIDTH;

        for (StrategyType strategyType : StrategyType.values()) {
            SimulationEngine diagnosticsOff = createEngine(strategyType, initialSnapshot, false);
            SimulationEngine diagnosticsOn = createEngine(strategyType, initialSnapshot, true);

            TickMetrics metrics = diagnosticsOn.step();
            DiagnosticSnapshot coordinates = diagnosticsOn.diagnosticSnapshot();
            assertTrue(contains(coordinates.candidateCells(), sourceIndex), strategyType.name());
            assertTrue(contains(coordinates.activeCells(), sourceIndex), strategyType.name());
            assertEquals(metrics.getCandidateCells(), coordinates.candidateCells().length, strategyType.name());
            assertEquals(metrics.getActiveCells(), coordinates.activeCells().length, strategyType.name());
            assertEquals(metrics.getSuccessfulMoves(), coordinates.moveSources().length, strategyType.name());
            assertEquals(coordinates.moveSources().length, coordinates.moveDestinations().length, strategyType.name());
            assertTrue(containsMove(coordinates, sourceIndex, destinationIndex), strategyType.name());

            if (strategyType == StrategyType.CHUNK_DIRTY) {
                assertEquals(metrics.getProcessedChunks(), coordinates.processedChunks().length);
                assertEquals(metrics.getActiveChunks(), coordinates.activeChunks().length);
                assertTrue(contains(coordinates.processedChunks(), 3));
                assertTrue(contains(coordinates.activeChunks(), 3));
            } else {
                assertEquals(0, coordinates.processedChunks().length, strategyType.name());
                assertEquals(0, coordinates.activeChunks().length, strategyType.name());
            }

            assertFalse(diagnosticsOff.diagnosticsEnabled());
            assertNull(diagnosticsOff.diagnosticSnapshot());
            for (int tick = 1; tick < 50; tick++) {
                diagnosticsOff.step();
                diagnosticsOn.step();
                diagnosticsOn.diagnosticSnapshot();
            }
            assertEquals(StateHasher.hash64(diagnosticsOff.snapshot()),
                    StateHasher.hash64(diagnosticsOn.snapshot()), strategyType.name());
        }
    }

    private static SimulationEngine createEngine(StrategyType type, GridSnapshot snapshot, boolean diagnostics) {
        SimulationEngine engine = new SimulationEngine(GRID_WIDTH, GRID_HEIGHT, SEED);
        UpdateStrategy strategy = switch (type) {
            case FULL_GRID -> new FullGridUpdateStrategy();
            case DIRTY_CELL -> new DirtyCellUpdateStrategy();
            case CHUNK_DIRTY -> new ChunkDirtyUpdateStrategy(8);
        };
        engine.setStrategy(strategy);
        engine.restore(snapshot, SEED);
        engine.setDiagnosticsEnabled(diagnostics);
        return engine;
    }

    private static boolean contains(int[] values, int expected) {
        return Arrays.stream(values).anyMatch(value -> value == expected);
    }

    private static boolean containsMove(DiagnosticSnapshot snapshot, int source, int destination) {
        for (int index = 0; index < snapshot.moveSources().length; index++) {
            if (snapshot.moveSources()[index] == source
                    && snapshot.moveDestinations()[index] == destination) return true;
        }
        return false;
    }
}
