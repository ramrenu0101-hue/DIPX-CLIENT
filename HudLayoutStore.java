package com.dipx.client.gui;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Persistent, resolution-independent HUD geometry.
 *
 * Coordinates are normalized to the usable screen area. The editor can drag
 * anchors without storing device-specific pixels; scale is per element.
 * This class deliberately has no Minecraft dependency so the geometry and
 * persistence contract can be regression-tested on a plain JVM.
 */
public final class HudLayoutStore {
    public static final double MIN_SCALE = 0.65;
    public static final double MAX_SCALE = 1.60;

    public record Placement(double x, double y, double scale) {
        public Placement {
            x = clamp(finiteOr(x, 0.02), 0.0, 1.0);
            y = clamp(finiteOr(y, 0.02), 0.0, 1.0);
            scale = clamp(finiteOr(scale, 1.0), MIN_SCALE, MAX_SCALE);
        }
    }

    private final Map<String, Placement> placements = new LinkedHashMap<>();

    public Placement get(String id) {
        requireId(id);
        return placements.getOrDefault(id, new Placement(0.02, 0.02, 1.0));
    }

    public boolean contains(String id) {
        requireId(id);
        return placements.containsKey(id);
    }

    public void set(String id, Placement placement) {
        requireId(id);
        if (placement == null) throw new IllegalArgumentException("placement is required");
        placements.put(id, placement);
    }

    /** Move an element by screen pixels while retaining a normalized anchor. */
    public Placement drag(String id, double deltaX, double deltaY,
                          int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0
                || !Double.isFinite(deltaX) || !Double.isFinite(deltaY)) {
            throw new IllegalArgumentException("valid screen and drag dimensions are required");
        }
        Placement old = get(id);
        Placement moved = new Placement(old.x() + deltaX / screenWidth,
                old.y() + deltaY / screenHeight, old.scale());
        set(id, moved);
        return moved;
    }

    /**
     * Drag an element while keeping its full scaled bounds inside the viewport.
     * Coordinates remain normalized, but the maximum anchor accounts for the
     * element dimensions so an edge drag cannot persist an off-screen widget.
     */
    public Placement dragWithin(String id, double deltaX, double deltaY,
                                int screenWidth, int screenHeight,
                                int elementWidth, int elementHeight) {
        if (screenWidth <= 0 || screenHeight <= 0 || elementWidth < 0 || elementHeight < 0
                || !Double.isFinite(deltaX) || !Double.isFinite(deltaY)) {
            throw new IllegalArgumentException("valid viewport, element and drag dimensions are required");
        }
        Placement old = get(id);
        double maxX = Math.max(0, screenWidth - elementWidth) / (double) screenWidth;
        double maxY = Math.max(0, screenHeight - elementHeight) / (double) screenHeight;
        Placement moved = new Placement(
                clamp(old.x() + deltaX / screenWidth, 0.0, maxX),
                clamp(old.y() + deltaY / screenHeight, 0.0, maxY),
                old.scale());
        set(id, moved);
        return moved;
    }

    /** Keep a resized element fully visible without changing its scale. */
    public Placement fitToViewport(String id, int screenWidth, int screenHeight,
                                   int elementWidth, int elementHeight) {
        if (screenWidth <= 0 || screenHeight <= 0 || elementWidth < 0 || elementHeight < 0) {
            throw new IllegalArgumentException("valid viewport and element dimensions are required");
        }
        Placement old = get(id);
        double maxX = Math.max(0, screenWidth - elementWidth) / (double) screenWidth;
        double maxY = Math.max(0, screenHeight - elementHeight) / (double) screenHeight;
        Placement fitted = new Placement(clamp(old.x(), 0.0, maxX),
                clamp(old.y(), 0.0, maxY), old.scale());
        set(id, fitted);
        return fitted;
    }

    /** Change only the selected element's scale; positions remain untouched. */
    public Placement resize(String id, double scaleDelta) {
        if (!Double.isFinite(scaleDelta)) {
            throw new IllegalArgumentException("scale delta must be finite");
        }
        Placement old = get(id);
        Placement resized = new Placement(old.x(), old.y(), old.scale() + scaleDelta);
        set(id, resized);
        return resized;
    }

    public Map<String, Placement> snapshot() {
        return Map.copyOf(placements);
    }

    public void load(Path file) throws IOException {
        placements.clear();
        if (!Files.isRegularFile(file)) return;
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(file)) {
            properties.load(input);
        }
        for (String id : properties.stringPropertyNames()) {
            if (!id.startsWith("element.")) continue;
            String key = id.substring("element.".length());
            if (!validId(key)) continue;
            try {
                String[] values = properties.getProperty(id, "").split(",", -1);
                if (values.length != 3) continue;
                double x = Double.parseDouble(values[0]);
                double y = Double.parseDouble(values[1]);
                double scale = Double.parseDouble(values[2]);
                if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(scale)) continue;
                placements.put(key, new Placement(x, y, scale));
            } catch (NumberFormatException ignored) {
                // Ignore one malformed element without discarding valid placements.
            }
        }
    }

    public void save(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Properties properties = new Properties();
        for (Map.Entry<String, Placement> entry : placements.entrySet()) {
            Placement p = entry.getValue();
            properties.setProperty("element." + entry.getKey(),
                    Double.toString(p.x()) + "," + Double.toString(p.y()) + ","
                            + Double.toString(p.scale()));
        }
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                properties.store(output, "DIPX per-element HUD layout");
            }
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void requireId(String id) {
        if (!validId(id)) throw new IllegalArgumentException("invalid HUD element id");
    }

    private static boolean validId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9._-]{0,63}");
    }

    private static double finiteOr(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
