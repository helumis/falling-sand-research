package com.fallingsand.core.material;

import com.fallingsand.core.grid.SimulationGrid;
import com.fallingsand.core.random.RandomEventType;
import com.fallingsand.core.random.RandomSource;

/**
 * Centralized movement rule evaluation and dependency analysis shared identically
 * by all {@code UpdateStrategy} implementations.
 * <p>
 * Rules operate strictly in read-only mode against the current grid state and return a single
 * target cell index (returning {@code index} itself when the cell does not wish to move).
 * In Phase 1–3, movable materials ({@code SAND}, {@code WATER}) may only move into {@code AIR}.
 */
public final class MaterialRules {

    /**
     * Zero-allocation callback used when notifying wake-up dependents of a grid index change.
     */
    @FunctionalInterface
    public interface CellIndexConsumer {
        void accept(int cellIndex);
    }

    private MaterialRules() {
    }

    /**
     * Computes the desired destination cell index for the cell at {@code (x, y)}.
     *
     * @return destination index, or {@code index} if no movement intent is generated
     */
    public static int computeTargetIndex(
            SimulationGrid grid,
            int x,
            int y,
            int index,
            byte materialId,
            long tick,
            long seed,
            RandomSource random,
            MaterialRegistry registry
    ) {
        return switch (materialId) {
            case MaterialId.SAND -> computeSandTarget(grid, x, y, index, tick, seed, random);
            case MaterialId.WATER -> computeWaterTarget(grid, x, y, index, tick, seed, random, registry);
            default -> index;
        };
    }

    /**
     * Determines whether the cell at {@code (x, y)} currently has at least one potentially valid
     * movement target under the material rules, independent of tick-dependent random direction choices.
     * <p>
     * Sparse strategies (Dirty Cell, Chunk + Dirty Cell) must retain any cell where this returns
     * {@code true} so that tick-dependent randomness never causes premature sleep.
     */
    public static boolean hasPotentialMove(
            SimulationGrid grid,
            int x,
            int y,
            int index,
            byte materialId,
            MaterialRegistry registry
    ) {
        return switch (materialId) {
            case MaterialId.SAND -> hasDownOrDiagonalAir(grid, x, y, index);
            case MaterialId.WATER -> hasDownOrDiagonalAir(grid, x, y, index)
                    || hasHorizontalAir(grid, x, index, registry);
            default -> false;
        };
    }

    /**
     * Invokes {@code consumer} for every neighboring cell index whose movement potential could become
     * enabled when cell {@code (cx, cy)} becomes {@code AIR} (or changes during external mutation).
     * <p>
     * Derived from the inverse dependency graph of {@link #computeTargetIndex} and {@link MaterialRegistry}:
     * <ul>
     *   <li>Gravity/diagonal-down materials ({@code SAND}, {@code WATER}): {@code (cx + dx, cy + 1)} for {@code dx in [-1, 1]}.</li>
     *   <li>Horizontal-spreading liquids ({@code WATER} when {@code dispersionRate > 0}): {@code (cx ± 1, cy)}.
     *       Note: sleeping water cells have both immediate horizontal neighbors blocked, so unlocking
     *       requires an immediate {@code ±1} neighbor to become {@code AIR}; active water cells whose
     *       lookahead up to {@code dispersionRate} changes are already retained by {@link #hasPotentialMove}.</li>
     * </ul>
     */
    public static void forEachDependentOnVacatedCell(
            SimulationGrid grid,
            int cx,
            int cy,
            MaterialRegistry registry,
            CellIndexConsumer consumer
    ) {
        int width = grid.getWidth();
        int height = grid.getHeight();
        int centerIndex = cy * width + cx;

        boolean horizontalSpreadEnabled = registry.isRegistered(MaterialId.WATER)
                && registry.get(MaterialId.WATER).dispersionRate() > 0;

        if (horizontalSpreadEnabled) {
            if (cx > 0) {
                consumer.accept(centerIndex - 1);
            }
            if (cx + 1 < width) {
                consumer.accept(centerIndex + 1);
            }
        }

        if (cy + 1 < height) {
            int aboveIndex = centerIndex + width;
            if (cx > 0) {
                consumer.accept(aboveIndex - 1);
            }
            consumer.accept(aboveIndex);
            if (cx + 1 < width) {
                consumer.accept(aboveIndex + 1);
            }
        }
    }

    private static boolean hasDownOrDiagonalAir(SimulationGrid grid, int x, int y, int index) {
        if (y <= 0) {
            return false;
        }
        int width = grid.getWidth();
        int belowIndex = index - width;
        if (grid.getCellUnchecked(belowIndex) == MaterialId.AIR) {
            return true;
        }
        if (x > 0 && grid.getCellUnchecked(belowIndex - 1) == MaterialId.AIR) {
            return true;
        }
        return x + 1 < width && grid.getCellUnchecked(belowIndex + 1) == MaterialId.AIR;
    }

