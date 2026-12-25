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

        check(HudWidgetGeometry.overlaps(lower, upper),
                "intersecting widget rectangles are detected");
        check(HudWidgetGeometry.overlaps(upper, lower),
                "overlap detection is symmetric");
        check(!HudWidgetGeometry.overlaps(lower,
                new HudWidgetGeometry.Bounds(110, 10, 20, 20)),
                "touching edges do not count as visible overlap");
        check(!HudWidgetGeometry.overlaps(lower,
                new HudWidgetGeometry.Bounds(0, 0, 0, 20)),
                "zero-area widgets do not count as overlap");
        check(HudWidgetGeometry.overlapCount(List.of(lower, upper,
                        new HudWidgetGeometry.Bounds(200, 10, 30, 20)), 0) == 1,
                "overlap count reports only other intersecting widgets");
        check(HudWidgetGeometry.overlapCount(List.of(lower, upper), 1) == 1,
                "overlap count works for every selected index");
        var third = new HudWidgetGeometry.Bounds(70, 25, 30, 20);
        check(HudWidgetGeometry.overlapPairCount(List.of(lower, upper, third)) == 3L,
                "three mutually intersecting widgets report three unique pairs");
        check(HudWidgetGeometry.overlapPairCount(List.of(lower, upper,
                        new HudWidgetGeometry.Bounds(200, 10, 30, 20))) == 1L,
                "disjoint widgets do not inflate the unique pair count");
        check(HudWidgetGeometry.overlapPairCount(List.of(lower)) == 0L
                        && HudWidgetGeometry.overlapPairCount(List.of()) == 0L
                        && HudWidgetGeometry.overlapPairCount(null) == 0L,
                "empty and null widget lists report no overlap pairs");
        check(HudWidgetGeometry.overlapCount(List.of(lower, upper), -1) == 0
                        && HudWidgetGeometry.overlapCount(List.of(lower, upper), 2) == 0,
                "invalid overlap indices are harmless");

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
        System.out.println("HUD widget geometry smoke PASS: hit-testing, overlap warnings and edge cases");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
