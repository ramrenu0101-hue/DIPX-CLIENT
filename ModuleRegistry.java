package com.dipx.client.module;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Registry contains only modules with real behavior wired in DIPXClient. */
public final class ModuleRegistry {
    private static final List<DIPXModule> MODULES = new ArrayList<>();
    private static boolean registered;

    private ModuleRegistry() {}

    private static void add(List<DIPXModule> target, String name,
                            String description, ModuleCategory category) {
        target.add(new DIPXModule(name, description, category));
    }

    /**
     * Builds the registry atomically and safely tolerates repeated initializer
     * calls. The registered flag is set only after all entries validate.
     */
    public static synchronized void registerDefaults() {
        if (registered) return;

        List<DIPXModule> pending = new ArrayList<>();
        add(pending, "FullBright", "Gamma visibility", ModuleCategory.RENDER);
        add(pending, "Toggle Sprint", "Sprint while moving", ModuleCategory.MOVEMENT);
        add(pending, "Movement Telemetry HUD", "Speed, vertical motion and movement state", ModuleCategory.MOVEMENT);
        add(pending, "Web Escape HUD", "Cobweb contact and movement feedback for manual escape", ModuleCategory.MOVEMENT);
        add(pending, "Coordinates HUD", "Live XYZ coordinates", ModuleCategory.PLAYER);
        add(pending, "Totem Counter", "Carried totem count", ModuleCategory.PLAYER);
        add(pending, "Wind Charge Counter", "Wind charge count", ModuleCategory.PLAYER);
        add(pending, "Armor HUD", "Equipped armor status", ModuleCategory.PLAYER);
        add(pending, "Target Info HUD", "Target name and range", ModuleCategory.COMBAT);
        add(pending, "Mace Smash HUD", "Vanilla smash readiness, fall distance and descent speed", ModuleCategory.MACE_PVP);
        add(pending, "Mace Landing HUD", "Floor gap and approximate landing ticks for manual smash timing", ModuleCategory.MACE_PVP);
        add(pending, "Mace Inventory HUD", "Mace count", ModuleCategory.MACE_PVP);
        add(pending, "Spear Inventory HUD", "Spear count", ModuleCategory.SPEAR_PVP);
        add(pending, "Breach Status HUD", "Target armor status", ModuleCategory.COMBAT);
        add(pending, "Shield Status HUD", "Crosshair player shield state and durability", ModuleCategory.COMBAT);
        add(pending, "Weapon Swap HUD", "Held item and slot", ModuleCategory.COMBAT);
        add(pending, "Attack Cooldown HUD", "Manual attack timing", ModuleCategory.COMBAT);
        add(pending, "Spear Assist HUD", "Spear hotbar slot and target range", ModuleCategory.SPEAR_PVP);
        add(pending, "Spear Charge HUD", "Live spear charge and movement speed", ModuleCategory.SPEAR_PVP);
        add(pending, "Pearl Trajectory HUD", "Ender pearl centreline arc and collision preview", ModuleCategory.COMBAT);

        Set<String> names = new HashSet<>();
        for (DIPXModule module : pending) {
            if (module.name() == null || module.name().isBlank()
                    || module.description() == null || module.description().isBlank()
                    || module.category() == null || !names.add(module.name())) {
                throw new IllegalStateException("Invalid or duplicate DIPX module: " + module.name());
            }
        }

        MODULES.addAll(pending);
        registered = true;
    }

    /** Returns an immutable snapshot, never a mutable view of registry state. */
    public static synchronized List<DIPXModule> all() {
        return List.copyOf(MODULES);
    }

    /**
     * Empty queries stay scoped to the selected category. A non-empty query
     * searches the complete registry so users can find modules without first
     * guessing their category. Results preserve registry order for stable UI.
     */
    public static synchronized List<DIPXModule> search(ModuleCategory category, String query) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        boolean globalSearch = !normalized.isEmpty();
        return MODULES.stream()
                .filter(module -> globalSearch || module.category() == category)
                .filter(module -> normalized.isEmpty()
                        || module.name().toLowerCase(Locale.ROOT).contains(normalized)
                        || module.description().toLowerCase(Locale.ROOT).contains(normalized))
                .toList();
    }

    public static synchronized long enabledCount() {
        return MODULES.stream().filter(DIPXModule::enabled).count();
    }
}
