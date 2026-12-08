package com.fallingsand.visualizer;

/** Pure brush geometry and interpolated drag traversal. */
public final class BrushStroke {
    public enum Shape {
        CIRCLE,
        SQUARE
    }

    public static void paintLine(VisualizerController controller, int startX, int startY,
                                 int endX, int endY, int brushRadius, Shape shape,
                                 byte materialId) {
        if (brushRadius < 0) throw new IllegalArgumentException("brushRadius must be >= 0");
        rasterLine(startX, startY, endX, endY,
                (x, y) -> paintBrush(controller, x, y, brushRadius, shape, materialId));
    }

    public static void paintBrush(VisualizerController controller, int centerX, int centerY,
                                  int brushRadius, Shape shape, byte materialId) {
        if (brushRadius < 0) throw new IllegalArgumentException("brushRadius must be >= 0");
        for (int dy = -brushRadius; dy <= brushRadius; dy++) {
            for (int dx = -brushRadius; dx <= brushRadius; dx++) {
                if (shape == Shape.CIRCLE
                        && dx * dx + dy * dy > brushRadius * brushRadius) {
                    continue;
                }
                controller.paint(centerX + dx, centerY + dy, materialId);
            }
        }
    }

    public static void rasterLine(int startX, int startY, int endX, int endY,
                                  GridPointConsumer consumer) {
        int dx = Math.abs(endX - startX);
        int sx = startX < endX ? 1 : -1;
        int dy = -Math.abs(endY - startY);
        int sy = startY < endY ? 1 : -1;
        int error = dx + dy;
        int x = startX;
        int y = startY;
        while (true) {
            consumer.accept(x, y);
            if (x == endX && y == endY) break;
            int twiceError = 2 * error;
            if (twiceError >= dy) {
                error += dy;
                x += sx;
            }
            if (twiceError <= dx) {
                error += dx;
                y += sy;
            }
        }
    }

    @FunctionalInterface
    public interface GridPointConsumer {
        void accept(int x, int y);
    }
}
