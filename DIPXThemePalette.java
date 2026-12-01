package com.dipx.client.gui;

/**
 * A complete, deterministic DIPX dark theme. Each preset changes the accent
 * and subtly tints the backdrop, panel, surfaces, cards and hover state while
 * retaining high-contrast dark values for small mobile displays.
 */
public record DIPXThemePalette(
        int accent,
        int backdrop,
        int panel,
        int surface,
        int card,
        int hover,
        int mutedText
) {
    public static final int COUNT = 40;

    public static DIPXThemePalette of(int index) {
        int safeIndex = Math.floorMod(index, COUNT);
        // Start in DIPX violet rather than red; the golden-angle sequence
        // spreads the remaining presets around the full hue wheel.
        double hue = ((285.0 + safeIndex * 137.508) % 360.0) / 60.0;
        double saturation = 0.58 + (safeIndex % 5) * 0.065;
        double value = 0.74 + ((safeIndex / 5) % 2) * 0.10;
        double chroma = value * saturation;
        double secondary = chroma * (1.0 - Math.abs(hue % 2.0 - 1.0));
        double match = value - chroma;
        double red, green, blue;
        if (hue < 1.0) { red = chroma; green = secondary; blue = 0.0; }
        else if (hue < 2.0) { red = secondary; green = chroma; blue = 0.0; }
        else if (hue < 3.0) { red = 0.0; green = chroma; blue = secondary; }
        else if (hue < 4.0) { red = 0.0; green = secondary; blue = chroma; }
        else if (hue < 5.0) { red = secondary; green = 0.0; blue = chroma; }
        else { red = chroma; green = 0.0; blue = secondary; }
        int r = channel(red + match);
        int g = channel(green + match);
        int b = channel(blue + match);
        int accent = 0xFF000000 | (r << 16) | (g << 8) | b;

        return new DIPXThemePalette(
                accent,
                blend(accent, 0xFF0B0912, 0.035),
                blend(accent, 0xFF14131D, 0.070),
                blend(accent, 0xFF1D1A27, 0.105),
                blend(accent, 0xFF25232E, 0.090),
                blend(accent, 0xFF302B3A, 0.180),
                blend(accent, 0xFFAAA0B9, 0.100)
        );
    }

    private static int channel(double value) {
        return Math.max(0, Math.min(255, (int) Math.round(value * 255.0)));
    }

    private static int blend(int foreground, int background, double amount) {
        double t = Math.max(0.0, Math.min(1.0, amount));
        int r = channel(((foreground >> 16) & 255) / 255.0 * t
                + ((background >> 16) & 255) / 255.0 * (1.0 - t));
        int g = channel(((foreground >> 8) & 255) / 255.0 * t
                + ((background >> 8) & 255) / 255.0 * (1.0 - t));
        int b = channel((foreground & 255) / 255.0 * t
                + (background & 255) / 255.0 * (1.0 - t));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
