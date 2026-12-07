package com.fallingsand.core.material;

import java.util.Objects;

/**
 * Immutable static definition for a material type, decoupled from per-cell grid state.
 *
 * @param id             unique unsigned byte ID (0..255)
 * @param name           human-readable material name
 * @param density        relative material density
 * @param movable        whether the material actively attempts to move each tick
 * @param dispersionRate maximum horizontal movement / lookahead distance per tick (for fluids)
 * @param colorRgba      packed 32-bit RGBA color (0xRRGGBBAA) for decoupled rendering
 */
public record MaterialDef(
        byte id,
        String name,
        int density,
        boolean movable,
        int dispersionRate,
        int colorRgba
) {
    public MaterialDef {
        Objects.requireNonNull(name, "name must not be null");
        if (dispersionRate < 0) {
            throw new IllegalArgumentException("dispersionRate must be >= 0");
        }
    }
}
