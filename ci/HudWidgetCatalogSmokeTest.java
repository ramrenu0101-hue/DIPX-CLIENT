package com.dipx.client.ci;

import com.dipx.client.gui.HudWidgetCatalog;
import com.dipx.client.module.ModuleRegistry;
import java.util.HashSet;
import java.util.Set;

/** Registry-to-HUD descriptor consistency and stable-ID regression tests. */
public final class HudWidgetCatalogSmokeTest {
    public static void main(String[] args) {
        ModuleRegistry.registerDefaults();
        var modules = ModuleRegistry.all();
        var widgets = HudWidgetCatalog.all();
        long hudModules = modules.stream()
                .filter(module -> module.name().endsWith("HUD") || module.name().endsWith("Counter"))
                .count();
        check(widgets.size() == hudModules, "only modules with actual HUD output receive editor tiles");
        Set<String> ids = new HashSet<>();
        int previousIndex = -1;
        for (var widget : widgets) {
            var module = modules.stream().filter(candidate -> candidate.name().equals(widget.name()))
                    .findFirst().orElse(null);
            check(module != null, "every HUD tile must correspond to a registered module");
            int moduleIndex = modules.indexOf(module);
            check(moduleIndex > previousIndex, "catalog preserves registry order");
            previousIndex = moduleIndex;
            check(widget.id().equals(HudWidgetCatalog.idFor(module.name())), "stable ID derives from module name");
            check(ids.add(widget.id()), "widget IDs must be unique");
            check(widget.logicalWidth() > 0 && widget.logicalHeight() > 0, "widget geometry must be positive");
            check(widget.enabled() == module.enabled(), "tile state reflects the real module toggle");
            check(HudWidgetCatalog.find(widget.id()).equals(widget), "widget lookup resolves exact descriptor");
        }
        check(HudWidgetCatalog.find("fullbright") == null, "non-HUD utility modules are not exposed as HUD widgets");
        check(HudWidgetCatalog.find("toggle-sprint") == null, "movement actions without HUD output are not exposed as widgets");
        check(HudWidgetCatalog.find("../invalid") == null, "unknown IDs do not resolve");
        boolean rejected = false;
        try { HudWidgetCatalog.idFor("   "); } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "blank module names cannot create IDs");
        System.out.println("DIPX HUD widget catalog PASS: " + widgets.size()
                + " real HUD modules, stable unique IDs and live toggle state.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