    private static boolean hasHorizontalAir(
            SimulationGrid grid,
            int x,
            int index,
            MaterialRegistry registry
    ) {
        int maxDispersion = registry.get(MaterialId.WATER).dispersionRate();
        if (maxDispersion <= 0) {
            return false;
        }
        if (x > 0 && grid.getCellUnchecked(index - 1) == MaterialId.AIR) {
            return true;
        }
        return x + 1 < grid.getWidth() && grid.getCellUnchecked(index + 1) == MaterialId.AIR;
    }

    private static int computeSandTarget(
            SimulationGrid grid,
            int x,
            int y,
            int index,
            long tick,
            long seed,
            RandomSource random
    ) {
        if (y == 0) {
            return index;
        }
        int width = grid.getWidth();
        int belowIndex = index - width;
        if (grid.getCellUnchecked(belowIndex) == MaterialId.AIR) {
            return belowIndex;
        }

        boolean canLeft = x > 0 && grid.getCellUnchecked(belowIndex - 1) == MaterialId.AIR;
        boolean canRight = x + 1 < width && grid.getCellUnchecked(belowIndex + 1) == MaterialId.AIR;

        if (canLeft && canRight) {
            boolean goLeft = random.nextBoolean(seed, tick, index, RandomEventType.SAND_DIAGONAL_CHOICE);
            return goLeft ? (belowIndex - 1) : (belowIndex + 1);
        }
        if (canLeft) {
            return belowIndex - 1;
        }
        if (canRight) {
            return belowIndex + 1;
        }
        return index;
    }

    private static int computeWaterTarget(
            SimulationGrid grid,
            int x,
            int y,
            int index,
            long tick,
            long seed,
            RandomSource random,
            MaterialRegistry registry
    ) {
        int width = grid.getWidth();

        if (y > 0) {
            int belowIndex = index - width;
            if (grid.getCellUnchecked(belowIndex) == MaterialId.AIR) {
                return belowIndex;
            }

            boolean canLeft = x > 0 && grid.getCellUnchecked(belowIndex - 1) == MaterialId.AIR;
            boolean canRight = x + 1 < width && grid.getCellUnchecked(belowIndex + 1) == MaterialId.AIR;

            if (canLeft && canRight) {
                boolean goLeft = random.nextBoolean(seed, tick, index, RandomEventType.WATER_DIAGONAL_CHOICE);
                return goLeft ? (belowIndex - 1) : (belowIndex + 1);
            }
            if (canLeft) {
                return belowIndex - 1;
            }
            if (canRight) {
                return belowIndex + 1;
            }
        }

        int maxDispersion = registry.get(MaterialId.WATER).dispersionRate();
        if (maxDispersion <= 0) {
            return index;
        }

        int leftReach = 0;
        int leftDropDist = 0;
        int maxLeft = Math.min(maxDispersion, x);
        for (int step = 1; step <= maxLeft; step++) {
            int targetIdx = index - step;
            if (grid.getCellUnchecked(targetIdx) != MaterialId.AIR) {
                break;
            }
            leftReach = step;
            if (y > 0 && grid.getCellUnchecked(targetIdx - width) == MaterialId.AIR) {
                leftDropDist = step;
                break;
            }
        }

        int rightReach = 0;
        int rightDropDist = 0;
        int maxRight = Math.min(maxDispersion, (width - 1) - x);
        for (int step = 1; step <= maxRight; step++) {
            int targetIdx = index + step;
            if (grid.getCellUnchecked(targetIdx) != MaterialId.AIR) {
                break;
            }
            rightReach = step;
            if (y > 0 && grid.getCellUnchecked(targetIdx - width) == MaterialId.AIR) {
                rightDropDist = step;
                break;
            }
        }

        if (leftReach == 0 && rightReach == 0) {
            return index;
        }

        if (leftDropDist > 0 && rightDropDist > 0) {
            if (leftDropDist < rightDropDist) {
                return index - leftDropDist;
            }
            if (rightDropDist < leftDropDist) {
                return index + rightDropDist;
            }
            boolean goLeft = random.nextBoolean(seed, tick, index, RandomEventType.WATER_HORIZONTAL_CHOICE);
            return goLeft ? (index - leftDropDist) : (index + rightDropDist);
        }
        if (leftDropDist > 0) {
            return index - leftDropDist;
        }
        if (rightDropDist > 0) {
            return index + rightDropDist;
        }

        if (leftReach > 0 && rightReach > 0) {
            boolean goLeft = random.nextBoolean(seed, tick, index, RandomEventType.WATER_HORIZONTAL_CHOICE);
            return goLeft ? (index - leftReach) : (index + rightReach);
        }
        if (leftReach > 0) {
            return index - leftReach;
        }
        return index + rightReach;
    }
}
