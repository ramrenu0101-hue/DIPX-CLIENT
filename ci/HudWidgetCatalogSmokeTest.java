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
        check(widgets.size() == modules.size(), "every implemented module must have one HUD tile");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < modules.size(); i++) {
            var module = modules.get(i);
            var widget = widgets.get(i);
            check(widget.name().equals(module.name()), "catalog preserves registry order and names");
            check(widget.id().equals(HudWidgetCatalog.idFor(module.name())), "stable ID derives from module name");
            check(ids.add(widget.id()), "widget IDs must be unique");
            check(widget.logicalWidth() > 0 && widget.logicalHeight() > 0, "widget geometry must be positive");
            check(widget.enabled() == module.enabled(), "tile state reflects the real module toggle");
            check(HudWidgetCatalog.find(widget.id()).equals(widget), "widget lookup resolves exact descriptor");
        }
        check(HudWidgetCatalog.find("../invalid") == null, "unknown IDs do not resolve");
        boolean rejected = false;
        try { HudWidgetCatalog.idFor("   "); } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "blank module names cannot create IDs");
        System.out.println("DIPX HUD widget catalog PASS: " + widgets.size() + " real modules, stable unique IDs and live toggle state.");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
