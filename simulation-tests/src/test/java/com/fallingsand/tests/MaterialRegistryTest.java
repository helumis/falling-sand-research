package com.fallingsand.tests;

import com.fallingsand.core.material.MaterialDef;
import com.fallingsand.core.material.MaterialId;
import com.fallingsand.core.material.MaterialRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaterialRegistryTest {

    @Test
    void registersFourPhaseOneMaterialsWithExpectedProperties() {
        MaterialRegistry registry = MaterialRegistry.createDefault();
        assertEquals(4, registry.allDefinitions().size());

        MaterialDef air = registry.get(MaterialId.AIR);
        assertEquals("AIR", air.name());
        assertFalse(air.movable());

        MaterialDef wall = registry.get(MaterialId.WALL);
        assertEquals("WALL", wall.name());
        assertFalse(wall.movable());

        MaterialDef sand = registry.get(MaterialId.SAND);
        assertEquals("SAND", sand.name());
        assertTrue(sand.movable());
        assertTrue(sand.density() > registry.get(MaterialId.WATER).density());

        MaterialDef water = registry.get(MaterialId.WATER);
        assertEquals("WATER", water.name());
        assertTrue(water.movable());
        assertTrue(water.dispersionRate() > 0);
    }

    @Test
    void rejectsDuplicateAndUnregisteredLookups() {
        MaterialRegistry registry = MaterialRegistry.createDefault();
        assertThrows(IllegalArgumentException.class,
                () -> registry.register(new MaterialDef(MaterialId.SAND, "DUP", 1, true, 0, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> registry.get((byte) 99));
    }
}
