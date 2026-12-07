package com.fallingsand.core.material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Registry mapping byte material IDs to immutable {@link MaterialDef} metadata.
 * Backed by a fixed 256-entry array for O(1) lookup without boxing or hash lookups.
 */
public final class MaterialRegistry {

    private static final int CAPACITY = 256;
    private final MaterialDef[] defsById = new MaterialDef[CAPACITY];
    private final List<MaterialDef> registered = new ArrayList<>();

    public MaterialRegistry() {
    }

    /**
     * Creates a registry pre-populated with the standard Phase 1 materials:
     * AIR, WALL, SAND, and WATER.
     */
    public static MaterialRegistry createDefault() {
        MaterialRegistry registry = new MaterialRegistry();
        registry.register(new MaterialDef(MaterialId.AIR, "AIR", 0, false, 0, 0x101218FF));
        registry.register(new MaterialDef(MaterialId.WALL, "WALL", 1000, false, 0, 0x6E7681FF));
        registry.register(new MaterialDef(MaterialId.SAND, "SAND", 100, true, 0, 0xE6C26BFF));
        registry.register(new MaterialDef(MaterialId.WATER, "WATER", 50, true, 5, 0x3B82F6FF));
        return registry;
    }

    public void register(MaterialDef def) {
        Objects.requireNonNull(def, "def must not be null");
        int idx = def.id() & 0xFF;
        if (defsById[idx] != null) {
            throw new IllegalArgumentException("Material ID already registered: " + idx);
        }
        defsById[idx] = def;
        registered.add(def);
    }

    public MaterialDef get(byte id) {
        MaterialDef def = defsById[id & 0xFF];
        if (def == null) {
            throw new IllegalArgumentException("Unregistered material ID: " + (id & 0xFF));
        }
        return def;
    }

    public boolean isRegistered(byte id) {
        return defsById[id & 0xFF] != null;
    }

    public List<MaterialDef> allDefinitions() {
        return Collections.unmodifiableList(registered);
    }
}
