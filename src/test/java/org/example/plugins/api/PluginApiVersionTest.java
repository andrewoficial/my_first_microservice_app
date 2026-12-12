package org.example.plugins.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PluginApiVersionTest {

    @Test
    @DisplayName("Мажорная версия 1 подходит, 2 и битая строка — нет")
    void checksMajorOnly() {
        assertTrue(PluginApiVersion.isCompatible("1.0.0"));
        assertTrue(PluginApiVersion.isCompatible("1.9"));
        assertFalse(PluginApiVersion.isCompatible("2.0.0"));
        assertFalse(PluginApiVersion.isCompatible("bogus"));
        assertFalse(PluginApiVersion.isCompatible(null));
        assertEquals(1, PluginApiVersion.major(PluginApiVersion.CURRENT));
    }
}
