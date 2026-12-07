package com.fallingsand.benchmark.scenario;

import com.fallingsand.benchmark.config.BenchmarkConfig;
import com.fallingsand.benchmark.config.SpatialDistribution;
import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import com.fallingsand.core.material.MaterialRules;
import com.fallingsand.core.snapshot.GridSnapshot;

import java.util.Arrays;
import java.util.Random;

/** Creates deterministic initial grids and immutable snapshots from benchmark configuration. */
public final class InitialStateFactory {

    private static final int SCATTER_TILE_SIZE = 16;

    private InitialStateFactory() {
    }

    public static InitialState create(BenchmarkConfig config) {
        int size = Math.multiplyExact(config.gridWidth(), config.gridHeight());
        int requestedMaterialCount = (int) Math.round(size * config.materialOccupancyRatio());
        int[] positions = orderedPositions(config.gridWidth(), config.gridHeight(),
                config.spatialDistribution(), config.seed());
        SimulationGrid grid = new SimulationGrid(config.gridWidth(), config.gridHeight());
        Random materials = new Random(config.seed() ^ 0x6A09E667F3BCC909L);
        double sandShare = config.scenario().sandShare();
        for (int i = 0; i < requestedMaterialCount; i++) {
            byte material = materials.nextDouble() < sandShare ? MaterialId.SAND : MaterialId.WATER;
            grid.setCellUnchecked(positions[i], material);
        }

        MaterialRegistry registry = MaterialRegistry.createDefault();
        int sandCells = 0;
        int waterCells = 0;
        int potentiallyMovable = 0;
        int width = grid.getWidth();
        for (int index = 0; index < size; index++) {
            byte material = grid.getCellUnchecked(index);
            if (material == MaterialId.AIR || material == MaterialId.WALL) {
                continue;
            }
            if (material == MaterialId.SAND) {
                sandCells++;
            } else if (material == MaterialId.WATER) {
                waterCells++;
            }
            int y = index / width;
            int x = index - y * width;
            if (MaterialRules.hasPotentialMove(grid, x, y, index, material, registry)) {
                potentiallyMovable++;
            }
        }
        return new InitialState(grid.snapshot(), size, sandCells + waterCells, sandCells, waterCells,
            potentiallyMovable);
    }

    /** Re-counts material and potential activity from an exact archived/replayed snapshot. */
    public static InitialState inspect(GridSnapshot snapshot) {
        SimulationGrid grid = new SimulationGrid(snapshot.getWidth(), snapshot.getHeight());
        grid.restore(snapshot);
        MaterialRegistry registry = MaterialRegistry.createDefault();
        int sandCells = 0;
        int waterCells = 0;
        int potentiallyMovable = 0;
        int width = grid.getWidth();
        for (int index = 0; index < grid.size(); index++) {
            byte material = grid.getCellUnchecked(index);
            if (material == MaterialId.AIR || material == MaterialId.WALL) continue;
            if (material == MaterialId.SAND) sandCells++;
            else if (material == MaterialId.WATER) waterCells++;
            int y = index / width;
            int x = index - y * width;
            if (MaterialRules.hasPotentialMove(grid, x, y, index, material, registry)) potentiallyMovable++;
        }
        return new InitialState(snapshot, grid.size(), sandCells + waterCells, sandCells, waterCells,
                potentiallyMovable);
    }

    private static int[] orderedPositions(
            int width,
            int height,
            SpatialDistribution distribution,
            long seed
    ) {
        int size = Math.multiplyExact(width, height);
        int[] positions = new int[size];
        switch (distribution) {
            case UNIFORM -> {
                for (int i = 0; i < size; i++) {
                    positions[i] = i;
                }
                shuffle(positions, new Random(seed));
            }
            case SCATTERED -> interleaveTiles(positions, width, height, seed);
            case STRIPED -> rankPositions(positions, width, height, seed, false, true);
            case CLUSTERED -> rankPositions(positions, width, height, seed, true, false);
            case LOCALIZED -> rankPositions(positions, width, height, seed, false, false);
        }
        return positions;
    }

    private static void rankPositions(
            int[] positions,
            int width,
            int height,
            long seed,
            boolean multipleCenters,
            boolean striped
    ) {
        int centerCount = multipleCenters ? 4 : 1;
        Random random = new Random(seed ^ 0xBB67AE8584CAA73BL);
        int[] centerX = new int[centerCount];
        int[] centerY = new int[centerCount];
        for (int i = 0; i < centerCount; i++) {
            centerX[i] = random.nextInt(width);
            centerY[i] = random.nextInt(height);
        }

        long[] ranks = new long[positions.length];
        int stripeHeight = Math.max(1, height / 12);
        for (int index = 0; index < positions.length; index++) {
            int x = index % width;
            int y = index / width;
            long score;
            if (striped) {
                score = (y / stripeHeight) * width + x;
            } else {
                long minDistanceSquared = Long.MAX_VALUE;
                for (int center = 0; center < centerCount; center++) {
                    long dx = (long) x - centerX[center];
                    long dy = (long) y - centerY[center];
                    minDistanceSquared = Math.min(minDistanceSquared, dx * dx + dy * dy);
                }
                score = Math.min(Integer.MAX_VALUE, minDistanceSquared);
            }
            ranks[index] = ((long) score << 32) | (index & 0xFFFF_FFFFL);
        }
        Arrays.sort(ranks);
        for (int i = 0; i < ranks.length; i++) {
            positions[i] = (int) ranks[i];
        }
    }

    private static void interleaveTiles(int[] positions, int width, int height, long seed) {
        int tileCols = (width + SCATTER_TILE_SIZE - 1) / SCATTER_TILE_SIZE;
        int tileRows = (height + SCATTER_TILE_SIZE - 1) / SCATTER_TILE_SIZE;
        int tileCount = tileCols * tileRows;
        int[] tiles = new int[tileCount];
        for (int i = 0; i < tileCount; i++) {
            tiles[i] = i;
        }
        shuffle(tiles, new Random(seed ^ 0x3C6EF372FE94F82BL));

        int output = 0;
        for (int localY = 0; localY < SCATTER_TILE_SIZE; localY++) {
            for (int localX = 0; localX < SCATTER_TILE_SIZE; localX++) {
                for (int tile : tiles) {
                    int tileX = tile % tileCols;
                    int tileY = tile / tileCols;
                    int x = tileX * SCATTER_TILE_SIZE + localX;
                    int y = tileY * SCATTER_TILE_SIZE + localY;
                    if (x < width && y < height) {
                        positions[output++] = y * width + x;
                    }
                }
            }
        }
    }

    private static void shuffle(int[] values, Random random) {
        for (int i = values.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int value = values[i];
            values[i] = values[j];
            values[j] = value;
        }
    }

    public record InitialState(
            GridSnapshot snapshot,
            int gridCells,
            int materialCells,
            int sandCells,
            int waterCells,
            int potentiallyMovableCells
    ) {
        public double materialOccupancyRatio() {
            return (double) materialCells / gridCells;
        }

        public double potentialActiveRatio() {
            return (double) potentiallyMovableCells / gridCells;
        }

        /** @deprecated Use {@link #materialCells()} to avoid confusing occupancy with activity. */
        @Deprecated(forRemoval = false)
        public int activeMaterialCells() {
            return materialCells;
        }
    }
}
