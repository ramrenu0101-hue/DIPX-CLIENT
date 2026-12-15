package com.dipx.client.module;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Persists active module settings and named quick profiles.
 * Unknown keys are ignored for forward/backward compatibility. Profile loads
 * validate every known value before changing any module, so a damaged profile
 * can never leave a half-applied configuration.
 */
public final class ModuleConfigStore {
    public static final String FILE_NAME = "dipx-modules.properties";
    public static final String PROFILE_DIRECTORY = "dipx-profiles";
    private static final String PREFIX = "module.";
    private static final List<String> PROFILE_IDS = List.of(
            "all-rounder", "mace-pvp", "spear-pvp", "movement", "minimal-hud");

    private static final Map<String, Set<String>> DEFAULT_PROFILES = Map.of(
            "all-rounder", Set.of(
                    "FullBright", "Toggle Sprint", "Movement Telemetry HUD", "Web Escape HUD",
                    "Coordinates HUD", "Totem Counter", "Wind Charge Counter", "Armor HUD",
                    "Target Info HUD", "Mace Smash HUD", "Mace Landing HUD", "Mace Inventory HUD",
                    "Spear Inventory HUD", "Breach Status HUD", "Shield Status HUD",
                    "Weapon Swap HUD", "Attack Cooldown HUD", "Spear Assist HUD",
                    "Spear Charge HUD", "Pearl Trajectory HUD"),
            "mace-pvp", Set.of(
                    "Target Info HUD", "Mace Smash HUD", "Mace Landing HUD", "Mace Inventory HUD",
                    "Breach Status HUD", "Shield Status HUD", "Weapon Swap HUD",
                    "Attack Cooldown HUD", "Movement Telemetry HUD", "Coordinates HUD"),
            "spear-pvp", Set.of(
                    "Target Info HUD", "Spear Inventory HUD", "Spear Assist HUD", "Spear Charge HUD",
                    "Breach Status HUD", "Shield Status HUD", "Weapon Swap HUD",
                    "Attack Cooldown HUD", "Movement Telemetry HUD", "Coordinates HUD"),
            "movement", Set.of(
                    "Toggle Sprint", "Movement Telemetry HUD", "Web Escape HUD", "Coordinates HUD"),
            "minimal-hud", Set.of(
                    "Coordinates HUD", "Armor HUD", "Attack Cooldown HUD"));

    private ModuleConfigStore() {}

    public static List<String> profileIds() {
        return PROFILE_IDS;
    }

    public static void load(Path configDirectory, List<DIPXModule> modules) throws IOException {
        Path file = configDirectory.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) return;

        Properties properties = readProperties(file, "DIPX module configuration");
        for (DIPXModule module : modules) {
            String value = properties.getProperty(PREFIX + module.name());
            if ("true".equalsIgnoreCase(value)) {
                module.setEnabled(true);
            } else if ("false".equalsIgnoreCase(value)) {
                module.setEnabled(false);
            }
        }
    }

    public static void save(Path configDirectory, List<DIPXModule> modules) throws IOException {
        Properties properties = moduleProperties(modules);
        writeAtomically(configDirectory.resolve(FILE_NAME), properties,
                ".dipx-modules-", "DIPX module settings");
    }

    /**
     * Applies a built-in default or a previously saved profile. Returns true
     * when a user-saved profile was loaded, false when the built-in preset was
     * used. New modules inherit the preset's defaults; removed module keys are
     * ignored. No module is changed until the complete profile has validated.
     */
    public static boolean loadProfile(Path configDirectory, String profileId,
                                      List<DIPXModule> modules) throws IOException {
        validateProfileId(profileId);
        Path file = profilePath(configDirectory, profileId);
        boolean saved = Files.isRegularFile(file);
        Properties properties = saved
                ? readProperties(file, "DIPX profile " + profileId) : new Properties();
        Set<String> defaults = DEFAULT_PROFILES.get(profileId);
        Map<DIPXModule, Boolean> pending = new LinkedHashMap<>();

        for (DIPXModule module : modules) {
            String value = properties.getProperty(PREFIX + module.name());
            boolean enabled;
            if (value == null) {
                enabled = defaults.contains(module.name());
            } else if ("true".equalsIgnoreCase(value)) {
                enabled = true;
            } else if ("false".equalsIgnoreCase(value)) {
                enabled = false;
            } else {
                throw new IOException("Invalid boolean for " + module.name()
                        + " in DIPX profile " + profileId);
            }
            pending.put(module, enabled);
        }

        pending.forEach(DIPXModule::setEnabled);
        return saved;
    }

    /** Saves every registered module state into a named profile atomically. */
    public static void saveProfile(Path configDirectory, String profileId,
                                   List<DIPXModule> modules) throws IOException {
        validateProfileId(profileId);
        writeAtomically(profilePath(configDirectory, profileId), moduleProperties(modules),
                ".dipx-profile-", "DIPX profile " + profileId);
    }

    private static void validateProfileId(String profileId) {
        if (!PROFILE_IDS.contains(profileId)) {
            throw new IllegalArgumentException("Unknown DIPX profile: " + profileId);
        }
    }

    private static Path profilePath(Path configDirectory, String profileId) {
        validateProfileId(profileId);
        return configDirectory.resolve(PROFILE_DIRECTORY).resolve(profileId + ".properties");
    }

    private static Properties moduleProperties(List<DIPXModule> modules) {
        Properties properties = new Properties();
        for (DIPXModule module : modules) {
            properties.setProperty(PREFIX + module.name(), Boolean.toString(module.enabled()));
        }
        return properties;
    }

    private static Properties readProperties(Path file, String description) throws IOException {
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(file)) {
            properties.load(input);
        } catch (IllegalArgumentException malformedFile) {
            throw new IOException("Malformed " + description, malformedFile);
        }
        return properties;
    }

    private static void writeAtomically(Path target, Properties properties,
                                        String temporaryPrefix, String description) throws IOException {
        Path directory = target.getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, temporaryPrefix, ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                properties.store(output, description);
            }
            try {
                Files.move(temporary, target,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
