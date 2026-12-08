package com.fallingsand.visualizer;

/** Pure simulation frame accumulator. Keeps pause/speed independence from rendering FPS. */
public final class SimulationClock {
    private float accumulator;

    public int advance(float frameSeconds, float ticksPerSecond) {
        if (frameSeconds < 0.0f) throw new IllegalArgumentException("frameSeconds must be >= 0");
        if (ticksPerSecond <= 0.0f) throw new IllegalArgumentException("ticksPerSecond must be > 0");
        accumulator += frameSeconds;
        float interval = 1.0f / ticksPerSecond;
        int ticks = 0;
        while (accumulator + 1e-9f >= interval && ticks < 20) {
            accumulator -= interval;
            ticks++;
        }
        if (ticks == 20) accumulator = 0.0f;
        if (accumulator < 0.0f) accumulator = 0.0f;
        return ticks;
    }

    public void reset() {
        accumulator = 0.0f;
    }

    public float accumulator() {
        return accumulator;
    }
}
