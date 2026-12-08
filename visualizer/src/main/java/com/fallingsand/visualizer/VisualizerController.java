package com.fallingsand.visualizer;

import com.fallingsand.core.engine.SimulationEngine;
import com.fallingsand.core.engine.TickMetrics;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.strategy.ChunkDirtyUpdateStrategy;
import com.fallingsand.core.strategy.DirtyCellUpdateStrategy;
import com.fallingsand.core.strategy.FullGridUpdateStrategy;
import com.fallingsand.core.strategy.StrategyType;
import com.fallingsand.core.strategy.UpdateStrategy;
import com.fallingsand.core.snapshot.GridSnapshot;
import com.fallingsand.core.snapshot.StateHasher;
import com.fallingsand.benchmark.snapshot.SnapshotArchive;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Random;

/** Pure-Java visualizer state/controller; simulation access is restricted to public SimulationEngine APIs. */
public final class VisualizerController {
    public enum MaterialBrush {
        AIR(MaterialId.AIR),
        WALL(MaterialId.WALL),
        SAND(MaterialId.SAND),
        WATER(MaterialId.WATER);

        private final byte materialId;

        MaterialBrush(byte materialId) {
            this.materialId = materialId;
        }

        public byte materialId() {
            return materialId;
        }
    }

    private final SimulationEngine engine;
    private MaterialBrush selectedMaterial = MaterialBrush.SAND;
    private StrategyType strategyType = StrategyType.FULL_GRID;
    private boolean paused;
    private float ticksPerSecond = 30.0f;
    private boolean diagnosticsEnabled;
    private long initialSnapshotHash;
    private String lastSnapshotMessage = "";

    public VisualizerController(int gridWidth, int gridHeight, long seed) {
        engine = new SimulationEngine(gridWidth, gridHeight, seed);
        engine.setStrategy(createStrategy(StrategyType.FULL_GRID));
        initialSnapshotHash = StateHasher.hash64(engine.getGrid());
    }

    public SimulationEngine engine() {
        return engine;
    }

    public void setSelectedMaterial(MaterialBrush material) {
        selectedMaterial = material;
    }

    public MaterialBrush selectedMaterial() {
        return selectedMaterial;
    }

    public void paint(int gridX, int gridY, byte materialId) {
        if (gridX < 0 || gridY < 0
                || gridX >= engine.getGrid().getWidth()
                || gridY >= engine.getGrid().getHeight()) {
            return;
        }
        engine.setCell(gridX, gridY, materialId);
    }

    public void paintSelected(int gridX, int gridY) {
        paint(gridX, gridY, selectedMaterial.materialId());
    }

    public void step() {
        engine.step();
    }

    public void reset() {
        engine.clear();
    }

    public void randomize(long layoutSeed, double sandRatio, double waterRatio) {
        if (sandRatio < 0.0 || waterRatio < 0.0 || sandRatio + waterRatio > 1.0) {
            throw new IllegalArgumentException("sandRatio and waterRatio must be non-negative and sum <= 1");
        }
        reset();
        Random random = new Random(layoutSeed);
        for (int y = 0; y < engine.getGrid().getHeight(); y++) {
            for (int x = 0; x < engine.getGrid().getWidth(); x++) {
                double value = random.nextDouble();
                if (value < sandRatio) {
                    engine.setCell(x, y, MaterialId.SAND);
                } else if (value < sandRatio + waterRatio) {
                    engine.setCell(x, y, MaterialId.WATER);
                }
            }
        }
    }

    public SnapshotArchive.ArchiveMetadata saveSnapshot(Path path) throws IOException {
        GridSnapshot snapshot = engine.snapshot();
        return SnapshotArchive.writeNew(path, snapshot, engine.getSeed());
    }

    public SnapshotArchive.ArchiveMetadata loadSnapshot(Path path) throws IOException {
        SnapshotArchive.ArchivedSnapshot archive = SnapshotArchive.read(path);
        GridSnapshot snapshot = archive.snapshot();
        if (snapshot.getWidth() != engine.getGrid().getWidth()
                || snapshot.getHeight() != engine.getGrid().getHeight()) {
            throw new IOException("Snapshot grid dimensions do not match current Visualizer grid");
        }
        engine.restore(snapshot, archive.seed(), snapshot.getTickCount());
        strategyType = engine.getStrategy().type();
        initialSnapshotHash = archive.metadata().stateHash64();
        lastSnapshotMessage = "Loaded snapshot: " + archive.metadata().stateHashSha256();
        return archive.metadata();
    }

    public void setInitialSnapshot(GridSnapshot snapshot, long seed) {
        engine.restore(snapshot, seed, snapshot.getTickCount());
        initialSnapshotHash = StateHasher.hash64(snapshot);
    }

    public long initialSnapshotHash() {
        return initialSnapshotHash;
    }

    public long currentGridHash() {
        return StateHasher.hash64(engine.getGrid());
    }

    public String lastSnapshotMessage() {
        return lastSnapshotMessage;
    }

    public void setDiagnosticsEnabled(boolean enabled) {
        diagnosticsEnabled = enabled;
        engine.setDiagnosticsEnabled(enabled);
    }

    public boolean diagnosticsEnabled() {
        return diagnosticsEnabled;
    }

    public com.fallingsand.core.engine.PrimitiveDiagnosticCollector.DiagnosticSnapshot diagnosticSnapshot() {
        return engine.diagnosticSnapshot();
    }

    public void setStrategy(StrategyType type) {
        engine.setStrategy(createStrategy(type));
        strategyType = type;
    }

    public void cycleStrategy() {
        setStrategy(switch (strategyType) {
            case FULL_GRID -> StrategyType.DIRTY_CELL;
            case DIRTY_CELL -> StrategyType.CHUNK_DIRTY;
            case CHUNK_DIRTY -> StrategyType.FULL_GRID;
        });
    }

    public StrategyType strategyType() {
        return strategyType;
    }

    public void togglePaused() {
        paused = !paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean paused() {
        return paused;
    }

    public void setTicksPerSecond(float ticksPerSecond) {
        if (!Float.isFinite(ticksPerSecond) || ticksPerSecond < 1.0f || ticksPerSecond > 240.0f) {
            throw new IllegalArgumentException("ticksPerSecond must be between 1 and 240");
        }
        this.ticksPerSecond = ticksPerSecond;
    }

    public float ticksPerSecond() {
        return ticksPerSecond;
    }

    public TickMetrics lastMetrics() {
        return engine.getLastTickMetrics();
    }

    private static UpdateStrategy createStrategy(StrategyType type) {
        return switch (type) {
            case FULL_GRID -> new FullGridUpdateStrategy();
            case DIRTY_CELL -> new DirtyCellUpdateStrategy();
            case CHUNK_DIRTY -> new ChunkDirtyUpdateStrategy(32);
        };
    }
}
