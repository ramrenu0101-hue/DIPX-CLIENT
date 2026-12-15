package com.dipx.client.gui;

/**
 * Pure geometry for the DIPX screen. Kept separate from Minecraft rendering so
 * the responsive layout can be regression-tested without starting a game.
 */
public record DIPXLayout(
        int panelX,
        int panelY,
        int panelWidth,
        int panelHeight,
        int sidebarWidth,
        int contentX,
        int contentWidth,
        int columns,
        int cardWidth,
        int cardHeight,
        int rowGap,
        int contentTop,
        int footerHeight,
        int perPage,
        int categoryTop,
        int categorySlots
) {
    public static DIPXLayout calculate(int screenWidth, int screenHeight) {
        return calculate(screenWidth, screenHeight, 1.0);
    }

    public static DIPXLayout calculate(int screenWidth, int screenHeight, double requestedScale) {
        int safeWidth = Math.max(1, screenWidth);
        int safeHeight = Math.max(1, screenHeight);
        double scale = Double.isFinite(requestedScale)
                ? Math.max(0.85, Math.min(1.15, requestedScale)) : 1.0;

        int panelWidth = Math.max(1, Math.min((int) Math.round(470 * scale), safeWidth - 12));
        int panelHeight = Math.max(1, Math.min((int) Math.round(292 * scale), safeHeight - 12));
        int panelX = (safeWidth - panelWidth) / 2;
        int panelY = (safeHeight - panelHeight) / 2;

        int sidebarWidth = Math.max(1, Math.min(132, panelWidth / 3));
        int contentX = Math.min(panelWidth, sidebarWidth + 14);
        int contentWidth = Math.max(0, panelWidth - contentX - 10);
        int columns = contentWidth >= 150 ? 2 : 1;
        int cardGap = 6;
        int cardWidth = Math.max(1, (contentWidth - cardGap * (columns - 1)) / columns);

        int footerHeight = Math.min(24, Math.max(16, panelHeight / 7));
        int desiredContentTop = Math.min(96, Math.max(88, panelHeight / 3 + 12));
        int contentTop = Math.min(desiredContentTop,
                Math.max(1, panelHeight - footerHeight - 9));
        int availableHeight = Math.max(0, panelHeight - contentTop - footerHeight - 8);
        int cardHeight = Math.max(1, Math.min(46, availableHeight));
        int rowGap = 7;
        int rows = Math.max(1, (availableHeight + rowGap) / (cardHeight + rowGap));
        int perPage = Math.max(1, rows * columns);

        int categoryTop = Math.min(68, Math.max(48, panelHeight / 4));
        int categoryAvailable = Math.max(0, panelHeight - categoryTop - footerHeight - 8);
        int categorySlots = Math.max(1, categoryAvailable / 20);

        return new DIPXLayout(
                panelX, panelY, panelWidth, panelHeight,
                sidebarWidth, contentX, contentWidth, columns, cardWidth,
                cardHeight, rowGap, contentTop, footerHeight, perPage,
                categoryTop, categorySlots
        );
    }
}
