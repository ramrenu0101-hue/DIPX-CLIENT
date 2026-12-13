package com.dipx.client.gui;

import java.util.List;

/** Pure pointer hit-testing primitives shared by the HUD editor and its tests. */
public final class HudWidgetGeometry {
    private HudWidgetGeometry() {}

    public record Bounds(int x, int y, int width, int height) {
        public boolean contains(double px, double py) {
            return Double.isFinite(px) && Double.isFinite(py)
                    && width > 0 && height > 0
                    && px >= x && py >= y && px < (double) x + width && py < (double) y + height;
        }
    }

    /** Reverse paint order so overlapping widgets select the visually topmost one. */
    public static String topmost(List<String> paintOrder, List<Bounds> bounds, double x, double y) {
        if (paintOrder == null || bounds == null || paintOrder.size() != bounds.size()
                || !Double.isFinite(x) || !Double.isFinite(y)) return null;
        for (int i = paintOrder.size() - 1; i >= 0; i--) {
            String id = paintOrder.get(i);
            Bounds box = bounds.get(i);
            if (id != null && !id.isBlank() && box != null && box.contains(x, y)) return id;
        }
        return null;
    }
}
