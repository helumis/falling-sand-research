package com.fallingsand.tests;

import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.random.EventKeyedRandom;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.UpdateStrategy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BenchmarkMetricExpansionTest {

    @Test
    void strategiesSeparateExpansionEventsThisTickFromCumulativeCountAndResetMetrics() {
        assertExpansionCounts(new FullGridUpdateStrategy(), new SimulationGrid(20, 20), 1);
        assertExpansionCounts(new DirtyCellUpdateStrategy(), new SimulationGrid(20, 20), 2);
        assertExpansionCounts(new ChunkDirtyUpdateStrategy(8), new SimulationGrid(20, 20), 3);
    }

    private static void assertExpansionCounts(UpdateStrategy strategy, SimulationGrid largerGrid,
                                             int expectedInitialExpansions) {
        strategy.initialize(new SimulationGrid(2, 2));
        TickMetrics metrics = new TickMetrics();
        MaterialRegistry registry = MaterialRegistry.createDefault();
        EventKeyedRandom random = new EventKeyedRandom();

        metrics.resetForTick(0L);
        strategy.step(largerGrid, 0L, 1L, random, registry, metrics);
        assertEquals(expectedInitialExpansions, metrics.getBufferExpansionsThisTick());
        assertEquals(expectedInitialExpansions, metrics.getBufferExpansionsCumulative());

        metrics.resetForTick(1L);
        assertEquals(0, metrics.getBufferExpansionsThisTick());
        assertEquals(0, metrics.getBufferExpansionsCumulative());
        strategy.step(largerGrid, 1L, 1L, random, registry, metrics);
        assertEquals(0, metrics.getBufferExpansionsThisTick());
        assertEquals(expectedInitialExpansions, metrics.getBufferExpansionsCumulative());
    }
}
