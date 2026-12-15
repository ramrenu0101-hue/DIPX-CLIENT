package com.dipx.client.ci;

import com.dipx.client.gui.DIPXLayout;
import com.dipx.client.gui.DIPXThemePalette;
import com.dipx.client.module.DIPXModule;
import com.dipx.client.module.ModuleCategory;
import com.dipx.client.module.ModuleRegistry;
import com.dipx.client.module.ModuleConfigStore;
import com.dipx.client.module.MaceLandingTelemetry;
import com.dipx.client.module.WebEscapeTelemetry;
import com.dipx.client.module.SpearChargeTelemetry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Dependency-free regression checks run by the GitHub Actions build. */
public final class ModuleRegistrySmokeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        ModuleRegistry.registerDefaults();
        List<DIPXModule> modules = ModuleRegistry.all();
        check(modules.size() == 20, "Expected 20 implemented modules, got " + modules.size());
        check(ModuleRegistry.enabledCount() == 0, "Modules must start disabled");

        Set<String> names = new HashSet<>();
        for (DIPXModule module : modules) {
            check(module.name() != null && !module.name().isBlank(), "Module name is empty");
            check(module.description() != null && !module.description().isBlank(),
                    "Description missing for " + module.name());
            check(module.category() != null, "Category missing for " + module.name());
            check(names.add(module.name()), "Duplicate module " + module.name());
        }

        check(names.contains("Mace Smash HUD"), "Mace timing HUD is missing");
        check(names.contains("Mace Landing HUD"), "Mace landing timing HUD is missing");
        check(names.contains("Spear Inventory HUD"), "Spear inventory HUD is missing");
        check(names.contains("Breach Status HUD"), "Breach status HUD is missing");
        check(names.contains("Weapon Swap HUD"), "Weapon swap HUD is missing");
        check(names.contains("Attack Cooldown HUD"), "Manual attack timing HUD is missing");
        check(names.contains("Spear Assist HUD"), "Manual spear helper HUD is missing");
        check(names.contains("Spear Charge HUD"), "Manual spear charge telemetry HUD is missing");
        check(names.contains("Shield Status HUD"), "Manual shield status HUD is missing");
        check(names.contains("Movement Telemetry HUD"), "Movement telemetry HUD is missing");
        check(names.contains("Web Escape HUD"), "Manual cobweb contact helper is missing");
        check(names.contains("Pearl Trajectory HUD"), "Pearl trajectory preview module is missing");

        List<DIPXModule> combatCategory = ModuleRegistry.search(ModuleCategory.COMBAT, "");
        check(combatCategory.size() == 6
                        && combatCategory.stream().allMatch(module -> module.category() == ModuleCategory.COMBAT),
                "An empty search must remain scoped to the selected category");
        List<DIPXModule> spearSearch = ModuleRegistry.search(ModuleCategory.COMBAT, "  sPeAr  ");
        check(spearSearch.size() == 3
                        && spearSearch.get(0).name().equals("Spear Inventory HUD")
                        && spearSearch.stream().allMatch(module -> module.category() == ModuleCategory.SPEAR_PVP),
                "A non-empty search must find Spear modules globally and preserve registry order");
        List<DIPXModule> targetSearch = ModuleRegistry.search(ModuleCategory.COMBAT, "Target");
        check(!targetSearch.isEmpty() && targetSearch.get(0).name().equals("Target Info HUD")
                        && targetSearch.stream().anyMatch(module -> module.name().equals("Spear Assist HUD")),
                "Global target search did not include matches outside the selected category");
        check(ModuleRegistry.search(ModuleCategory.COMBAT, "no-such-dipx-module").isEmpty(),
                "A query with no matches should return an empty result");

        Set<Integer> themeAccents = new HashSet<>();
        for (int index = 0; index < DIPXThemePalette.COUNT; index++) {
            DIPXThemePalette palette = DIPXThemePalette.of(index);
            check(themeAccents.add(palette.accent()), "Theme accent is duplicated at index " + index);
            check(((palette.panel() >>> 16) & 255) < 90
                            && ((palette.panel() >>> 8) & 255) < 90
                            && (palette.panel() & 255) < 90,
                    "Theme panel must remain dark for mobile readability at index " + index);
            check(((palette.card() >>> 16) & 255) < 110
                            && ((palette.card() >>> 8) & 255) < 110
                            && (palette.card() & 255) < 110,
                    "Theme cards must remain dark at index " + index);
        }
        DIPXThemePalette dipxDefault = DIPXThemePalette.of(0);
        int defaultRed = (dipxDefault.accent() >>> 16) & 255;
        int defaultGreen = (dipxDefault.accent() >>> 8) & 255;
        int defaultBlue = dipxDefault.accent() & 255;
        check(defaultBlue > defaultRed && defaultRed > defaultGreen,
                "Default DIPX theme should be violet, not red");
        check(DIPXThemePalette.of(DIPXThemePalette.COUNT).equals(dipxDefault)
                        && DIPXThemePalette.of(-1).equals(DIPXThemePalette.of(DIPXThemePalette.COUNT - 1)),
                "Theme palette indices must wrap safely");

        String idleSpear = com.dipx.client.module.CombatHudTelemetry.spearChargeLine(false, 0, 0.0);
        check(idleSpear.equals("Spear charge: IDLE | Horizontal speed: 0.00 b/t"),
                "Idle spear telemetry is incorrect: " + idleSpear);
        String chargingSpear = com.dipx.client.module.CombatHudTelemetry.spearChargeLine(true, 17, 0.42);
        check(chargingSpear.equals("Spear charge: 17t | Horizontal speed: 0.42 b/t"),
                "Active spear telemetry is incorrect: " + chargingSpear);
        String sanitizedSpear = com.dipx.client.module.CombatHudTelemetry.spearChargeLine(true, -4, Double.NaN);
        check(sanitizedSpear.equals("Spear charge: 0t | Horizontal speed: 0.00 b/t"),
                "Invalid telemetry inputs were not sanitized: " + sanitizedSpear);

        check(SpearChargeTelemetry.chargeLine(false, false, 0, 0, 10, 30, 60, 0.0)
                        .equals("Spear: NOT HELD"),
                "Spear charge HUD must distinguish no held spear");
        check(SpearChargeTelemetry.chargeLine(true, false, 0, 0, 10, 30, 60, 0.0)
                        .equals("Spear: IDLE | speed: 0.00 b/t"),
                "Idle held-spear state is incorrect");
        String spearWarmup = SpearChargeTelemetry.chargeLine(
                true, true, 1, 4, 10, 30, 60, 0.10);
        check(spearWarmup.equals("Spear: WARMUP 3t left | use: 1t | speed: 0.10 b/t"),
                "Data-driven spear warmup state is incorrect: " + spearWarmup);
        String spearEngaged = SpearChargeTelemetry.chargeLine(
                true, true, 4, 4, 10, 30, 60, 0.24);
        check(spearEngaged.equals("Spear: ENGAGED 10t left | use: 4t | speed: 0.24 b/t"),
                "Spear engaged window is incorrect: " + spearEngaged);
        String spearTired = SpearChargeTelemetry.chargeLine(
                true, true, 14, 4, 10, 30, 60, 0.31);
        check(spearTired.equals("Spear: TIRED 20t left | use: 14t | speed: 0.31 b/t"),
                "Spear tired window is incorrect: " + spearTired);
        String spearDisengaged = SpearChargeTelemetry.chargeLine(
                true, true, 34, 4, 10, 30, 60, 0.38);
        check(spearDisengaged.equals("Spear: DISENGAGED 30t left | use: 34t | speed: 0.38 b/t"),
                "Spear damage-only window is incorrect: " + spearDisengaged);
        String spearWindowEnded = SpearChargeTelemetry.chargeLine(
                true, true, 64, 4, 10, 30, 60, 0.42);
        check(spearWindowEnded.equals("Spear: WINDOW ENDED | use: 64t | speed: 0.42 b/t"),
                "Spear charge expiry state is incorrect: " + spearWindowEnded);
        String spearUnknownWindow = SpearChargeTelemetry.chargeLine(
                true, true, 12, 4, 30, 10, 60, Double.NaN);
        check(spearUnknownWindow.equals("Spear: WINDOW UNKNOWN | use: 12t | speed: 0.00 b/t"),
                "Malformed spear timing data was not handled safely: " + spearUnknownWindow);

        String speedNotHeld = SpearChargeTelemetry.manualSpeedLine(
                false, false, 0.0, Double.NaN, 0.0, 0.0);
        check(speedNotHeld.equals("Spear speed: NOT HELD"),
                "Speed estimate must require a held spear: " + speedNotHeld);
        String speedNoTarget = SpearChargeTelemetry.manualSpeedLine(
                true, false, 6.0, Double.NaN, 4.0, 4.6);
        check(speedNoTarget.equals("Spear speed (b/s): Att 6.0/4.0 | Rel --/4.6"),
                "No-target spear estimate is incorrect: " + speedNoTarget);
        String speedMet = SpearChargeTelemetry.manualSpeedLine(
                true, true, 6.0, 0.0, 4.0, 4.6);
        check(speedMet.equals("Spear speed (b/s): Att 6.0/4.0 | Rel 6.0/4.6 | SPEED OK"),
                "Crosshair-only speed conditions should be met: " + speedMet);
        String speedRelativeLow = SpearChargeTelemetry.manualSpeedLine(
                true, true, 6.0, 2.0, 4.0, 4.6);
        check(speedRelativeLow.equals("Spear speed (b/s): Att 6.0/4.0 | Rel 4.0/4.6 | SPEED LOW"),
                "Relative-speed threshold should be low: " + speedRelativeLow);
        String speedAttackerLow = SpearChargeTelemetry.manualSpeedLine(
                true, true, 3.9, 0.0, 4.0, 0.0);
        check(speedAttackerLow.equals("Spear speed (b/s): Att 3.9/4.0 | Rel 3.9/0.0 | SPEED LOW"),
                "Attacker-speed threshold should be low: " + speedAttackerLow);
        String speedNoClosing = SpearChargeTelemetry.manualSpeedLine(
                true, true, 2.0, 4.0, 0.0, 1.0);
        check(speedNoClosing.equals("Spear speed (b/s): Att 2.0/0.0 | Rel 0.0/1.0 | SPEED LOW"),
                "Negative relative speed must be floored to zero: " + speedNoClosing);
        String speedInvalidTarget = SpearChargeTelemetry.manualSpeedLine(
                true, true, 5.0, Double.NaN, 0.0, 4.6);
        check(speedInvalidTarget.equals("Spear speed: TARGET SPEED UNKNOWN"),
                "Invalid target speed should be reported: " + speedInvalidTarget);
        String speedInvalidComponent = SpearChargeTelemetry.manualSpeedLine(
                true, true, 5.0, 0.0, Double.NaN, 4.6);
        check(speedInvalidComponent.equals("Spear speed: COMPONENT UNKNOWN"),
                "Missing component thresholds should not be guessed: " + speedInvalidComponent);

        String spearNotHeld = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                false, 2.0, 4.5, false, Double.NaN, false);
        check(spearNotHeld.equals("Spear reach: NOT HELD"),
                "Spear reach HUD must require a held spear: " + spearNotHeld);
        String spearNoTarget = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, false, Double.NaN, false);
        check(spearNoTarget.equals("Spear reach: 2.0-4.5m | NO TARGET"),
                "Vanilla spear reach bounds were not displayed: " + spearNoTarget);
        String spearCreativeRange = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 6.5, false, Double.NaN, false);
        check(spearCreativeRange.equals("Spear reach: 2.0-6.5m | NO TARGET"),
                "Creative spear reach was not displayed from the active component: " + spearCreativeRange);
        String spearTooClose = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, true, 1.5, false);
        check(spearTooClose.equals("Spear reach: 2.0-4.5m | ENTITY TOO CLOSE 1.5m"),
                "Target below vanilla minimum reach was not classified: " + spearTooClose);
        String spearMinBoundary = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, true, 2.0, false);
        check(spearMinBoundary.equals("Spear reach: 2.0-4.5m | ENTITY IN RANGE 2.0m"),
                "Inclusive spear minimum boundary was not accepted: " + spearMinBoundary);
        String spearEntity = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, true, 3.7, false);
        check(spearEntity.equals("Spear reach: 2.0-4.5m | ENTITY IN RANGE 3.7m"),
                "In-range crosshair entity was not classified: " + spearEntity);
        String spearMaxBoundary = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, true, 4.5, false);
        check(spearMaxBoundary.equals("Spear reach: 2.0-4.5m | ENTITY IN RANGE 4.5m"),
                "Inclusive spear maximum boundary was not accepted: " + spearMaxBoundary);
        String spearOutOfRange = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, true, 4.8, false);
        check(spearOutOfRange.equals("Spear reach: 2.0-4.5m | ENTITY OUT OF RANGE 4.8m"),
                "Target beyond vanilla maximum reach was not classified: " + spearOutOfRange);
        String spearInvalidDistance = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, true, Double.NaN, false);
        check(spearInvalidDistance.equals("Spear reach: 2.0-4.5m | ENTITY UNDER CROSSHAIR"),
                "Invalid crosshair distance was not handled safely: " + spearInvalidDistance);
        String spearBlock = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, 2.0, 4.5, false, Double.NaN, true);
        check(spearBlock.equals("Spear reach: 2.0-4.5m | BLOCK HIT"),
                "Block obstruction state was not displayed: " + spearBlock);
        String spearInvalidRange = com.dipx.client.module.CombatHudTelemetry.spearRangeLine(
                true, Double.NaN, 4.5, false, Double.NaN, false);
        check(spearInvalidRange.equals("Spear reach: UNAVAILABLE"),
                "Invalid spear range was not handled safely: " + spearInvalidRange);

        String groundedMovement = com.dipx.client.module.MovementHudTelemetry.movementLine(
                0.0, 0.0, true, false, false);
        check(groundedMovement.equals("Move: 0.00 b/t | Y: +0.00 | GROUND | NORMAL"),
                "Grounded movement telemetry is incorrect: " + groundedMovement);
        String sprintFall = com.dipx.client.module.MovementHudTelemetry.movementLine(
                0.42, -0.18, false, true, false);
        check(sprintFall.equals("Move: 0.42 b/t | Y: -0.18 | AIR | SPRINT"),
                "Airborne sprint telemetry is incorrect: " + sprintFall);
        String sneaking = com.dipx.client.module.MovementHudTelemetry.movementLine(
                0.05, 0.0, true, false, true);
        check(sneaking.equals("Move: 0.05 b/t | Y: +0.00 | GROUND | SNEAK"),
                "Sneak state telemetry is incorrect: " + sneaking);
        String sanitizedMovement = com.dipx.client.module.MovementHudTelemetry.movementLine(
                Double.NaN, Double.POSITIVE_INFINITY, false, false, false);
        check(sanitizedMovement.equals("Move: 0.00 b/t | Y: +0.00 | AIR | NORMAL"),
                "Non-finite movement inputs were not sanitized: " + sanitizedMovement);

        String maceNotHeld = com.dipx.client.module.MaceImpactTelemetry.impactLine(
                false, true, 3.0, -0.4);
        check(maceNotHeld.equals("Mace: NOT HELD | Fall: 3.0 | Down: 0.40 b/t"),
                "Mace HUD must not claim readiness when the mace is not held: " + maceNotHeld);
        String maceReady = com.dipx.client.module.MaceImpactTelemetry.impactLine(
                true, true, 2.2, -0.55);
        check(maceReady.equals("Mace: SMASH READY | Fall: 2.2 | Down: 0.55 b/t"),
                "Vanilla smash-ready state was not shown: " + maceReady);
        String maceBuilding = com.dipx.client.module.MaceImpactTelemetry.impactLine(
                true, false, 0.7, -0.20);
        check(maceBuilding.equals("Mace: BUILDING | 0.8 to 1.5 fall | Down: 0.20 b/t"),
                "Mace fall-distance guidance is incorrect: " + maceBuilding);
        String macePending = com.dipx.client.module.MaceImpactTelemetry.impactLine(
                true, false, 1.6, -0.15);
        check(macePending.equals("Mace: FALLING | Vanilla check pending | Fall: 1.6 | Down: 0.15 b/t"),
                "Mace HUD must defer to the vanilla readiness predicate: " + macePending);
        String maceWaiting = com.dipx.client.module.MaceImpactTelemetry.impactLine(
                true, false, 0.0, 0.0);
        check(maceWaiting.equals("Mace: WAIT | Fall: 0.0 | Down: 0.00 b/t"),
                "Mace idle state is incorrect: " + maceWaiting);
        String maceSanitized = com.dipx.client.module.MaceImpactTelemetry.impactLine(
                true, false, Double.NaN, Double.NEGATIVE_INFINITY);
        check(maceSanitized.equals("Mace: WAIT | Fall: 0.0 | Down: 0.00 b/t"),
                "Invalid Mace telemetry inputs were not sanitized: " + maceSanitized);

        int maceLandingTicks = MaceLandingTelemetry.estimateTicksToGround(
                4.0, -0.20, 0.08, 0.98, 80);
        check(maceLandingTicks > 0 && maceLandingTicks < 80,
                "Falling Mace landing estimate did not converge: " + maceLandingTicks);
        check(MaceLandingTelemetry.estimateTicksToGround(
                        0.05, 0.0, 0.08, 0.98, 80) == 0,
                "Near-ground Mace landing should resolve immediately");
        int risingLandingTicks = MaceLandingTelemetry.estimateTicksToGround(
                4.0, 0.25, 0.08, 0.98, 80);
        check(risingLandingTicks > maceLandingTicks,
                "Rising player should take longer to reach the floor");
        check(MaceLandingTelemetry.estimateTicksToGround(
                        1000.0, -0.2, 0.08, 0.98, 5) == -1,
                "Landing estimator ignored its bounded prediction horizon");
        check(MaceLandingTelemetry.estimateTicksToGround(
                        Double.NaN, -0.2, 0.08, 0.98, 80) == -1,
                "Invalid landing input was not rejected");

        String maceLandingNotHeld = MaceLandingTelemetry.landingLine(false, 4.0, -0.2, 80);
        check(maceLandingNotHeld.equals("Mace landing: NOT HELD"),
                "Landing HUD must require a held mace: " + maceLandingNotHeld);
        String maceLandingGround = MaceLandingTelemetry.landingLine(true, 0.05, 0.0, 80);
        check(maceLandingGround.equals("Mace landing: GROUND | gap: 0.1m"),
                "Near-ground landing status is incorrect: " + maceLandingGround);
        String maceLandingRising = MaceLandingTelemetry.landingLine(true, 4.0, 0.25, 80);
        check(maceLandingRising.equals("Mace landing: RISING | gap: 4.0m | up: 0.25 b/t"),
                "Rising landing status is incorrect: " + maceLandingRising);
        String maceLandingFalling = MaceLandingTelemetry.landingLine(true, 4.0, -0.20, 80);
        check(maceLandingFalling.contains("~" + maceLandingTicks + "t")
                        && maceLandingFalling.contains("gap: 4.0m")
                        && maceLandingFalling.contains("down: 0.20 b/t"),
                "Falling landing estimate is incorrect: " + maceLandingFalling);
        String maceLandingBeyondHorizon = MaceLandingTelemetry.landingLine(true, 1000.0, -0.2, 5);
        check(maceLandingBeyondHorizon.contains(">5t"),
                "Landing HUD did not report a bounded horizon: " + maceLandingBeyondHorizon);
        check(MaceLandingTelemetry.landingLine(true, Double.NaN, -0.2, 80)
                        .equals("Mace landing: UNAVAILABLE"),
                "Invalid landing display input was not handled safely");

        String noPlayerTarget = com.dipx.client.module.ShieldStatusTelemetry.shieldLine(
                false, true, true, 20, 336);
        check(noPlayerTarget.equals("Shield: NO PLAYER TARGET"),
                "Shield HUD must ignore non-player crosshair targets: " + noPlayerTarget);
        String noShield = com.dipx.client.module.ShieldStatusTelemetry.shieldLine(
                true, false, false, 0, 0);
        check(noShield.equals("Shield: NONE"),
                "Shield HUD reported a shield when none is carried: " + noShield);
        String blockingShield = com.dipx.client.module.ShieldStatusTelemetry.shieldLine(
                true, true, true, 252, 336);
        check(blockingShield.equals("Shield: BLOCKING | Durability: 252/336 (75%)"),
                "Blocking shield status is incorrect: " + blockingShield);
        String carriedLowShield = com.dipx.client.module.ShieldStatusTelemetry.shieldLine(
                true, true, false, 50, 336);
        check(carriedLowShield.equals("Shield: CARRIED | Durability: 50/336 (15%) | LOW"),
                "Low shield durability warning is incorrect: " + carriedLowShield);
        String unknownShieldDurability = com.dipx.client.module.ShieldStatusTelemetry.shieldLine(
                true, true, false, -4, 0);
        check(unknownShieldDurability.equals("Shield: CARRIED | Durability: unknown"),
                "Unknown or invalid shield durability was not handled: " + unknownShieldDurability);

        var pearlOrigin = new com.dipx.client.module.PearlTrajectoryTelemetry.Point(0, 0, 0, 0);
        var clearPearl = com.dipx.client.module.PearlTrajectoryTelemetry.trace(
                pearlOrigin, 1.5, 0.0, 0.0, 0.03, 6,
                (from, to, tick) -> null,
                point -> new com.dipx.client.module.PearlTrajectoryTelemetry.DragSample(0.99, false));
        check(clearPearl.stopReason() == com.dipx.client.module.PearlTrajectoryTelemetry.StopReason.RANGE_LIMIT
                        && clearPearl.ticks() == 6 && clearPearl.points().size() == 7,
                "Clear pearl trajectory did not respect its bounded tick budget");
        check(clearPearl.horizontalRange() > 7.0 && clearPearl.heightDelta() < 0.0,
                "Pearl drag/gravity simulation did not advance horizontally and fall vertically");

        var blockPearl = com.dipx.client.module.PearlTrajectoryTelemetry.trace(
                pearlOrigin, 1.0, 0.0, 0.0, 0.03, 10,
                (from, to, tick) -> tick == 3
                        ? new com.dipx.client.module.PearlTrajectoryTelemetry.Collision(
                                com.dipx.client.module.PearlTrajectoryTelemetry.StopReason.BLOCK,
                                new com.dipx.client.module.PearlTrajectoryTelemetry.Point(
                                        to.x(), to.y(), to.z(), tick))
                        : null,
                point -> new com.dipx.client.module.PearlTrajectoryTelemetry.DragSample(0.99, false));
        check(blockPearl.stopReason() == com.dipx.client.module.PearlTrajectoryTelemetry.StopReason.BLOCK
                        && blockPearl.ticks() == 3,
                "Block collision was not reported at the first hit tick");

        var entityPearl = com.dipx.client.module.PearlTrajectoryTelemetry.trace(
                pearlOrigin, 1.0, 0.0, 0.0, 0.03, 10,
                (from, to, tick) -> tick == 2
                        ? new com.dipx.client.module.PearlTrajectoryTelemetry.Collision(
                                com.dipx.client.module.PearlTrajectoryTelemetry.StopReason.ENTITY, to)
                        : null,
                point -> new com.dipx.client.module.PearlTrajectoryTelemetry.DragSample(0.99, false));
        check(entityPearl.stopReason() == com.dipx.client.module.PearlTrajectoryTelemetry.StopReason.ENTITY
                        && entityPearl.ticks() == 2,
                "Entity collision guidance was not reported");

        var waterPearl = com.dipx.client.module.PearlTrajectoryTelemetry.trace(
                pearlOrigin, 1.0, 0.2, 0.0, 0.03, 4, (from, to, tick) -> null,
                point -> new com.dipx.client.module.PearlTrajectoryTelemetry.DragSample(0.8, true));
        check(waterPearl.touchedFluid(), "Water drag was not marked as an approximate fluid path");
        check(com.dipx.client.module.PearlTrajectoryTelemetry.summary(false, clearPearl)
                        .equals("Pearl path: NO PEARL IN INVENTORY"),
                "Missing-pearl status is incorrect");
        check(com.dipx.client.module.PearlTrajectoryTelemetry.summary(true, blockPearl)
                        .contains("BLOCK HIT @ 3t"),
                "Block collision summary is incorrect");
        var invalidPearl = com.dipx.client.module.PearlTrajectoryTelemetry.trace(
                pearlOrigin, Double.NaN, 0.0, 0.0, 0.03, 10,
                (from, to, tick) -> null,
                point -> new com.dipx.client.module.PearlTrajectoryTelemetry.DragSample(0.99, false));
        check(invalidPearl.stopReason() == com.dipx.client.module.PearlTrajectoryTelemetry.StopReason.UNAVAILABLE
                        && invalidPearl.points().isEmpty(),
                "Invalid pearl trajectory input was not rejected safely");

        check(WebEscapeTelemetry.statusLine(0, 0.0).equals("Web Escape: CLEAR"),
                "Clear cobweb state is incorrect");
        String oneCobweb = WebEscapeTelemetry.statusLine(1, 0.37);
        check(oneCobweb.equals("Web Escape: COBWEB CONTACT | blocks: 1 | move: 0.37 b/t | MANUAL"),
                "Single-block cobweb contact guidance is incorrect: " + oneCobweb);
        String twoCobwebs = WebEscapeTelemetry.statusLine(2, Double.NaN);
        check(twoCobwebs.equals("Web Escape: COBWEB CONTACT | blocks: 2 | move: 0.00 b/t | MANUAL"),
                "Multiple-block cobweb contact or invalid speed handling is incorrect: " + twoCobwebs);
        check(WebEscapeTelemetry.statusLine(-1, 0.2).equals("Web Escape: UNAVAILABLE"),
                "Unavailable cobweb scan was not handled safely");

        DIPXModule first = modules.get(0);
        first.toggle();
        check(first.enabled(), "Toggle did not enable the module");
        check(ModuleRegistry.enabledCount() == 1, "Enabled count did not update");
        first.setEnabled(false);
        check(ModuleRegistry.enabledCount() == 0, "Enabled count did not reset");

        ModuleRegistry.registerDefaults();
        check(ModuleRegistry.all().size() == 20, "Repeated registration duplicated modules");

        // Settings round-trip through a temporary config directory, never the user's config.
        java.nio.file.Path configDirectory = null;
        try {
            configDirectory = java.nio.file.Files.createTempDirectory("dipx-config-test");
            DIPXModule fullBright = modules.stream()
                    .filter(module -> module.name().equals("FullBright")).findFirst().orElseThrow();
            DIPXModule spearAssist = modules.stream()
                    .filter(module -> module.name().equals("Spear Assist HUD")).findFirst().orElseThrow();
            DIPXModule maceLanding = modules.stream()
                    .filter(module -> module.name().equals("Mace Landing HUD")).findFirst().orElseThrow();
            DIPXModule webEscape = modules.stream()
                    .filter(module -> module.name().equals("Web Escape HUD")).findFirst().orElseThrow();
            fullBright.setEnabled(true);
            spearAssist.setEnabled(true);
            maceLanding.setEnabled(true);
            webEscape.setEnabled(true);
            ModuleConfigStore.save(configDirectory, modules);
            java.nio.file.Path configFile = configDirectory.resolve(ModuleConfigStore.FILE_NAME);
            check(java.nio.file.Files.isRegularFile(configFile), "Config file was not written");

            for (DIPXModule module : modules) module.setEnabled(false);
            ModuleConfigStore.load(configDirectory, modules);
            check(fullBright.enabled() && spearAssist.enabled() && maceLanding.enabled() && webEscape.enabled(),
                    "Enabled module states were not restored");
            check(ModuleRegistry.enabledCount() == 4, "Restored enabled count is incorrect");

            check(ModuleConfigStore.profileIds().equals(List.of(
                            "all-rounder", "mace-pvp", "spear-pvp", "movement", "minimal-hud")),
                    "Quick profile list or ordering changed unexpectedly");

            for (DIPXModule module : modules) module.setEnabled(false);
            boolean maceWasSaved = ModuleConfigStore.loadProfile(configDirectory, "mace-pvp", modules);
            check(!maceWasSaved && ModuleRegistry.enabledCount() == 10,
                    "Built-in Mace PvP profile should apply ten real helpers");
            check(modules.stream().filter(module -> module.name().equals("Mace Smash HUD"))
                            .findFirst().orElseThrow().enabled()
                            && modules.stream().filter(module -> module.name().equals("Mace Landing HUD"))
                            .findFirst().orElseThrow().enabled()
                            && !modules.stream().filter(module -> module.name().equals("Spear Charge HUD"))
                            .findFirst().orElseThrow().enabled(),
                    "Mace profile enabled the wrong combat helpers");

            ModuleConfigStore.saveProfile(configDirectory, "mace-pvp", modules);
            java.nio.file.Path profileFile = configDirectory.resolve(
                    ModuleConfigStore.PROFILE_DIRECTORY).resolve("mace-pvp.properties");
            check(java.nio.file.Files.isRegularFile(profileFile),
                    "Named Mace profile was not written");
            for (DIPXModule module : modules) module.setEnabled(false);
            check(ModuleConfigStore.loadProfile(configDirectory, "mace-pvp", modules),
                    "Saved Mace profile was not recognized on reload");
            check(ModuleRegistry.enabledCount() == 10,
                    "Saved Mace profile did not restore all module states");

            for (DIPXModule module : modules) module.setEnabled(false);
            check(!ModuleConfigStore.loadProfile(configDirectory, "spear-pvp", modules)
                            && ModuleRegistry.enabledCount() == 10,
                    "Built-in Spear PvP profile should enable ten helpers");
            check(modules.stream().filter(module -> module.name().equals("Spear Charge HUD"))
                            .findFirst().orElseThrow().enabled()
                            && !modules.stream().filter(module -> module.name().equals("Mace Smash HUD"))
                            .findFirst().orElseThrow().enabled(),
                    "Spear profile enabled the wrong combat helpers");

            for (DIPXModule module : modules) module.setEnabled(false);
            check(!ModuleConfigStore.loadProfile(configDirectory, "movement", modules)
                            && ModuleRegistry.enabledCount() == 4,
                    "Movement profile should enable four movement/player helpers");
            for (DIPXModule module : modules) module.setEnabled(false);
            check(!ModuleConfigStore.loadProfile(configDirectory, "minimal-hud", modules)
                            && ModuleRegistry.enabledCount() == 3,
                    "Minimal HUD profile should enable three essentials");
            for (DIPXModule module : modules) module.setEnabled(false);
            check(!ModuleConfigStore.loadProfile(configDirectory, "all-rounder", modules)
                            && ModuleRegistry.enabledCount() == 20,
                    "All-Rounder profile should enable every implemented module");

            boolean unsafeProfileRejected = false;
            try {
                ModuleConfigStore.loadProfile(configDirectory, "../escape", modules);
            } catch (IllegalArgumentException expected) {
                unsafeProfileRejected = true;
            }
            check(unsafeProfileRejected, "Profile IDs must not allow path traversal");

            java.nio.file.Files.createDirectories(profileFile.getParent());
            java.util.Properties malformedProfile = new java.util.Properties();
            malformedProfile.setProperty("module.FullBright", "true");
            malformedProfile.setProperty("module.Toggle Sprint", "not-a-boolean");
            try (java.io.OutputStream output = java.nio.file.Files.newOutputStream(profileFile)) {
                malformedProfile.store(output, "malformed profile regression");
            }
            for (DIPXModule module : modules) module.setEnabled(false);
            boolean malformedProfileRejected = false;
            try {
                ModuleConfigStore.loadProfile(configDirectory, "mace-pvp", modules);
            } catch (java.io.IOException expected) {
                malformedProfileRejected = true;
            }
            check(malformedProfileRejected && ModuleRegistry.enabledCount() == 0
                            && !fullBright.enabled(),
                    "Malformed profile must be rejected before changing any module");

            // Restore the independent active-config test's starting state.
            for (DIPXModule module : modules) module.setEnabled(false);
            fullBright.setEnabled(true);
            spearAssist.setEnabled(true);
            maceLanding.setEnabled(true);
            webEscape.setEnabled(true);

            java.util.Properties malformed = new java.util.Properties();
            malformed.setProperty("module.FullBright", "not-a-boolean");
            malformed.setProperty("module.Toggle Sprint", "true");
            malformed.setProperty("module.Removed Module", "true");
            try (java.io.OutputStream output = java.nio.file.Files.newOutputStream(configFile)) {
                malformed.store(output, "regression input");
            }
            ModuleConfigStore.load(configDirectory, modules);
            check(fullBright.enabled(), "Malformed value should not overwrite a valid in-memory state");
            check(modules.stream().filter(module -> module.name().equals("Toggle Sprint"))
                    .findFirst().orElseThrow().enabled(), "Known setting was not loaded");
            check(ModuleRegistry.enabledCount() == 5,
                    "Unknown settings or malformed values changed the wrong modules");

            java.nio.file.Files.writeString(configFile, "module.FullBright=\\uZZZZ\\n");
            boolean corruptFileRejected = false;
            try {
                ModuleConfigStore.load(configDirectory, modules);
            } catch (java.io.IOException expected) {
                corruptFileRejected = true;
            }
            check(corruptFileRejected, "Corrupt properties file was not reported safely");
        } catch (java.io.IOException configFailure) {
            throw new AssertionError("Module config persistence failed", configFailure);
        } finally {
            if (configDirectory != null) {
                try (var paths = java.nio.file.Files.walk(configDirectory)) {
                    for (java.nio.file.Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        java.nio.file.Files.deleteIfExists(path);
                    }
                } catch (java.io.IOException cleanupFailure) {
                    throw new AssertionError("Could not clean isolated config test directory", cleanupFailure);
                }
            }
        }

        boolean immutable = false;
        try {
            modules.clear();
        } catch (UnsupportedOperationException expected) {
            immutable = true;
        }
        check(immutable, "Registry snapshot must be immutable");

        int[] widths = {128, 160, 240, 320, 480, 854, 1280};
        int[] heights = {100, 120, 160, 240, 480, 720};
        for (int width : widths) {
            for (int height : heights) {
                DIPXLayout layout = DIPXLayout.calculate(width, height);
                check(layout.panelX() >= 0 && layout.panelY() >= 0,
                        "Panel origin outside viewport " + width + "x" + height);
                check(layout.panelX() + layout.panelWidth() <= width,
                        "Panel width overflow at " + width + "x" + height);
                check(layout.panelY() + layout.panelHeight() <= height,
                        "Panel height overflow at " + width + "x" + height);
                check(layout.sidebarWidth() <= layout.panelWidth(),
                        "Sidebar exceeds panel at " + width + "x" + height);
                check(layout.contentX() + layout.contentWidth() <= layout.panelWidth(),
                        "Content exceeds panel at " + width + "x" + height);
                check(layout.cardWidth() >= 1 && layout.cardHeight() >= 1,
                        "Card has invalid size at " + width + "x" + height);
                check(layout.columns() == 1 || layout.columns() == 2,
                        "Unexpected column count");
                check(layout.perPage() >= 1 && layout.categorySlots() >= 1,
                        "Pagination must always make progress");
                int rows = (layout.perPage() + layout.columns() - 1) / layout.columns();
                int contentBottom = layout.contentTop()
                        + rows * layout.cardHeight() + (rows - 1) * layout.rowGap();
                check(contentBottom <= layout.panelHeight() - layout.footerHeight() - 8,
                        "Cards overlap footer at " + width + "x" + height);
            }
        }

        DIPXLayout compact = DIPXLayout.calculate(427, 240, 0.85);
        DIPXLayout expanded = DIPXLayout.calculate(854, 480, 1.15);
        DIPXLayout invalidScale = DIPXLayout.calculate(427, 240, Double.NaN);
        check(compact.panelWidth() < DIPXLayout.calculate(427, 240).panelWidth(),
                "Compact UI scale did not reduce the panel width");
        check(expanded.panelWidth() > DIPXLayout.calculate(854, 480).panelWidth(),
                "Expanded UI scale did not increase the panel width");
        check(invalidScale.equals(DIPXLayout.calculate(427, 240)),
                "Non-finite UI scale should fall back to 1.0");
        check(compact.panelX() >= 0 && compact.panelY() >= 0
                        && compact.panelX() + compact.panelWidth() <= 427
                        && compact.panelY() + compact.panelHeight() <= 240,
                "Scaled compact layout escaped the screen bounds");

        System.out.println("DIPX regression checks passed: 20 modules, pearl/shield/Mace landing/Mace/Spear/Web Escape and movement telemetry, idempotent registry, "
                + "enabled counter, immutable snapshot, and responsive layouts.");
    }
}
