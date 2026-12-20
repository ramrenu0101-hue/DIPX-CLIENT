package com.dipx.client.gui;

import com.dipx.client.module.DIPXModule;
import com.dipx.client.module.ModuleRegistry;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Explicit registry-backed descriptors for HUD modules whose output is
 * actually rendered by DIPXClient. Names are intentionally allow-listed:
 * a future utility module ending in "HUD" must not silently become an
 * editable but non-rendering widget.
 */
public final class HudWidgetCatalog {
    private static final Set<String> HUD_OUTPUT_MODULES = Set.of(
            "Movement Telemetry HUD", "Web Escape HUD", "Coordinates HUD",
            "Totem Counter", "Wind Charge Counter", "Armor HUD", "Target Info HUD",
            "Mace Smash HUD", "Mace Landing HUD", "Mace Inventory HUD",
            "Spear Inventory HUD", "Breach Status HUD", "Shield Status HUD",
            "Weapon Swap HUD", "Attack Cooldown HUD", "Spear Assist HUD",
            "Spear Charge HUD", "Pearl Trajectory HUD"
    );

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
        return module != null && HUD_OUTPUT_MODULES.contains(module.name());
    }

    private static Widget from(DIPXModule module) {
        int width = switch (module.name()) {
            case "Spear Assist HUD", "Spear Charge HUD" -> 280;
            case "Armor HUD", "Target Info HUD", "Movement Telemetry HUD",
                    "Weapon Swap HUD", "Attack Cooldown HUD" -> 220;
            default -> 180;
        };
        int height = switch (module.name()) {
            case "Spear Assist HUD", "Spear Charge HUD" -> 42;
            case "Pearl Trajectory HUD" -> 106;
            default -> 24;
        };
        return new Widget(idFor(module.name()), module.name(), module.description(),
                width, height, module.enabled());
    }
}
