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

    /** True only when two positive-area widget rectangles share visible area. */
    public static boolean overlaps(Bounds first, Bounds second) {
        if (first == null || second == null
                || first.width() <= 0 || first.height() <= 0
                || second.width() <= 0 || second.height() <= 0) return false;
        return (long) first.x() < (long) second.x() + second.width()
                && (long) second.x() < (long) first.x() + first.width()
                && (long) first.y() < (long) second.y() + second.height()
                && (long) second.y() < (long) first.y() + first.height();
    }

    /** Number of other widgets intersecting the indexed widget; invalid indices return zero. */
    public static int overlapCount(List<Bounds> bounds, int index) {
        if (bounds == null || index < 0 || index >= bounds.size()) return 0;
        Bounds selected = bounds.get(index);
        if (selected == null || selected.width() <= 0 || selected.height() <= 0) return 0;
        int count = 0;
        for (int i = 0; i < bounds.size(); i++) {
            if (i != index && overlaps(selected, bounds.get(i))) count++;
        }
        return count;
    }

    /** Counts each intersecting unordered pair exactly once. */
    public static long overlapPairCount(List<Bounds> bounds) {
        if (bounds == null || bounds.size() < 2) return 0L;
        long pairs = 0L;
        for (int first = 0; first < bounds.size() - 1; first++) {
            for (int second = first + 1; second < bounds.size(); second++) {
                if (overlaps(bounds.get(first), bounds.get(second))) pairs++;
            }
        }
        return pairs;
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
