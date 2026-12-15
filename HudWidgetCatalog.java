package com.dipx.client.gui;

import com.dipx.client.module.DIPXModule;
import com.dipx.client.module.ModuleRegistry;
import java.util.List;
import java.util.Locale;

/** Stable, registry-backed descriptors for independently movable HUD module tiles. */
public final class HudWidgetCatalog {
    private HudWidgetCatalog() {}

    public record Widget(String id, String name, String description, int logicalWidth,
                         int logicalHeight, boolean enabled) {}

    public static List<Widget> all() {
        return ModuleRegistry.all().stream().filter(HudWidgetCatalog::hasHudOutput)
                .map(HudWidgetCatalog::from).toList();
    }

    public static Widget find(String id) {
        if (id == null || id.isBlank()) return null;
        return all().stream().filter(widget -> widget.id().equals(id)).findFirst().orElse(null);
    }

    public static String idFor(String moduleName) {
        if (moduleName == null || moduleName.isBlank()) {
            throw new IllegalArgumentException("module name is required");
        }
        String id = moduleName.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (id.isBlank()) throw new IllegalArgumentException("module name has no stable ID");
        return id;
    }

    private static boolean hasHudOutput(DIPXModule module) {
        return module.name().endsWith("HUD") || module.name().endsWith("Counter");
    }

    private static Widget from(DIPXModule module) {
        return new Widget(idFor(module.name()), module.name(), module.description(),
                164, 24, module.enabled());
    }
}
