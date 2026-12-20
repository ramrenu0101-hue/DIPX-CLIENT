package com.dipx.client.gui;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Runtime bridge for the pure, normalized per-widget HUD layout model. */
public final class HudLayoutRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger("DIPX/HUD");
    private static final HudLayoutStore STORE = new HudLayoutStore();
    private static boolean loaded;

    /** Pixel-space bounds for one logical HUD widget at the current viewport. */
    public record View(int x, int y, double scale, int width, int height) {}

    private HudLayoutRuntime() {}

    private static Path file() {
        String override = System.getProperty("dipx.smoke.configDir");
        Path dir = override == null || override.isBlank()
                ? FabricLoader.getInstance().getConfigDir() : Path.of(override);
        return dir.resolve("dipx-hud-layout.properties");
    }

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            STORE.load(file());
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Could not load HUD layout; using default placement", error);
        }
    }

    /** Seed missing widgets into a readable two-column grid without changing saved placements. */
    public static synchronized void ensureDefaults(List<HudWidgetCatalog.Widget> widgets, int sw, int sh) {
        ensureLoaded();
        if (widgets == null) return;
        int viewportWidth = Math.max(1, sw);
        int viewportHeight = Math.max(1, sh);
        int rowY = Math.max(8, (int) Math.round(viewportHeight * 0.02));
        for (int index = 0; index < widgets.size(); index++) {
            HudWidgetCatalog.Widget widget = widgets.get(index);
            if (widget == null || widget.id() == null || STORE.contains(widget.id())) continue;
            int column = index % 2;
            if (column == 0) {
                int rowHeight = widget.logicalHeight();
                if (index + 1 < widgets.size() && widgets.get(index + 1) != null) {
                    rowHeight = Math.max(rowHeight, widgets.get(index + 1).logicalHeight());
                }
                rowY = Math.min(rowY, Math.max(0, viewportHeight - rowHeight - 8));
            }
            int x = column == 0 ? 8 : Math.max(8, viewportWidth / 2 + 8);
            STORE.set(widget.id(), new HudLayoutStore.Placement(
                    x / (double) viewportWidth, rowY / (double) viewportHeight, 1.0));
            View view = current(widget.id(), viewportWidth, viewportHeight,
                    widget.logicalWidth(), widget.logicalHeight());
            STORE.fitToViewport(widget.id(), viewportWidth, viewportHeight, view.width(), view.height());
            if (column == 1) {
                int previousHeight = widgets.get(index - 1) == null ? 0
                        : widgets.get(index - 1).logicalHeight();
                rowY += Math.max(previousHeight, widget.logicalHeight()) + 6;
            }
        }
    }

    /**
     * Resolve a widget by stable ID. Logical dimensions are unscaled design
     * dimensions; every widget owns an independent normalized anchor and scale.
     */
    public static synchronized View current(String id, int sw, int sh,
                                            int logicalWidth, int logicalHeight) {
        ensureLoaded();
        if (id == null || id.isBlank() || logicalWidth < 0 || logicalHeight < 0) {
            throw new IllegalArgumentException("valid widget ID and logical dimensions are required");
        }
        sw = Math.max(1, sw);
        sh = Math.max(1, sh);
        HudLayoutStore.Placement p = STORE.get(id);
        int w = Math.max(1, (int) Math.round(logicalWidth * p.scale()));
        int h = Math.max(1, (int) Math.round(logicalHeight * p.scale()));
        int x = (int) Math.round(p.x() * sw);
        int y = (int) Math.round(p.y() * sh);
        x = Math.max(0, Math.min(Math.max(0, sw - w), x));
        y = Math.max(0, Math.min(Math.max(0, sh - h), y));
        return new View(x, y, p.scale(), w, h);
    }

    /** Backwards-compatible combined-panel view. */
    public static synchronized View current(int sw, int sh) {
        return current("main", sw, sh, 236, 244);
    }

    public static synchronized View drag(String id, double dx, double dy, int sw, int sh,
                                         int logicalWidth, int logicalHeight) {
        ensureLoaded();
        View before = current(id, sw, sh, logicalWidth, logicalHeight);
        STORE.dragWithin(id, dx, dy, Math.max(1, sw), Math.max(1, sh),
                before.width(), before.height());
        return current(id, sw, sh, logicalWidth, logicalHeight);
    }

    /** Backwards-compatible combined-panel drag. */
    public static synchronized View drag(double dx, double dy, int sw, int sh) {
        return drag("main", dx, dy, sw, sh, 236, 244);
    }

    public static synchronized View resize(String id, double delta, int sw, int sh,
                                           int logicalWidth, int logicalHeight) {
        ensureLoaded();
        STORE.resize(id, delta);
        View resized = current(id, sw, sh, logicalWidth, logicalHeight);
        STORE.fitToViewport(id, Math.max(1, sw), Math.max(1, sh),
                resized.width(), resized.height());
        return current(id, sw, sh, logicalWidth, logicalHeight);
    }

    /** Backwards-compatible combined-panel resize. */
    public static synchronized View resize(double delta, int sw, int sh) {
        return resize("main", delta, sw, sh, 236, 244);
    }

    public static synchronized View reset(String id, int sw, int sh,
                                          int logicalWidth, int logicalHeight) {
        ensureLoaded();
        STORE.set(id, new HudLayoutStore.Placement(.02, .02, 1.0));
        return current(id, sw, sh, logicalWidth, logicalHeight);
    }

    /** Backwards-compatible combined-panel reset. */
    public static synchronized View reset(int sw, int sh) {
        return reset("main", sw, sh, 236, 244);
    }


    /** A logical widget descriptor in HUD paint order (last entry is topmost). */
    public record Widget(String id, int logicalWidth, int logicalHeight) {}

    /**
     * Selects the topmost widget using the exact viewport-resolved bounds used
     * by rendering. The input list must be supplied in paint order.
     */
    public static synchronized String hitTest(List<Widget> widgets, int sw, int sh,
                                               double pointerX, double pointerY) {
        if (widgets == null) return null;
        List<String> ids = new ArrayList<>(widgets.size());
        List<HudWidgetGeometry.Bounds> bounds = new ArrayList<>(widgets.size());
        for (Widget widget : widgets) {
            if (widget == null || widget.id() == null || widget.id().isBlank()
                    || widget.logicalWidth() <= 0 || widget.logicalHeight() <= 0) {
                ids.add(null);
                bounds.add(null);
                continue;
            }
            View view;
            try {
                view = current(widget.id(), sw, sh, widget.logicalWidth(), widget.logicalHeight());
            } catch (IllegalArgumentException invalid) {
                ids.add(null);
                bounds.add(null);
                continue;
            }
            ids.add(widget.id());
            bounds.add(new HudWidgetGeometry.Bounds(view.x(), view.y(), view.width(), view.height()));
        }
        return HudWidgetGeometry.topmost(ids, bounds, pointerX, pointerY);
    }

    public static synchronized boolean save() {
        ensureLoaded();
        try {
            STORE.save(file());
            return true;
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Could not save HUD layout", error);
            return false;
        }
    }
}
