package com.dipx.client.gui;

import com.dipx.client.DIPXClient;
import com.dipx.client.module.DIPXModule;
import com.dipx.client.module.ModuleCategory;
import com.dipx.client.module.ModuleConfigStore;
import com.dipx.client.module.ModuleRegistry;
import com.dipx.client.gui.HudWidgetCatalog;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Original DIPX dark-purple PvP interface. The layout is deliberately drawn
 * with simple primitives (no shader, texture, or external GUI dependency) for
 * compatibility with mobile OpenGL drivers and touch input.
 */
public final class DIPXScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("DIPX/GUI");
    private static final int CATEGORY_ROW = 20;
    private static final int CARD_GAP = 6;
    private static boolean renderFailureLogged;
    private static boolean smokeRenderLogged;
    private static boolean smokeControlsLogged;
    private static boolean smokeSearchLogged;
    private static boolean smokeStyleLogged;
    private static boolean smokeConfigsLogged;
    private static boolean smokeCardTextLogged;
    private static boolean uiSettingsLoaded;
    private static final int THEME_COUNT = DIPXThemePalette.COUNT;
    private static int themeIndex;
    private static double uiScale = 1.0;

    private enum Page { MODULES, STYLE, CONFIGS, HUD }

    private static final String[] PROFILE_IDS = {
            "all-rounder", "mace-pvp", "spear-pvp", "movement", "minimal-hud"
    };
    private static final String[] PROFILE_NAMES = {
            "ALL-ROUNDER", "MACE PVP", "SPEAR PVP", "MOVEMENT", "MINIMAL HUD"
    };
    private static final String[] PROFILE_DESCRIPTIONS = {
            "Every implemented helper", "Mace timing and status", "Spear timing and reach",
            "Sprint and movement tools", "Core essentials only"
    };

    private ModuleCategory selected = ModuleCategory.COMBAT;
    private Page page = Page.MODULES;
    private TextFieldWidget searchField;
    private int modulePage;
    private int categoryPage;
    private int configPage;
    private boolean hudDragging;
    private boolean hudDragMoved;
    private double hudDragStartX, hudDragStartY;
    private String selectedHudWidget = "movement-telemetry-hud";

    public DIPXScreen() {
        super(Text.literal("DIPX CLIENT"));
    }

    private List<DIPXModule> visibleModules() {
        String query = searchField == null ? "" : searchField.getText().trim();
        return ModuleRegistry.search(selected, query);
    }

    private static int pageCount(int count, int perPage) {
        return Math.max(1, (count + Math.max(1, perPage) - 1) / Math.max(1, perPage));
    }

    /** Keeps compact cards readable by ending clipped labels with an ellipsis. */
    private String trimWithEllipsis(String value, int maxWidth) {
        if (maxWidth <= 0) return "";
        if (textRenderer.getWidth(value) <= maxWidth) return value;
        String suffix = "...";
        int suffixWidth = textRenderer.getWidth(suffix);
        if (maxWidth <= suffixWidth) return textRenderer.trimToWidth(value, maxWidth);
        return textRenderer.trimToWidth(value, maxWidth - suffixWidth) + suffix;
    }

    private static Path configDirectory() {
        String override = System.getProperty("dipx.smoke.configDir");
        return override == null || override.isBlank()
                ? FabricLoader.getInstance().getConfigDir() : Path.of(override);
    }

    private static Path uiSettingsPath() {
        return configDirectory().resolve("dipx-ui.properties");
    }

    private static void loadUiSettings() {
        if (uiSettingsLoaded) return;
        uiSettingsLoaded = true;
        Path path = uiSettingsPath();
        if (!Files.isRegularFile(path)) return;
        Properties settings = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            settings.load(input);
            themeIndex = Math.max(0, Math.min(THEME_COUNT - 1,
                    Integer.parseInt(settings.getProperty("themeIndex", "0"))));
            double loadedScale = Double.parseDouble(settings.getProperty("uiScale", "1.0"));
            uiScale = Double.isFinite(loadedScale)
                    ? Math.max(0.85, Math.min(1.15, loadedScale)) : 1.0;
        } catch (IOException | NumberFormatException error) {
            LOGGER.warn("Could not load DIPX appearance settings; using defaults", error);
            themeIndex = 0;
            uiScale = 1.0;
        }
    }

    private static void saveUiSettings() {
        Path path = uiSettingsPath();
        Properties settings = new Properties();
        settings.setProperty("themeIndex", Integer.toString(themeIndex));
        settings.setProperty("uiScale", String.format(Locale.ROOT, "%.2f", uiScale));
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream output = Files.newOutputStream(path)) {
                settings.store(output, "DIPX appearance settings");
            }
        } catch (IOException | SecurityException error) {
            LOGGER.warn("Could not save DIPX appearance settings", error);
        }
    }

    @Override
    protected void init() {
        super.init();
        loadUiSettings();
        DIPXLayout layout = DIPXLayout.calculate(width, height, uiScale);
        int searchWidth = Math.max(1, layout.contentWidth() - 186);
        searchField = addDrawableChild(new TextFieldWidget(
                textRenderer, layout.panelX() + layout.contentX() + 180,
                layout.panelY() + 45, searchWidth, 18, Text.literal("Search modules")));
        searchField.setPlaceholder(Text.literal("Search modules..."));
        searchField.setMaxLength(32);
        searchField.setTextShadow(false);
        searchField.setChangedListener(query -> {
            modulePage = 0;
            smokeSearchLogged = false;
        });
        searchField.setVisible(searchWidth >= 70);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // The custom dark panel and dim layer are drawn in render(); avoid a second vanilla overlay.
    }

    private static int blend(int foreground, int background, double amount) {
        double t = Math.max(0.0, Math.min(1.0, amount));
        int r = (int) Math.round(((foreground >> 16) & 255) * t + ((background >> 16) & 255) * (1.0 - t));
        int g = (int) Math.round(((foreground >> 8) & 255) * t + ((background >> 8) & 255) * (1.0 - t));
        int b = (int) Math.round((foreground & 255) * t + (background & 255) * (1.0 - t));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static void drawTab(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                                int x, int y, int width, int height, String label,
                                boolean active, DIPXThemePalette palette) {
        context.fill(x, y, x + width, y + height,
                active ? blend(palette.accent(), palette.surface(), 0.38) : palette.surface());
        context.fill(x, y, x + width, y + 1,
                active ? palette.accent() : blend(palette.accent(), palette.surface(), 0.20));
        context.drawText(renderer, label, x + 5, y + 4,
                active ? 0xFFFFFFFF : palette.mutedText(), false);
    }

    private void drawStylePage(DrawContext context, DIPXLayout layout, int mouseX, int mouseY,
                               int x, int y, int w, int h, int footerY, DIPXThemePalette palette) {
        int accent = palette.accent();
        int contentX = x + 12;
        int contentWidth = Math.max(1, w - 24);
        context.fill(x + 8, y + 69, x + w - 8, footerY - 4, palette.surface());
        context.drawText(textRenderer, "APPEARANCE", contentX, y + 73, 0xFFE9D8FF, false);
        drawTab(context, textRenderer, x + w - 76, y + 69, 64, 17,
                "HUD EDITOR", false, palette);

        int columns = Math.max(4, Math.min(10, contentWidth / 28));
        int gap = 4;
        int swatchWidth = Math.max(1, (contentWidth - gap * (columns - 1)) / columns);
        int swatchHeight = 16;
        int rowGap = 5;
        int gridX = contentX;
        int gridY = y + layout.contentTop();
        for (int index = 0; index < THEME_COUNT; index++) {
            int column = index % columns;
            int row = index / columns;
            int sx = gridX + column * (swatchWidth + gap);
            int sy = gridY + row * (swatchHeight + rowGap);
            DIPXThemePalette swatch = DIPXThemePalette.of(index);
            context.fill(sx, sy, sx + swatchWidth, sy + swatchHeight - 4, swatch.accent());
            context.fill(sx, sy + swatchHeight - 4, sx + swatchWidth, sy + swatchHeight,
                    swatch.card());
            if (index == themeIndex) {
                context.fill(sx, sy, sx + swatchWidth, sy + 2, 0xFFFFFFFF);
                context.fill(sx, sy + swatchHeight - 2, sx + swatchWidth, sy + swatchHeight, 0xFFFFFFFF);
            } else if (mouseX >= sx && mouseX <= sx + swatchWidth
                    && mouseY >= sy && mouseY <= sy + swatchHeight) {
                context.fill(sx, sy, sx + swatchWidth, sy + 1, 0xFFFFFFFF);
            }
            context.drawText(textRenderer, String.format(Locale.ROOT, "%02d", index + 1),
                    sx + 3, sy + 4, 0xFFFFFFFF, false);
        }

        int sliderY = footerY - 15;
        int sliderX = contentX + 54;
        int sliderWidth = Math.max(40, contentWidth - 112);
        context.drawText(textRenderer, "SCALE", contentX, sliderY - 4, 0xFFB9B2C6, false);
        context.fill(sliderX, sliderY, sliderX + sliderWidth, sliderY + 3,
                blend(accent, palette.surface(), 0.30));
        int knobX = sliderX + (int) Math.round((uiScale - 0.85) / 0.30 * (sliderWidth - 1));
        context.fill(knobX - 2, sliderY - 4, knobX + 3, sliderY + 7, accent);
        context.drawText(textRenderer, String.format(Locale.ROOT, "%.2fx", uiScale),
                sliderX + sliderWidth + 6, sliderY - 4, 0xFFE9D8FF, false);

        if (Boolean.getBoolean("dipx.smoke.gui") && !smokeStyleLogged) {
            smokeStyleLogged = true;
            LOGGER.info("DIPX smoke style page rendered themes={} selected={} scale={}",
                    THEME_COUNT, themeIndex, String.format(Locale.ROOT, "%.2f", uiScale));
            LOGGER.info("DIPX smoke style grid x={} y={} columns={} swatchWidth={} swatchHeight=16 gap=4 rowGap=5",
                    gridX, gridY, columns, swatchWidth);
        }
    }

    private static int configColumns(DIPXLayout layout) {
        return layout.panelWidth() - 24 >= 220 ? 2 : 1;
    }

    private static int configCardHeight(int columns) {
        return columns == 2 ? 40 : 30;
    }

    private static int configRows(DIPXLayout layout) {
        int columns = configColumns(layout);
        int available = layout.panelHeight() - layout.contentTop()
                - layout.footerHeight() - 12;
        int maxRows = columns == 2 ? 2 : 3;
        return Math.max(0, Math.min(maxRows,
                (available + 6) / (configCardHeight(columns) + 6)));
    }

    private static int configSlots(DIPXLayout layout) {
        return configColumns(layout) * Math.max(1, configRows(layout));
    }

    private void drawConfigsPage(DrawContext context, DIPXLayout layout,
                                 int x, int y, int w, int footerY,
                                 int mouseX, int mouseY, DIPXThemePalette palette) {
        int contentX = x + 12;
        int contentWidth = Math.max(1, w - 24);
        int columns = configColumns(layout);
        int rows = configRows(layout);
        int slots = configSlots(layout);
        int pages = pageCount(PROFILE_IDS.length, slots);
        configPage = Math.max(0, Math.min(configPage, pages - 1));

        context.fill(x + 8, y + 69, x + w - 8, footerY - 4, palette.surface());
        context.drawText(textRenderer, "CONFIG PROFILES", contentX, y + 73,
                0xFFE9D8FF, false);
        context.drawText(textRenderer, "LOAD / SAVE",
                x + w - 74, y + 73, 0xFF91889F, false);

        if (rows == 0) {
            context.drawText(textRenderer, "WINDOW TOO SHORT FOR CONFIG CARDS",
                    contentX + 6, y + layout.contentTop() + 8, 0xFFB9B2C6, false);
        } else {
            int gap = 6;
            int cardHeight = configCardHeight(columns);
            int cardWidth = Math.max(1, (contentWidth - gap * (columns - 1)) / columns);
            int cardTop = y + layout.contentTop();
            int buttonWidth = Math.min(28, Math.max(22, (cardWidth - 12) / 2));
            int buttonGap = 4;
            int first = configPage * slots;
            int end = Math.min(PROFILE_IDS.length, first + slots);

            for (int index = first; index < end; index++) {
                int local = index - first;
                int column = local % columns;
                int row = local / columns;
                int bx = contentX + column * (cardWidth + gap);
                int by = cardTop + row * (cardHeight + gap);
                int loadX = bx + cardWidth - (buttonWidth * 2 + buttonGap + 5);
                int saveX = loadX + buttonWidth + buttonGap;
                int buttonY = by + cardHeight - 14;
                boolean hovered = mouseX >= bx && mouseX <= bx + cardWidth
                        && mouseY >= by && mouseY <= by + cardHeight;
                context.fill(bx, by, bx + cardWidth, by + cardHeight,
                        hovered ? palette.hover() : palette.card());
                context.fill(bx, by, bx + 2, by + cardHeight, palette.accent());

                int titleWidth = Math.max(1, loadX - bx - 10);
                context.drawText(textRenderer,
                        trimWithEllipsis(PROFILE_NAMES[index], titleWidth),
                        bx + 7, by + 5, 0xFFF3EDFA, false);
                if (columns == 2) {
                    context.drawText(textRenderer,
                            trimWithEllipsis(PROFILE_DESCRIPTIONS[index], titleWidth),
                            bx + 7, by + 18, palette.mutedText(), false);
                }

                context.fill(loadX, buttonY, loadX + buttonWidth, buttonY + 11,
                        blend(palette.accent(), palette.surface(), 0.42));
                context.fill(saveX, buttonY, saveX + buttonWidth, buttonY + 11,
                        blend(palette.surface(), palette.card(), 0.58));
                context.drawText(textRenderer, "LOAD", loadX + 2, buttonY + 2,
                        0xFFFFFFFF, false);
                context.drawText(textRenderer, "SAVE", saveX + 2, buttonY + 2,
                        0xFFD4CADD, false);

                if (Boolean.getBoolean("dipx.smoke.gui")
                        && !smokeConfigsLogged && PROFILE_IDS[index].equals("mace-pvp")) {
                    LOGGER.info("DIPX smoke config card id=mace-pvp loadCenterX={} saveCenterX={} buttonCenterY={} width={} height={}",
                            loadX + buttonWidth / 2, saveX + buttonWidth / 2,
                            buttonY + 5, cardWidth, cardHeight);
                }
            }
        }

        context.drawText(textRenderer,
                "PROFILE PAGE " + (configPage + 1) + "/" + pages + "  •  LOAD OR SAVE",
                contentX, footerY + 5, 0xFF9E95AA, false);
        if (Boolean.getBoolean("dipx.smoke.gui") && !smokeConfigsLogged) {
            smokeConfigsLogged = true;
            LOGGER.info("DIPX smoke configs page rendered profiles={} columns={} rows={} page={} slots={}",
                    PROFILE_IDS.length, columns, rows, configPage + 1, slots);
        }
    }

    private void loadProfile(String profileId) {
        try {
            boolean saved = ModuleConfigStore.loadProfile(
                    configDirectory(), profileId, ModuleRegistry.all());
            ModuleConfigStore.save(configDirectory(), ModuleRegistry.all());
            if (Boolean.getBoolean("dipx.smoke.gui")) {
                LOGGER.info("DIPX smoke profile loaded id={} saved={} enabledCount={}",
                        profileId, saved, ModuleRegistry.enabledCount());
            }
        } catch (IOException | IllegalArgumentException error) {
            LOGGER.warn("Could not load DIPX profile {}", profileId, error);
        }
    }

    private void saveProfile(String profileId) {
        try {
            ModuleConfigStore.saveProfile(configDirectory(), profileId, ModuleRegistry.all());
            if (Boolean.getBoolean("dipx.smoke.gui")) {
                LOGGER.info("DIPX smoke profile saved id={} enabledCount={}",
                        profileId, ModuleRegistry.enabledCount());
            }
        } catch (IOException | IllegalArgumentException error) {
            LOGGER.warn("Could not save DIPX profile {}", profileId, error);
        }
    }

    private void drawHudEditorPage(DrawContext ctx, int x, int y, int w, int h,
                                   int footerY, DIPXThemePalette palette) {
        ctx.fill(x + 8, y + 69, x + w - 8, footerY - 4, palette.surface());
        ctx.drawText(textRenderer, "HUD EDITOR  /  INDEPENDENT MODULE TILES",
                x + 12, y + 73, 0xFFE9D8FF, false);

        List<HudWidgetCatalog.Widget> widgets = HudWidgetCatalog.all();
        HudLayoutRuntime.ensureDefaults(widgets, width, height);
        if (HudWidgetCatalog.find(selectedHudWidget) == null && !widgets.isEmpty()) {
            selectedHudWidget = widgets.get(0).id();
        }

        List<HudWidgetGeometry.Bounds> bounds = widgets.stream().map(widget -> {
            HudLayoutRuntime.View view = HudLayoutRuntime.current(widget.id(), width, height,
                    widget.logicalWidth(), widget.logicalHeight());
            return new HudWidgetGeometry.Bounds(view.x(), view.y(), view.width(), view.height());
        }).toList();
        int overlapTotal = 0;
        for (int index = 0; index < bounds.size(); index++) {
            overlapTotal += HudWidgetGeometry.overlapCount(bounds, index);
        }
        int overlapPairs = overlapTotal / 2;
        ctx.drawText(textRenderer, "TAP / DRAG TO MOVE", x + 12, y + 87,
                palette.mutedText(), false);
        if (overlapPairs > 0) {
            String warning = overlapPairs + " OVERLAPS";
            ctx.drawText(textRenderer, warning,
                    x + w - textRenderer.getWidth(warning) - 12, y + 87,
                    0xFFFFB454, false);
        }

        int sx = 0, sy = 0, sw = 1, sh = 1;
        double scale = 1.0;
        for (int index = 0; index < widgets.size(); index++) {
            HudWidgetCatalog.Widget widget = widgets.get(index);
            HudWidgetGeometry.Bounds box = bounds.get(index);
            boolean selected = widget.id().equals(selectedHudWidget);
            boolean overlapping = HudWidgetGeometry.overlapCount(bounds, index) > 0;
            int right = box.x() + box.width();
            int bottom = box.y() + box.height();

            ctx.fill(box.x(), box.y(), right, bottom, 0xE51A1423);
            if (overlapping) {
                ctx.fill(box.x(), box.y(), right, box.y() + 2, 0xFFFFB454);
                ctx.fill(box.x(), bottom - 2, right, bottom, 0xFFFFB454);
                ctx.fill(box.x(), box.y(), box.x() + 2, bottom, 0xFFFFB454);
                ctx.fill(right - 2, box.y(), right, bottom, 0xFFFFB454);
            } else {
                ctx.fill(box.x(), box.y(), right, box.y() + 2,
                        selected ? palette.accent() : palette.card());
            }
            if (selected) {
                ctx.fill(box.x(), box.y(), box.x() + 2, bottom, palette.accent());
                ctx.fill(right - 2, box.y(), right, bottom, palette.accent());
            }

            ctx.drawText(textRenderer, widget.name(), box.x() + 6, box.y() + 5,
                    0xFFE9D8FF, false);
            String state = widget.enabled() ? "ON" : "OFF";
            ctx.drawText(textRenderer, state,
                    right - textRenderer.getWidth(state) - 6, box.y() + 5,
                    widget.enabled() ? 0xFF9AF5BD : palette.mutedText(), false);
            if (selected) {
                sx = box.x();
                sy = box.y();
                sw = box.width();
                sh = box.height();
                scale = HudLayoutRuntime.current(widget.id(), width, height,
                        widget.logicalWidth(), widget.logicalHeight()).scale();
            }
        }

        int by = footerY - 16;
        drawTab(ctx, textRenderer, x + 12, by, 26, 13, "-", false, palette);
        drawTab(ctx, textRenderer, x + 42, by, 26, 13, "+", false, palette);
        drawTab(ctx, textRenderer, x + 72, by, 48, 13, "RESET", false, palette);
        drawTab(ctx, textRenderer, x + 124, by, 48, 13, "SAVE", false, palette);
        ctx.drawText(textRenderer,
                textRenderer.trimToWidth(selectedHudWidget + "  "
                        + String.format(Locale.ROOT, "%.2fx", scale), Math.max(1, w - 190)),
                x + 180, by + 3, palette.mutedText(), false);
        if (Boolean.getBoolean("dipx.smoke.gui")) {
            LOGGER.info("DIPX smoke HUD editor rendered selected={} x={} y={} width={} height={} scale={} widgets={} overlapPairs={}",
                    selectedHudWidget, sx, sy, sw, sh, scale, widgets.size(), overlapPairs);
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try {
            loadUiSettings();
            DIPXLayout layout = DIPXLayout.calculate(width, height, uiScale);
            int x = layout.panelX();
            int y = layout.panelY();
            int w = layout.panelWidth();
            int h = layout.panelHeight();
            if (w <= 0 || h <= 0) return;

            List<DIPXModule> all = ModuleRegistry.all();
            List<DIPXModule> modules = visibleModules();
            ModuleCategory[] categories = ModuleCategory.values();
            int categoryPages = pageCount(categories.length, layout.categorySlots());
            categoryPage = Math.max(0, Math.min(categoryPage, categoryPages - 1));
            int modulePages = pageCount(modules.size(), layout.perPage());
            modulePage = Math.max(0, Math.min(modulePage, modulePages - 1));

            int footerY = y + h - layout.footerHeight();
            DIPXThemePalette palette = DIPXThemePalette.of(themeIndex);
            int accent = palette.accent();
            int contentX = x + layout.contentX();
            int tabY = y + 46;
            int styleTabX = contentX + 64;
            int configTabX = contentX + 122;
            if (searchField != null) {
                searchField.setX(contentX + 180);
                searchField.setY(tabY - 1);
                searchField.setWidth(Math.max(1, layout.contentWidth() - 186));
                searchField.setVisible(page == Page.MODULES && searchField.getWidth() >= 70);
            }

            // Full-screen dim and a compact, high-contrast panel.
            ctx.fill(0, 0, width, height, palette.backdrop());
            ctx.fill(x, y, x + w, y + h, palette.panel());
            ctx.fill(x, y, x + w, y + 2, accent);
            ctx.fill(x + 8, y + 43, x + w - 8, y + 44, 0xFF383241);

            // DIPX identity and live registry status.
            ctx.drawText(textRenderer, "DIPX", x + 12, y + 9, 0xFFE9D8FF, false);
            ctx.drawText(textRenderer, "ALL-ROUNDER  /  PVP CLIENT",
                    x + 12, y + 24, 0xFFAAA0B9, false);
            String registryStatus = all.size() + " MODULES  /  " + ModuleRegistry.enabledCount() + " ON";
            int statusWidth = textRenderer.getWidth(registryStatus);
            ctx.drawText(textRenderer, registryStatus,
                    x + w - statusWidth - 12, y + 15, 0xFFB98BFF, false);

            drawTab(ctx, textRenderer, contentX, tabY, 58, 17, "MODULES",
                    page == Page.MODULES, palette);
            drawTab(ctx, textRenderer, styleTabX, tabY, 54, 17, "STYLE",
                    page == Page.STYLE, palette);
            drawTab(ctx, textRenderer, configTabX, tabY, 50, 17, "CONFIGS",
                    page == Page.CONFIGS, palette);

            if (Boolean.getBoolean("dipx.smoke.gui") && !smokeControlsLogged) {
                smokeControlsLogged = true;
                LOGGER.info("DIPX smoke tabs modules={} style={} configs={} y={} width=58 height=17",
                        contentX, styleTabX, configTabX, tabY);
                if (searchField != null) {
                    LOGGER.info("DIPX smoke search field x={} y={} width={} height={}",
                            searchField.getX(), searchField.getY(),
                            searchField.getWidth(), searchField.getHeight());
                }
            }

            if (page == Page.STYLE) {
                drawStylePage(ctx, layout, mouseX, mouseY, x, y, w, h, footerY, palette);
                ctx.drawText(textRenderer, "ACTIVE THEME " + (themeIndex + 1) + "/" + THEME_COUNT,
                        contentX, footerY + 5, 0xFF9E95AA, false);
                super.render(ctx, mouseX, mouseY, delta);
                return;
            }
            if (page == Page.CONFIGS) {
                drawConfigsPage(ctx, layout, x, y, w, footerY, mouseX, mouseY, palette);
                super.render(ctx, mouseX, mouseY, delta);
                return;
            }
            if (page == Page.HUD) {
                drawHudEditorPage(ctx,x,y,w,h,footerY,palette);
                super.render(ctx,mouseX,mouseY,delta);
                return;
            }

            // Sidebar.
            int sidebarRight = x + layout.sidebarWidth();
            ctx.fill(x + 8, y + 49, sidebarRight, footerY - 4, palette.surface());
            ctx.drawText(textRenderer, "CATEGORIES", x + 13, y + 53, 0xFF8E849F, false);

            int firstCategory = categoryPage * layout.categorySlots();
            int lastCategory = Math.min(firstCategory + layout.categorySlots(), categories.length);
            int categoryTop = y + layout.categoryTop();
            for (int i = firstCategory; i < lastCategory; i++) {
                int row = i - firstCategory;
                int cy = categoryTop + row * CATEGORY_ROW;
                boolean active = categories[i] == selected;
                if (active) {
                    ctx.fill(x + 10, cy - 3, sidebarRight - 4, cy + 15,
                            blend(accent, palette.surface(), 0.42));
                    ctx.fill(x + 10, cy - 3, x + 12, cy + 15, accent);
                }
                String label = textRenderer.trimToWidth(
                        categories[i].title, Math.max(1, layout.sidebarWidth() - 25));
                ctx.drawText(textRenderer, label, x + 16, cy + 1,
                        active ? 0xFFFFFFFF : 0xFFB9B2C6, false);
            }

            if (categoryPages > 1) {
                String categoryPageLabel = "CAT " + (categoryPage + 1) + "/" + categoryPages;
                ctx.drawText(textRenderer, categoryPageLabel, x + 13, footerY + 5,
                        0xFFB98BFF, false);
            }

            // Main content header.
            int contentWidth = layout.contentWidth();
            String query = searchField == null ? "" : searchField.getText().trim();
            boolean globalSearch = !query.isEmpty();
            String categoryTitle = globalSearch
                    ? "SEARCH RESULTS" : selected.title.toUpperCase(Locale.ROOT);
            ctx.drawText(textRenderer, categoryTitle, contentX, y + 72, 0xFFE9D8FF, false);
            String categorySummary = modules.size() + (globalSearch ? " MATCHES" : " AVAILABLE");
            int summaryWidth = textRenderer.getWidth(categorySummary);
            if (contentWidth > summaryWidth + 8) {
                ctx.drawText(textRenderer, categorySummary,
                        contentX + contentWidth - summaryWidth, y + 72, 0xFF91889F, false);
            }

            // Touch-friendly module cards. Every visible card maps to the same
            // hitbox calculation in mouseClicked(), avoiding render/input drift.
            int cardTop = y + layout.contentTop();
            int start = modulePage * layout.perPage();
            int end = Math.min(start + layout.perPage(), modules.size());
            if (modules.isEmpty()) {
                ctx.drawText(textRenderer,
                        globalSearch ? "NO MATCHING MODULES" : "NO MODULES IN THIS CATEGORY",
                        contentX + 6, cardTop + 8, 0xFFB9B2C6, false);
            }

            for (int i = start; i < end; i++) {
                int local = i - start;
                int column = local % layout.columns();
                int row = local / layout.columns();
                int bx = contentX + column * (layout.cardWidth() + CARD_GAP);
                int by = cardTop + row * (layout.cardHeight() + layout.rowGap());
                DIPXModule module = modules.get(i);
                boolean enabled = module.enabled();

                boolean hovered = mouseX >= bx && mouseX <= bx + layout.cardWidth()
                        && mouseY >= by && mouseY <= by + layout.cardHeight();
                ctx.fill(bx, by, bx + layout.cardWidth(), by + layout.cardHeight(),
                        hovered ? palette.hover()
                                : enabled ? blend(accent, palette.card(), 0.28) : palette.card());
                ctx.fill(bx, by, bx + (hovered || enabled ? 3 : 2), by + layout.cardHeight(),
                        hovered || enabled ? accent : blend(palette.mutedText(), palette.card(), 0.42));

                String moduleName = trimWithEllipsis(
                        module.name(), Math.max(1, layout.cardWidth() - 14));
                String descriptionText = globalSearch
                        ? module.category().title.toUpperCase(Locale.ROOT) + " / " + module.description()
                        : module.description();
                String description = trimWithEllipsis(
                        descriptionText, Math.max(1, layout.cardWidth() - 14));
                if (Boolean.getBoolean("dipx.smoke.gui") && !smokeCardTextLogged) {
                    smokeCardTextLogged = true;
                    LOGGER.info("DIPX smoke card text name={} description={}", moduleName, description);
                }
                ctx.drawText(textRenderer, moduleName, bx + 7, by + 5, 0xFFF3EDFA, false);
                if (layout.cardHeight() >= 30) {
                    ctx.drawText(textRenderer, description, bx + 7, by + 18, 0xFFAAA1B7, false);
                }

                int pillWidth = Math.min(34, Math.max(22, layout.cardWidth() / 3));
                int pillX = bx + layout.cardWidth() - pillWidth - 6;
                int pillY = by + layout.cardHeight() - 15;
                if (pillY >= by + 2 && pillY + 11 <= by + layout.cardHeight()) {
                    ctx.fill(pillX, pillY, pillX + pillWidth, pillY + 11,
                            enabled ? blend(accent, palette.surface(), 0.42)
                                    : blend(palette.surface(), palette.card(), 0.50));
                    ctx.drawText(textRenderer, enabled ? "ON" : "OFF",
                            pillX + 5, pillY + 2,
                            enabled ? 0xFFFFFFFF : 0xFFB2AABD, false);
                }
            }

            String footer = "ACTIVE " + ModuleRegistry.enabledCount() + "/" + all.size()
                    + "   •   PAGE " + (modulePage + 1) + "/" + modulePages + "   •   TAP TO NEXT";
            ctx.drawText(textRenderer, textRenderer.trimToWidth(footer, Math.max(1, contentWidth)),
                    contentX, footerY + 5, 0xFF9E95AA, false);
            if (Boolean.getBoolean("dipx.smoke.gui") && !smokeRenderLogged) {
                smokeRenderLogged = true;
                String firstModule = modules.isEmpty() ? "none" : modules.get(start).name();
                LOGGER.info("DIPX smoke screen rendered size={}x{} firstCard={},{},{},{} module={}",
                        width, height, contentX, cardTop,
                        layout.cardWidth(), layout.cardHeight(), firstModule);
            }
            if (Boolean.getBoolean("dipx.smoke.gui") && !query.isEmpty()
                    && !smokeSearchLogged) {
                smokeSearchLogged = true;
                String firstMatch = modules.isEmpty() ? "none" : modules.get(0).name();
                LOGGER.info("DIPX smoke search results query={} count={} first={}",
                        query.toLowerCase(Locale.ROOT), modules.size(), firstMatch);
            }
            super.render(ctx, mouseX, mouseY, delta);
        } catch (RuntimeException renderError) {
            // Keep the screen alive after recoverable renderer errors, but retain
            // the full stack trace in latest.log instead of silently hiding it.
            if (!renderFailureLogged) {
                renderFailureLogged = true;
                LOGGER.error("DIPX GUI render failed; screen retained for diagnosis", renderError);
            }
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0) return super.mouseClicked(click, doubled);

        loadUiSettings();
        DIPXLayout layout = DIPXLayout.calculate(width, height, uiScale);
        int x = layout.panelX();
        int y = layout.panelY();
        int h = layout.panelHeight();
        int sidebarRight = x + layout.sidebarWidth();
        int contentX = x + layout.contentX();
        int tabY = y + 46;
        int styleTabX = contentX + 64;
        int configTabX = contentX + 122;

        if (click.x() >= contentX && click.x() <= contentX + 58
                && click.y() >= tabY && click.y() <= tabY + 17) {
            page = Page.MODULES;
            if (searchField != null) {
                searchField.setVisible(searchField.getWidth() >= 70);
                searchField.setFocused(false);
            }
            if (Boolean.getBoolean("dipx.smoke.gui")) LOGGER.info("DIPX smoke modules tab selected");
            return true;
        }
        if (click.x() >= styleTabX && click.x() <= styleTabX + 54
                && click.y() >= tabY && click.y() <= tabY + 17) {
            page = Page.STYLE;
            if (searchField != null) {
                searchField.setVisible(false);
                searchField.setFocused(false);
            }
            if (Boolean.getBoolean("dipx.smoke.gui")) LOGGER.info("DIPX smoke style tab selected");
            return true;
        }
        if (click.x() >= configTabX && click.x() <= configTabX + 50
                && click.y() >= tabY && click.y() <= tabY + 17) {
            page = Page.CONFIGS;
            configPage = 0;
            if (searchField != null) {
                searchField.setVisible(false);
                searchField.setFocused(false);
            }
            if (Boolean.getBoolean("dipx.smoke.gui")) LOGGER.info("DIPX smoke configs tab selected");
            return true;
        }

        if(page==Page.HUD){
            int by=y+h-layout.footerHeight()-16;
            HudWidgetCatalog.Widget widget=HudWidgetCatalog.find(selectedHudWidget);
            if(click.y()>=by&&click.y()<=by+13&&widget!=null){
                if(click.x()>=x+12&&click.x()<=x+38){HudLayoutRuntime.resize(selectedHudWidget,-.05,width,height,widget.logicalWidth(),widget.logicalHeight());HudLayoutRuntime.save();if(Boolean.getBoolean("dipx.smoke.gui"))LOGGER.info("DIPX smoke HUD scale changed direction=down");return true;}
                if(click.x()>=x+42&&click.x()<=x+68){HudLayoutRuntime.resize(selectedHudWidget,.05,width,height,widget.logicalWidth(),widget.logicalHeight());HudLayoutRuntime.save();if(Boolean.getBoolean("dipx.smoke.gui"))LOGGER.info("DIPX smoke HUD scale changed direction=up");return true;}
                if(click.x()>=x+72&&click.x()<=x+120){HudLayoutRuntime.reset(selectedHudWidget,width,height,widget.logicalWidth(),widget.logicalHeight());HudLayoutRuntime.save();if(Boolean.getBoolean("dipx.smoke.gui"))LOGGER.info("DIPX smoke HUD layout reset");return true;}
                if(click.x()>=x+124&&click.x()<=x+172){boolean saved=HudLayoutRuntime.save();if(Boolean.getBoolean("dipx.smoke.gui"))LOGGER.info("DIPX smoke HUD layout saved success={}",saved);return true;}
            }
            List<HudLayoutRuntime.Widget> descriptors=HudWidgetCatalog.all().stream().map(item->new HudLayoutRuntime.Widget(item.id(),item.logicalWidth(),item.logicalHeight())).toList();
            String hit=HudLayoutRuntime.hitTest(descriptors,width,height,click.x(),click.y());
            if(hit!=null){selectedHudWidget=hit;hudDragging=true;hudDragMoved=false;hudDragStartX=click.x();hudDragStartY=click.y();if(Boolean.getBoolean("dipx.smoke.gui"))LOGGER.info("DIPX smoke HUD widget selected id={}",hit);return true;}
            return super.mouseClicked(click,doubled);
        }

        if (page == Page.STYLE) {
        if (click.x() >= x + layout.panelWidth() - 76 && click.x() <= x + layout.panelWidth() - 12
                && click.y() >= y + 69 && click.y() <= y + 86) {
            page = Page.HUD;
            hudDragging = false;
            if (Boolean.getBoolean("dipx.smoke.gui")) LOGGER.info("DIPX smoke HUD editor selected");
            return true;
        }
            int styleX = x + 12;
            int styleWidth = Math.max(1, layout.panelWidth() - 24);
            int columns = Math.max(4, Math.min(10, styleWidth / 28));
            int gap = 4;
            int swatchWidth = Math.max(1, (styleWidth - gap * (columns - 1)) / columns);
            int swatchHeight = 16;
            int rowGap = 5;
            int gridY = y + layout.contentTop();
            if (click.x() >= styleX && click.x() <= styleX + styleWidth
                    && click.y() >= gridY) {
                int column = (int) ((click.x() - styleX) / (swatchWidth + gap));
                int row = (int) ((click.y() - gridY) / (swatchHeight + rowGap));
                int index = row * columns + column;
                int sx = styleX + column * (swatchWidth + gap);
                int sy = gridY + row * (swatchHeight + rowGap);
                if (index >= 0 && index < THEME_COUNT && column < columns
                        && click.x() >= sx && click.x() <= sx + swatchWidth
                        && click.y() >= sy && click.y() <= sy + swatchHeight) {
                    themeIndex = index;
                    saveUiSettings();
                    if (Boolean.getBoolean("dipx.smoke.gui")) {
                        LOGGER.info("DIPX smoke theme changed index={}", themeIndex);
                    }
                    return true;
                }
            }

            int footerYStyle = y + h - layout.footerHeight();
            int sliderY = footerYStyle - 15;
            int sliderX = styleX + 54;
            int sliderWidth = Math.max(40, styleWidth - 112);
            if (click.x() >= sliderX && click.x() <= sliderX + sliderWidth
                    && click.y() >= sliderY - 5 && click.y() <= sliderY + 8) {
                double ratio = (click.x() - sliderX) / (double) sliderWidth;
                uiScale = 0.85 + Math.max(0.0, Math.min(1.0, ratio)) * 0.30;
                saveUiSettings();
                return true;
            }
            return super.mouseClicked(click, doubled);
        }
        if (page == Page.CONFIGS) {
            int columns = configColumns(layout);
            int rows = configRows(layout);
            int slots = configSlots(layout);
            int pages = pageCount(PROFILE_IDS.length, slots);
            configPage = Math.max(0, Math.min(configPage, pages - 1));
            int contentWidth = Math.max(1, layout.panelWidth() - 24);
            int gap = 6;
            int cardHeight = configCardHeight(columns);
            int cardWidth = Math.max(1, (contentWidth - gap * (columns - 1)) / columns);
            int buttonWidth = Math.min(28, Math.max(22, (cardWidth - 12) / 2));
            int buttonGap = 4;
            int cardTop = y + layout.contentTop();
            int first = configPage * slots;
            int end = Math.min(PROFILE_IDS.length, first + slots);

            for (int index = first; rows > 0 && index < end; index++) {
                int local = index - first;
                int column = local % columns;
                int row = local / columns;
                int bx = x + 12 + column * (cardWidth + gap);
                int by = cardTop + row * (cardHeight + gap);
                int loadX = bx + cardWidth - (buttonWidth * 2 + buttonGap + 5);
                int saveX = loadX + buttonWidth + buttonGap;
                int buttonY = by + cardHeight - 14;
                if (click.x() >= loadX && click.x() <= loadX + buttonWidth
                        && click.y() >= buttonY && click.y() <= buttonY + 11) {
                    loadProfile(PROFILE_IDS[index]);
                    return true;
                }
                if (click.x() >= saveX && click.x() <= saveX + buttonWidth
                        && click.y() >= buttonY && click.y() <= buttonY + 11) {
                    saveProfile(PROFILE_IDS[index]);
                    return true;
                }
            }

            int footerYConfig = y + h - layout.footerHeight();
            if (rows > 0 && pages > 1 && click.x() >= x + 8
                    && click.x() <= x + layout.panelWidth() - 8 && click.y() >= footerYConfig
                    && click.y() <= y + h) {
                configPage = (configPage + 1) % pages;
                return true;
            }
            return super.mouseClicked(click, doubled);
        }
        int footerY = y + h - layout.footerHeight();
        double mouseX = click.x();
        double mouseY = click.y();

        ModuleCategory[] categories = ModuleCategory.values();
        int firstCategory = categoryPage * layout.categorySlots();
        int lastCategory = Math.min(firstCategory + layout.categorySlots(), categories.length);
        int categoryTop = y + layout.categoryTop();

        if (mouseX >= x + 10 && mouseX <= sidebarRight - 4
                && mouseY >= categoryTop - 3
                && mouseY < categoryTop + (lastCategory - firstCategory) * CATEGORY_ROW) {
            int row = (int) ((mouseY - categoryTop) / CATEGORY_ROW);
            int index = firstCategory + row;
            if (index >= firstCategory && index < lastCategory) {
                selected = categories[index];
                modulePage = 0;
                return true;
            }
        }

        int categoryPages = pageCount(categories.length, layout.categorySlots());
        if (categoryPages > 1 && mouseX >= x + 8 && mouseX <= sidebarRight
                && mouseY >= footerY && mouseY <= y + h) {
            categoryPage = (categoryPage + 1) % categoryPages;
            return true;
        }

        List<DIPXModule> modules = visibleModules();
        int pages = pageCount(modules.size(), layout.perPage());
        int cardTop = y + layout.contentTop();
        int start = modulePage * layout.perPage();
        int end = Math.min(start + layout.perPage(), modules.size());

        for (int i = start; i < end; i++) {
            int local = i - start;
            int column = local % layout.columns();
            int row = local / layout.columns();
            int bx = contentX + column * (layout.cardWidth() + CARD_GAP);
            int by = cardTop + row * (layout.cardHeight() + layout.rowGap());
            if (mouseX >= bx && mouseX <= bx + layout.cardWidth()
                    && mouseY >= by && mouseY <= by + layout.cardHeight()) {
                DIPXModule module = modules.get(i);
                module.toggle();
                DIPXClient.saveModuleConfig();
                if (Boolean.getBoolean("dipx.smoke.gui")) {
                    LOGGER.info("DIPX smoke card toggled: {}={} enabledCount={}",
                            module.name(), module.enabled(), ModuleRegistry.enabledCount());
                    DIPXClient.verifySmokeConfigReload(module);
                }
                return true;
            }
        }

        if (mouseX >= contentX && mouseX <= contentX + layout.contentWidth()
                && mouseY >= footerY && mouseY <= y + h) {
            modulePage = (modulePage + 1) % pages;
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override public boolean mouseDragged(Click click,double offsetX,double offsetY){
        if(page==Page.HUD&&hudDragging){
            HudWidgetCatalog.Widget widget=HudWidgetCatalog.find(selectedHudWidget);
            if(widget!=null){HudLayoutRuntime.View v=HudLayoutRuntime.drag(selectedHudWidget,offsetX,offsetY,width,height,widget.logicalWidth(),widget.logicalHeight());hudDragMoved=true;
                if(Boolean.getBoolean("dipx.smoke.gui"))LOGGER.info("DIPX smoke HUD drag deltaX={} deltaY={} widget={} x={} y={}",offsetX,offsetY,selectedHudWidget,v.x(),v.y());}
            return true;
        }
        return super.mouseDragged(click,offsetX,offsetY);
    }
    @Override public boolean mouseReleased(Click click){
        if(page==Page.HUD&&hudDragging){
            double dx=click.x()-hudDragStartX,dy=click.y()-hudDragStartY;
            boolean fallbackApplied=!hudDragMoved;HudWidgetCatalog.Widget widget=HudWidgetCatalog.find(selectedHudWidget);
            if(widget!=null&&fallbackApplied&&(Math.abs(dx)>0.01||Math.abs(dy)>0.01))HudLayoutRuntime.drag(selectedHudWidget,dx,dy,width,height,widget.logicalWidth(),widget.logicalHeight());
            hudDragging=false;boolean saved=HudLayoutRuntime.save();
            if(Boolean.getBoolean("dipx.smoke.gui")){LOGGER.info("DIPX smoke HUD drag release deltaX={} deltaY={} fallback={} widget={} saved={}",dx,dy,fallbackApplied,selectedHudWidget,saved);LOGGER.info("DIPX smoke HUD drag completed saved={}",saved);}
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public void close() {
        HudLayoutRuntime.save();
        DIPXClient.closeGui();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
