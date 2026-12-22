package com.dipx.client.ci;

import com.dipx.client.gui.HudLayoutStore;

import java.nio.file.Files;
import java.nio.file.Path;

/** Pure-JVM regression checks for the persistent HUD editor geometry model. */
public final class HudLayoutStoreSmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        HudLayoutStore store = new HudLayoutStore();
        HudLayoutStore.Placement initial = store.get("combat");
        check(initial.x() == 0.02 && initial.y() == 0.02 && initial.scale() == 1.0,
                "Default placement should be stable and resolution independent");

        HudLayoutStore.Placement moved = store.drag("combat", 160, 90, 800, 600);
        check(Math.abs(moved.x() - 0.22) < 1.0e-9
                        && Math.abs(moved.y() - 0.17) < 1.0e-9,
                "Pixel drag was not normalized to the current viewport");
        HudLayoutStore.Placement resized = store.resize("combat", 0.25);
        check(Math.abs(resized.scale() - 1.25) < 1.0e-9
                        && resized.x() == moved.x() && resized.y() == moved.y(),
                "Resize must preserve the dragged anchor");

        // A real editor gesture must mutate only the selected widget. Keep a
        // second widget deliberately close so accidental shared-state updates
        // are detected even when both would remain inside the viewport.
        store.set("combat", new HudLayoutStore.Placement(0.12, 0.18, 1.0));
        store.set("inventory", new HudLayoutStore.Placement(0.58, 0.34, 0.9));
        HudLayoutStore.Placement inventoryBefore = store.get("inventory");
        HudLayoutStore.Placement combatBefore = store.get("combat");
        HudLayoutStore.Placement combatAfterDrag =
                store.dragWithin("combat", 73, -29, 800, 600, 180, 24);
        check(combatAfterDrag.x() != combatBefore.x()
                        && combatAfterDrag.y() != combatBefore.y(),
                "Dragging the selected widget must update its own anchor");
        check(store.get("inventory").equals(inventoryBefore),
                "Dragging one widget must not move another widget");
        HudLayoutStore.Placement combatAfterResize = store.resize("combat", 0.2);
        check(combatAfterResize.scale() > combatAfterDrag.scale(),
                "Resizing the selected widget must update its own scale");
        check(combatAfterResize.x() == combatAfterDrag.x()
                        && combatAfterResize.y() == combatAfterDrag.y(),
                "Resizing must preserve the selected widget anchor");
        check(store.get("inventory").equals(inventoryBefore),
                "Resizing one widget must not change another widget's anchor or scale");

        store.set("edge", new HudLayoutStore.Placement(0.5, 0.5, 1.0));
        HudLayoutStore.Placement edgeDrag = store.dragWithin("edge", 900, 700, 1000, 800, 240, 160);
        check(Math.abs(edgeDrag.x() - 0.76) < 1.0e-9
                        && Math.abs(edgeDrag.y() - 0.80) < 1.0e-9,
                "Dragging must clamp the entire widget, not only its anchor, to the viewport");
        HudLayoutStore.Placement edgeResize = store.fitToViewport("edge", 1000, 800, 400, 220);
        check(Math.abs(edgeResize.x() - 0.60) < 1.0e-9
                        && Math.abs(edgeResize.y() - 0.725) < 1.0e-9,
                "A larger resized widget must be repositioned fully inside the viewport");
        check(edgeResize.scale() == edgeDrag.scale(),
                "Viewport fitting must not modify the chosen scale");

        HudLayoutStore.Placement bounded = new HudLayoutStore.Placement(4.0, -2.0, 9.0);
        check(bounded.x() == 1.0 && bounded.y() == 0.0
                        && bounded.scale() == HudLayoutStore.MAX_SCALE,
                "Placement values must clamp to safe normalized bounds");
        check(new HudLayoutStore.Placement(0.5, 0.5, Double.NaN).scale() == 1.0,
                "Non-finite scale must use the safe default");

        Path directory = Files.createTempDirectory("dipx-hud-layout");
        Path file = directory.resolve("dipx-hud-layout.properties");
        try {
            store.set("combat", resized);
            store.set("inventory", new HudLayoutStore.Placement(0.7, 0.8, 0.9));
            store.save(file);
            HudLayoutStore loaded = new HudLayoutStore();
            loaded.load(file);
            check(loaded.get("combat").equals(resized)
                            && loaded.get("inventory").equals(store.get("inventory")),
                    "Per-element position and scale must survive disk reload");

            Files.writeString(file, "element.valid=0.3,0.4,1.1\\n"
                    + "element.bad=NaN,0.4,1.0\\n"
                    + "element.broken=not-a-number\\n"
                    + "element.unsafe/path=0.1,0.1,1.0\\n");
            loaded.load(file);
            check(loaded.get("valid").equals(new HudLayoutStore.Placement(0.3, 0.4, 1.1)),
                    "A valid entry should load beside malformed entries");
            check(loaded.get("bad").equals(new HudLayoutStore.Placement(0.02, 0.02, 1.0)),
                    "Non-finite entry must be ignored");
            check(!loaded.snapshot().containsKey("unsafe/path"),
                    "Invalid element IDs must be ignored");

            boolean invalidIdRejected = false;
            try {
                loaded.set("../escape", new HudLayoutStore.Placement(0.0, 0.0, 1.0));
            } catch (IllegalArgumentException expected) {
                invalidIdRejected = true;
            }
            check(invalidIdRejected, "Element IDs must not allow path traversal");

            boolean invalidViewportRejected = false;
            try {
                loaded.drag("valid", 2, 2, 0, 600);
            } catch (IllegalArgumentException expected) {
                invalidViewportRejected = true;
            }
            check(invalidViewportRejected, "Zero-sized viewports must not corrupt placement");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
        System.out.println("DIPX HUD layout regression PASS: normalized drag, independent widget drag/resize, clamping, atomic persistence, malformed entries and safe IDs.");
    }
}
