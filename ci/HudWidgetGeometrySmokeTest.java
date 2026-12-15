package com.dipx.client.ci;

import com.dipx.client.gui.HudWidgetGeometry;
import java.util.List;

/** Dependency-free HUD widget selection regression tests. */
public final class HudWidgetGeometrySmokeTest {
    public static void main(String[] args) {
        var lower = new HudWidgetGeometry.Bounds(10, 10, 100, 40);
        var upper = new HudWidgetGeometry.Bounds(50, 20, 80, 40);
        check(lower.contains(10, 10), "inclusive top-left edge");
        check(!lower.contains(110, 20), "exclusive right edge");
        check(!lower.contains(20, 50), "exclusive bottom edge");
        check(!lower.contains(Double.NaN, 12), "non-finite pointer rejected");

        String selected = HudWidgetGeometry.topmost(
                List.of("movement", "combat"), List.of(lower, upper), 60, 30);
        check("combat".equals(selected), "overlap selects last painted widget");
        check("movement".equals(HudWidgetGeometry.topmost(
                List.of("movement", "combat"), List.of(lower, upper), 20, 20)),
                "non-overlap selects containing widget");
        check(HudWidgetGeometry.topmost(
                List.of("movement", "combat"), List.of(lower, upper), 140, 60) == null,
                "outside pointer selects nothing");
        check(HudWidgetGeometry.topmost(
                List.of("movement"), List.of(lower, upper), 20, 20) == null,
                "mismatched descriptors rejected");
        check(HudWidgetGeometry.topmost(null, List.of(), 20, 20) == null,
                "null paint order rejected");
        check(HudWidgetGeometry.topmost(
                List.of("movement"), List.of(new HudWidgetGeometry.Bounds(0, 0, 0, 10)), 0, 0) == null,
                "zero-sized widget is not selectable");
        System.out.println("HUD widget geometry smoke PASS");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
