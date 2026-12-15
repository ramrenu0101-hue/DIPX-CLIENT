#!/usr/bin/env bash
set -euo pipefail

: "${DIPX_PROJECT:?DIPX_PROJECT was not set by the build workflow}"
mkdir -p gui-smoke
SMOKE_CONFIG_DIR="$PWD/gui-smoke/config"
rm -rf "$SMOKE_CONFIG_DIR"
mkdir -p "$SMOKE_CONFIG_DIR"
LOG="gui-smoke/runClient.log"
export LIBGL_ALWAYS_SOFTWARE=1
export MESA_GL_VERSION_OVERRIDE=4.5
export ALSOFT_DRIVERS=null
unset WAYLAND_DISPLAY

echo "Launcher DISPLAY=${DISPLAY:-unset}" | tee -a gui-smoke/smoke-status.txt
timeout 8s xdpyinfo -display "${DISPLAY:?DISPLAY is required}" > gui-smoke/launcher-display.txt 2>&1
timeout 8s glxinfo -B > gui-smoke/launcher-glxinfo.txt 2>&1 || echo "Launcher GLX probe timed out; continuing to game launch." | tee -a gui-smoke/smoke-status.txt

timeout 15s gradle --stop >/dev/null 2>&1 || echo "Gradle daemon stop timed out" | tee -a gui-smoke/smoke-status.txt
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Ddipx.smoke.gui=true -Ddipx.smoke.configDir=$SMOKE_CONFIG_DIR"
gradle -p "$DIPX_PROJECT" runClient --no-daemon --console=plain >"$LOG" 2>&1 &
GRADLE_PID=$!
OPENBOX_PID=""

cleanup() {
  if [[ -n "$OPENBOX_PID" ]] && kill -0 "$OPENBOX_PID" 2>/dev/null; then
    kill -TERM "$OPENBOX_PID" 2>/dev/null || true
  fi
  if kill -0 "$GRADLE_PID" 2>/dev/null; then
    pkill -TERM -P "$GRADLE_PID" 2>/dev/null || true
    kill -TERM "$GRADLE_PID" 2>/dev/null || true
  fi
  cp /tmp/dipx-openbox.log gui-smoke/openbox.log 2>/dev/null || true
}
trap cleanup EXIT

# Loom may wrap runClient in its own xvfb-run. Read DISPLAY and XAUTHORITY
# from the actual Java game process, not the wrapper shell, or input/capture
# can target the outer X server or fail X11 authentication.
GAME_PID=""
GAME_DISPLAY=""
GAME_XAUTHORITY=""
for attempt in $(seq 1 75); do
  GAME_PID="$(ps -eo pid=,comm=,args= | awk '$2 == "java" && /net.fabricmc.devlaunchinjector.Main/ {print $1; exit}')"
  if [[ -n "$GAME_PID" && -r "/proc/$GAME_PID/environ" ]]; then
    GAME_DISPLAY="$(tr '\0' '\n' < "/proc/$GAME_PID/environ" | sed -n 's/^DISPLAY=//p' | head -n 1)"
    GAME_XAUTHORITY="$(tr '\0' '\n' < "/proc/$GAME_PID/environ" | sed -n 's/^XAUTHORITY=//p' | head -n 1)"
    if [[ -n "$GAME_DISPLAY" ]]; then break; fi
  fi
  if ! kill -0 "$GRADLE_PID" 2>/dev/null; then
    wait "$GRADLE_PID" || true
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done

if [[ -z "$GAME_PID" || -z "$GAME_DISPLAY" ]]; then
  echo "Minecraft Java process or its X display was not found."
  ps -eo pid,ppid,comm,args | grep -E 'gradle|Minecraft|devlaunchinjector|Xvfb' | grep -v grep | tee gui-smoke/process-debug.txt || true
  tail -n 180 "$LOG"
  exit 1
fi

export DISPLAY="$GAME_DISPLAY"
if [[ -n "$GAME_XAUTHORITY" ]]; then export XAUTHORITY="$GAME_XAUTHORITY"; fi
echo "Minecraft PID=$GAME_PID DISPLAY=$DISPLAY XAUTHORITY=${XAUTHORITY:-unset}" | tee -a gui-smoke/smoke-status.txt
timeout 8s xdpyinfo -display "$DISPLAY" > gui-smoke/game-display.txt 2>&1
timeout 8s glxinfo -B > gui-smoke/game-glxinfo.txt 2>&1 || echo "Game GLX probe timed out; window/render smoke test remains authoritative." | tee -a gui-smoke/smoke-status.txt

openbox --sm-disable >/tmp/dipx-openbox.log 2>&1 &
OPENBOX_PID=$!
sleep 2

WINDOW=""
for attempt in $(seq 1 60); do
  WINDOW="$(xdotool search --onlyvisible --name 'Minecraft' 2>/dev/null | head -n 1 || true)"
  if [[ -n "$WINDOW" ]] && grep -q "DIPX initialized" "$LOG"; then break; fi
  if ! kill -0 "$GAME_PID" 2>/dev/null; then
    echo "Minecraft exited before creating a visible window."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done

if [[ -z "$WINDOW" ]] || ! grep -q "DIPX initialized" "$LOG"; then
  echo "Minecraft did not expose a visible window on DISPLAY=$DISPLAY."
  wmctrl -l 2>&1 | tee gui-smoke/window-debug.txt || true
  xwininfo -root -tree 2>&1 | tee -a gui-smoke/window-debug.txt || true
  ps -eo pid,ppid,comm,args | grep -E 'gradle|Minecraft|devlaunchinjector|Xvfb|openbox' | grep -v grep | tee -a gui-smoke/window-debug.txt || true
  tail -n 180 "$LOG"
  exit 1
fi

echo "Minecraft window: $(xdotool getwindowname "$WINDOW" 2>/dev/null || echo unknown)" | tee -a gui-smoke/smoke-status.txt
xprop -id "$WINDOW" > gui-smoke/window-properties.txt 2>&1 || true
import -window "$WINDOW" gui-smoke/Minecraft-before-DIPX.png
echo "Captured pre-GUI Minecraft window for diagnostics." | tee -a gui-smoke/smoke-status.txt
for attempt in $(seq 1 30); do
  if grep -q "minecraft:textures/atlas/gui.png-atlas" "$LOG"; then break; fi
  sleep 1
done
sleep 2
wmctrl -ia "$WINDOW" 2>/dev/null || true
xdotool windowraise "$WINDOW" 2>/dev/null || true
xdotool windowactivate --sync "$WINDOW" 2>/dev/null || true
xdotool windowfocus --sync "$WINDOW"
echo "Focused X11 window=$WINDOW active=$(xdotool getwindowfocus 2>/dev/null || echo unknown)" | tee -a gui-smoke/smoke-status.txt
for attempt in $(seq 1 20); do
  if grep -q "DIPX smoke dismissed first-run accessibility onboarding" "$LOG"; then break; fi
  sleep 1
done
if ! grep -q "DIPX smoke dismissed first-run accessibility onboarding" "$LOG"; then
  echo "Smoke runner did not dismiss the first-run accessibility screen."
  tail -n 100 "$LOG"
  exit 1
fi
echo "First-run onboarding dismissed; testing the registered keybind." | tee -a gui-smoke/smoke-status.txt
for attempt in $(seq 1 20); do
  if grep -q "DIPX smoke injected registered binding event" "$LOG" \
      && grep -q "DIPX Right Shift received" "$LOG" \
      && grep -q "DIPX GUI opened" "$LOG"; then break; fi
  sleep 1
done
if ! grep -q "DIPX smoke injected registered binding event: key.keyboard.right.shift" "$LOG"; then
  echo "Smoke test did not inject the registered Right Shift binding."
  tail -n 180 "$LOG"
  exit 1
fi
if ! grep -q "DIPX Right Shift received" "$LOG" || ! grep -q "DIPX GUI opened" "$LOG"; then
  echo "Registered Right Shift binding did not open the GUI."
  tail -n 180 "$LOG"
  exit 1
fi
echo "Registered Right Shift binding opened the real DIPX screen." | tee -a gui-smoke/smoke-status.txt
for attempt in $(seq 1 15); do
  if grep -q "DIPX smoke screen rendered" "$LOG"; then break; fi
  sleep 1
done
if ! grep -q "DIPX smoke screen rendered" "$LOG"; then
  echo "DIPX screen opened but did not complete a render frame."
  tail -n 120 "$LOG"
  exit 1
fi
sleep 1
if grep -q "DIPX GUI render failed" "$LOG"; then
  echo "DIPX reported a GUI rendering exception."
  tail -n 100 "$LOG"
  exit 1
fi

import -window "$WINDOW" gui-smoke/DIPX-GUI.png
COLOR_COUNT="$(identify -format '%k' gui-smoke/DIPX-GUI.png)"
DIMENSIONS="$(identify -format '%wx%h' gui-smoke/DIPX-GUI.png)"
if [[ "$COLOR_COUNT" -lt 16 ]]; then
  echo "GUI screenshot appears blank or unrendered (unique colors: $COLOR_COUNT)."
  exit 1
fi
echo "Captured genuine running DIPX GUI screenshot: gui-smoke/DIPX-GUI.png ($DIMENSIONS, $COLOR_COUNT colors)" | tee -a gui-smoke/smoke-status.txt

# Tap the first visible module card using X11 input, not a test-only method call.
# The screen reports logical GUI coordinates; scale them to the actual Minecraft window.
LAYOUT_LINE="$(grep -m 1 'DIPX smoke screen rendered size=' "$LOG" || true)"
LAYOUT_VALUES="$(sed -nE 's/.*size=([0-9]+)x([0-9]+) firstCard=([0-9]+),([0-9]+),([0-9]+),([0-9]+) module=.*/\1 \2 \3 \4 \5 \6/p' <<< "$LAYOUT_LINE")"
if [[ -z "$LAYOUT_VALUES" || "$LAYOUT_LINE" != *"module=Target Info HUD" ]]; then
  echo "Could not resolve the first visible module card from the real GUI render."
  tail -n 100 "$LOG"
  exit 1
fi
read -r GUI_WIDTH GUI_HEIGHT CARD_X CARD_Y CARD_WIDTH CARD_HEIGHT <<< "$LAYOUT_VALUES"
GEOMETRY="$(xdotool getwindowgeometry --shell "$WINDOW")"
WINDOW_WIDTH="$(awk -F= '$1 == "WIDTH" {print $2}' <<< "$GEOMETRY")"
WINDOW_HEIGHT="$(awk -F= '$1 == "HEIGHT" {print $2}' <<< "$GEOMETRY")"
CLICK_X=$(((CARD_X + CARD_WIDTH / 2) * WINDOW_WIDTH / GUI_WIDTH))
CLICK_Y=$(((CARD_Y + CARD_HEIGHT / 2) * WINDOW_HEIGHT / GUI_HEIGHT))
CONFIG_FILE="$SMOKE_CONFIG_DIR/dipx-modules.properties"
echo "Tapping real DIPX card at window coordinates $CLICK_X,$CLICK_Y (GUI $GUI_WIDTH x $GUI_HEIGHT)." | tee -a gui-smoke/smoke-status.txt

xdotool mousemove --sync --window "$WINDOW" "$CLICK_X" "$CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke card toggled: Target Info HUD=true enabledCount=1" "$LOG" \
      && grep -Fq "DIPX smoke config reloaded: Target Info HUD=true enabledCount=1" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke card toggled: Target Info HUD=true enabledCount=1" "$LOG" \
    || ! grep -Fq "DIPX smoke config reloaded: Target Info HUD=true enabledCount=1" "$LOG"; then
  echo "A real click did not enable the first module and reload its saved setting."
  tail -n 140 "$LOG"
  exit 1
fi
if [[ ! -f "$CONFIG_FILE" ]] || ! grep -Fq 'module.Target\ Info\ HUD=true' "$CONFIG_FILE"; then
  echo "The real module-card click did not persist Target Info HUD=true."
  cat "$CONFIG_FILE" 2>/dev/null || true
  exit 1
fi
echo "Real card click saved and reloaded Target Info HUD=true." | tee -a gui-smoke/smoke-status.txt

SEARCH_LINE="$(grep -m 1 'DIPX smoke search field' "$LOG" || true)"
SEARCH_VALUES="$(sed -nE 's/.*x=([0-9]+) y=([0-9]+) width=([0-9]+) height=([0-9]+).*/\1 \2 \3 \4/p' <<< "$SEARCH_LINE")"
if [[ -z "$SEARCH_VALUES" ]]; then
  echo "Could not resolve the real DIPX search field."
  tail -n 100 "$LOG"
  exit 1
fi
read -r SEARCH_X SEARCH_Y SEARCH_WIDTH SEARCH_HEIGHT <<< "$SEARCH_VALUES"
SEARCH_CLICK_X=$(((SEARCH_X + SEARCH_WIDTH / 2) * WINDOW_WIDTH / GUI_WIDTH))
SEARCH_CLICK_Y=$(((SEARCH_Y + SEARCH_HEIGHT / 2) * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$SEARCH_CLICK_X" "$SEARCH_CLICK_Y" click 1 type --clearmodifiers "Target"
SEARCH_RESULT_LINE=""
for attempt in $(seq 1 20); do
  SEARCH_RESULT_LINE="$(grep -m 1 'DIPX smoke search results query=target' "$LOG" || true)"
  if [[ -n "$SEARCH_RESULT_LINE" ]]; then break; fi
  sleep 0.5
done
SEARCH_RESULT_COUNT="$(sed -nE 's/.*count=([0-9]+).*/\1/p' <<< "$SEARCH_RESULT_LINE")"
SEARCH_FIRST_MATCH="$(sed -nE 's/.*first=(.*)$/\1/p' <<< "$SEARCH_RESULT_LINE")"
if [[ -z "$SEARCH_RESULT_COUNT" || "$SEARCH_RESULT_COUNT" -lt 1 \
    || "$SEARCH_FIRST_MATCH" != "Target Info HUD" ]]; then
  echo "The real module search did not return Target Info HUD as its first result."
  echo "Observed search result: $SEARCH_RESULT_LINE"
  tail -n 120 "$LOG"
  exit 1
fi
xdotool key ctrl+a BackSpace type --clearmodifiers "Spear"
SPEAR_RESULT_LINE=""
for attempt in $(seq 1 20); do
  SPEAR_RESULT_LINE="$(grep -m 1 'DIPX smoke search results query=spear' "$LOG" || true)"
  if [[ -n "$SPEAR_RESULT_LINE" ]]; then break; fi
  sleep 0.5
done
SPEAR_RESULT_COUNT="$(sed -nE 's/.*count=([0-9]+).*/\1/p' <<< "$SPEAR_RESULT_LINE")"
SPEAR_FIRST_MATCH="$(sed -nE 's/.*first=(.*)$/\1/p' <<< "$SPEAR_RESULT_LINE")"
if [[ -z "$SPEAR_RESULT_COUNT" || "$SPEAR_RESULT_COUNT" -lt 3 \
    || "$SPEAR_FIRST_MATCH" != "Spear Inventory HUD" ]]; then
  echo "Global Spear search did not return all three Spear helpers."
  echo "Observed search result: $SPEAR_RESULT_LINE"
  tail -n 120 "$LOG"
  exit 1
fi
xdotool key ctrl+a BackSpace
echo "Global search found Spear modules across categories and cleared the results." \
  | tee -a gui-smoke/smoke-status.txt

TABS_LINE="$(grep -m 1 'DIPX smoke tabs' "$LOG" || true)"
TAB_VALUES="$(sed -nE 's/.*modules=([0-9]+) style=([0-9]+) configs=([0-9]+) y=([0-9]+).*/\1 \2 \3 \4/p' <<< "$TABS_LINE")"
if [[ -z "$TAB_VALUES" ]]; then
  echo "Could not resolve the real DIPX top tabs."
  tail -n 100 "$LOG"
  exit 1
fi
read -r MODULE_TAB_X STYLE_TAB_X CONFIG_TAB_X TAB_Y <<< "$TAB_VALUES"
STYLE_CLICK_X=$(((STYLE_TAB_X + 27) * WINDOW_WIDTH / GUI_WIDTH))
TAB_CLICK_Y=$(((TAB_Y + 8) * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$STYLE_CLICK_X" "$TAB_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke style page rendered themes=40" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke style page rendered themes=40" "$LOG"; then
  echo "The real DIPX Style page did not render its 40 theme presets."
  tail -n 120 "$LOG"
  exit 1
fi
GRID_LINE="$(grep -m 1 'DIPX smoke style grid' "$LOG" || true)"
GRID_VALUES="$(sed -nE 's/.*grid x=([0-9]+) y=([0-9]+) columns=([0-9]+) swatchWidth=([0-9]+).*/\1 \2 \3 \4/p' <<< "$GRID_LINE")"
if [[ -z "$GRID_VALUES" ]]; then
  echo "Could not resolve the real 40-theme palette grid."
  tail -n 100 "$LOG"
  exit 1
fi
read -r GRID_X GRID_Y GRID_COLUMNS SWATCH_WIDTH <<< "$GRID_VALUES"
THEME_INDEX=16
THEME_COLUMN=$((THEME_INDEX % GRID_COLUMNS))
THEME_ROW=$((THEME_INDEX / GRID_COLUMNS))
THEME_LOGICAL_X=$((GRID_X + THEME_COLUMN * (SWATCH_WIDTH + 4) + SWATCH_WIDTH / 2))
THEME_LOGICAL_Y=$((GRID_Y + THEME_ROW * 21 + 8))
THEME_CLICK_X=$((THEME_LOGICAL_X * WINDOW_WIDTH / GUI_WIDTH))
THEME_CLICK_Y=$((THEME_LOGICAL_Y * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$THEME_CLICK_X" "$THEME_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke theme changed index=16" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke theme changed index=16" "$LOG"; then
  echo "A real palette click did not select theme 17."
  tail -n 120 "$LOG"
  exit 1
fi
if [[ ! -f "$SMOKE_CONFIG_DIR/dipx-ui.properties" ]] \
    || ! grep -Fq 'themeIndex=16' "$SMOKE_CONFIG_DIR/dipx-ui.properties"; then
  echo "Theme selection was not persisted to the isolated UI settings file."
  cat "$SMOKE_CONFIG_DIR/dipx-ui.properties" 2>/dev/null || true
  exit 1
fi
PANEL_WIDTH=$((GUI_WIDTH < 482 ? GUI_WIDTH - 12 : 470))
PANEL_HEIGHT=$((GUI_HEIGHT < 304 ? GUI_HEIGHT - 12 : 292))
PANEL_X=$(((GUI_WIDTH - PANEL_WIDTH) / 2))
PANEL_Y=$(((GUI_HEIGHT - PANEL_HEIGHT) / 2))
HUD_STYLE_X=$(((PANEL_X + PANEL_WIDTH - 44) * WINDOW_WIDTH / GUI_WIDTH))
HUD_STYLE_Y=$(((PANEL_Y + 77) * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$HUD_STYLE_X" "$HUD_STYLE_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke HUD editor rendered" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke HUD editor rendered" "$LOG"; then
  echo "The HUD editor page did not render."
  tail -n 120 "$LOG"
  exit 1
fi
HUD_LINE="$(grep -m 1 'DIPX smoke HUD editor rendered' "$LOG" || true)"
HUD_VALUES="$(sed -nE 's/.*x=([0-9]+) y=([0-9]+) width=([0-9]+) height=([0-9]+).*/\1 \2 \3 \4/p' <<< "$HUD_LINE")"
if [[ -z "$HUD_VALUES" ]]; then echo "Could not resolve the HUD preview bounds."; exit 1; fi
read -r HUD_X HUD_Y HUD_WIDTH HUD_HEIGHT <<< "$HUD_VALUES"
HUD_START_X=$(((HUD_X + HUD_WIDTH / 2) * WINDOW_WIDTH / GUI_WIDTH))
HUD_START_Y=$(((HUD_Y + 20) * WINDOW_HEIGHT / GUI_HEIGHT))
HUD_END_X=$((HUD_START_X + 28 * WINDOW_WIDTH / GUI_WIDTH))
HUD_END_Y=$((HUD_START_Y + 18 * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$HUD_START_X" "$HUD_START_Y" mousedown 1
xdotool mousemove --sync --window "$WINDOW" "$HUD_END_X" "$HUD_END_Y"
xdotool mouseup 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke HUD drag completed saved=true" "$LOG"; then break; fi
  sleep 0.5
done
HUD_FILE="$SMOKE_CONFIG_DIR/dipx-hud-layout.properties"
HUD_STATE_AFTER_DRAG="$(grep -F 'element.movement-telemetry-hud=' "$HUD_FILE" | tail -n 1)"
if ! grep -Fq "DIPX smoke HUD drag release deltaX=" "$LOG" \
    || ! grep -Fq "saved=true" "$LOG" \
    || [[ ! -f "$HUD_FILE" ]] || [[ -z "$HUD_STATE_AFTER_DRAG" ]] \
    || [[ "$HUD_STATE_AFTER_DRAG" == *"0.02,0.02,1.0"* ]]; then
  echo "HUD drag did not persist a changed normalized position: $HUD_STATE_AFTER_DRAG"
  cat "$HUD_FILE" 2>/dev/null || true
  tail -n 120 "$LOG"
  exit 1
fi
HUD_FOOTER_HEIGHT=$((PANEL_HEIGHT / 7))
if (( HUD_FOOTER_HEIGHT < 16 )); then HUD_FOOTER_HEIGHT=16; fi
if (( HUD_FOOTER_HEIGHT > 24 )); then HUD_FOOTER_HEIGHT=24; fi
HUD_BUTTON_Y=$((PANEL_Y + PANEL_HEIGHT - HUD_FOOTER_HEIGHT - 16))
HUD_PLUS_X=$(((PANEL_X + 55) * WINDOW_WIDTH / GUI_WIDTH))
HUD_BUTTON_CLICK_Y=$((HUD_BUTTON_Y * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$HUD_PLUS_X" "$HUD_BUTTON_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke HUD scale changed direction=up" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke HUD scale changed direction=up" "$LOG"; then
  echo "HUD scale increase control did not respond."
  tail -n 100 "$LOG"
  exit 1
fi
HUD_STATE="$(grep -F 'element.movement-telemetry-hud=' "$HUD_FILE" | tail -n 1)"
if [[ "$HUD_STATE" != *",1.05" ]]; then
  echo "HUD scale increase was not persisted: $HUD_STATE"
  exit 1
fi
HUD_RESET_X=$(((PANEL_X + 96) * WINDOW_WIDTH / GUI_WIDTH))
xdotool mousemove --sync --window "$WINDOW" "$HUD_RESET_X" "$HUD_BUTTON_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke HUD layout reset" "$LOG"; then break; fi
  sleep 0.5
done
HUD_STATE="$(grep -F 'element.movement-telemetry-hud=' "$HUD_FILE" | tail -n 1)"
if ! grep -Fq "DIPX smoke HUD layout reset" "$LOG" || [[ "$HUD_STATE" != *"0.02,0.02,1.0"* ]]; then
  echo "HUD reset did not restore and persist the default anchor/scale: $HUD_STATE"
  exit 1
fi
# Replace the earlier main-page capture with one genuine capture of the completed
# HUD editor screen after drag, resize, and reset interactions.
import -window "$WINDOW" gui-smoke/DIPX-GUI.png
echo "Captured the genuine DIPX HUD editor after drag/resize/reset." | tee -a gui-smoke/smoke-status.txt
CONFIG_CLICK_X=$(((CONFIG_TAB_X + 25) * WINDOW_WIDTH / GUI_WIDTH))
xdotool mousemove --sync --window "$WINDOW" "$CONFIG_CLICK_X" "$TAB_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke configs page rendered profiles=5" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke configs page rendered profiles=5" "$LOG"; then
  echo "The real DIPX Configs page did not render its five quick profiles."
  tail -n 120 "$LOG"
  exit 1
fi
PROFILE_LINE="$(grep -m 1 'DIPX smoke config card id=mace-pvp' "$LOG" || true)"
PROFILE_VALUES="$(sed -nE 's/.*loadCenterX=([0-9]+) saveCenterX=([0-9]+) buttonCenterY=([0-9]+).*/\1 \2 \3/p' <<< "$PROFILE_LINE")"
if [[ -z "$PROFILE_VALUES" ]]; then
  echo "Could not resolve the real Mace profile LOAD/SAVE hitboxes."
  tail -n 120 "$LOG"
  exit 1
fi
read -r PROFILE_LOAD_X PROFILE_SAVE_X PROFILE_BUTTON_Y <<< "$PROFILE_VALUES"
PROFILE_LOAD_CLICK_X=$((PROFILE_LOAD_X * WINDOW_WIDTH / GUI_WIDTH))
PROFILE_SAVE_CLICK_X=$((PROFILE_SAVE_X * WINDOW_WIDTH / GUI_WIDTH))
PROFILE_BUTTON_CLICK_Y=$((PROFILE_BUTTON_Y * WINDOW_HEIGHT / GUI_HEIGHT))
xdotool mousemove --sync --window "$WINDOW" "$PROFILE_LOAD_CLICK_X" "$PROFILE_BUTTON_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke profile loaded id=mace-pvp saved=false enabledCount=10" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke profile loaded id=mace-pvp saved=false enabledCount=10" "$LOG"; then
  echo "Loading the built-in Mace PvP profile did not enable its ten helpers."
  tail -n 120 "$LOG"
  exit 1
fi
if [[ ! -f "$CONFIG_FILE" ]] \
    || ! grep -Fq 'module.Mace\ Smash\ HUD=true' "$CONFIG_FILE" \
    || ! grep -Fq 'module.Spear\ Charge\ HUD=false' "$CONFIG_FILE"; then
  echo "Applying the Mace profile did not persist the expected active module states."
  cat "$CONFIG_FILE" 2>/dev/null || true
  exit 1
fi
xdotool mousemove --sync --window "$WINDOW" "$PROFILE_SAVE_CLICK_X" "$PROFILE_BUTTON_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke profile saved id=mace-pvp enabledCount=10" "$LOG"; then break; fi
  sleep 0.5
done
PROFILE_FILE="$SMOKE_CONFIG_DIR/dipx-profiles/mace-pvp.properties"
if ! grep -Fq "DIPX smoke profile saved id=mace-pvp enabledCount=10" "$LOG" \
    || [[ ! -f "$PROFILE_FILE" ]] \
    || ! grep -Fq 'module.Mace\ Smash\ HUD=true' "$PROFILE_FILE"; then
  echo "Saving the current Mace profile did not persist its module states."
  cat "$PROFILE_FILE" 2>/dev/null || true
  exit 1
fi
xdotool mousemove --sync --window "$WINDOW" "$PROFILE_LOAD_CLICK_X" "$PROFILE_BUTTON_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke profile loaded id=mace-pvp saved=true enabledCount=10" "$LOG"; then break; fi
  sleep 0.5
done
if ! grep -Fq "DIPX smoke profile loaded id=mace-pvp saved=true enabledCount=10" "$LOG"; then
  echo "The saved Mace profile did not reload from disk."
  tail -n 120 "$LOG"
  exit 1
fi

MODULE_CLICK_X=$(((MODULE_TAB_X + 29) * WINDOW_WIDTH / GUI_WIDTH))
xdotool mousemove --sync --window "$WINDOW" "$MODULE_CLICK_X" "$TAB_CLICK_Y" click 1
for attempt in $(seq 1 20); do
  if grep -Fq "DIPX smoke modules tab selected" "$LOG"; then break; fi
  sleep 0.5
done
echo "Real search, 40-theme selection, and Mace profile load/save/reload interactions passed." \
  | tee -a gui-smoke/smoke-status.txt

sleep 2
if grep -q "DIPX GUI closed" "$LOG"; then
  echo "DIPX GUI closed unexpectedly while idle."
  exit 1
fi
for attempt in $(seq 1 25); do
  if grep -q "DIPX smoke injected close binding event" "$LOG" \
      && grep -q "DIPX GUI closed" "$LOG"; then break; fi
  sleep 1
done
if ! grep -q "DIPX smoke injected close binding event" "$LOG" || ! grep -q "DIPX GUI closed" "$LOG"; then
  echo "DIPX GUI did not close through the registered keybinding lifecycle."
  tail -n 100 "$LOG"
  exit 1
fi
echo "GUI open/idle/close smoke test passed." | tee -a gui-smoke/smoke-status.txt

# The next phase creates a real isolated singleplayer world and compares the
# HUD centreline with the vanilla EnderPearlEntity tick/collision implementation.
for attempt in $(seq 1 150); do
  if grep -q "DIPX pearl world smoke complete scenarios=6" "$LOG"; then break; fi
  if grep -q "DIPX pearl world smoke FAILED" "$LOG" \
      || grep -q "DIPX smoke could not create test world" "$LOG"; then
    echo "Loaded-world pearl integration test failed."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done
if ! grep -q "DIPX pearl world smoke complete scenarios=6" "$LOG"; then
  echo "Timed out waiting for the loaded-world pearl integration test."
  tail -n 180 "$LOG"
  exit 1
fi
for scenario in level diagonal upward downward water-submerged water-edge; do
  if ! grep -Fq "DIPX pearl world smoke PASS scenario=$scenario " "$LOG"; then
    echo "Missing passing pearl world scenario: $scenario"
    tail -n 180 "$LOG"
    exit 1
  fi
done
import -window "$WINDOW" gui-smoke/Pearl-world-smoke.png
echo "Loaded singleplayer world: all six pearl paths matched vanilla ticks and hit the live ClientWorld test wall." \
  | tee -a gui-smoke/smoke-status.txt

# Validate the Mace Landing HUD against controlled collidable floors in the same
# loaded singleplayer world; the one-time GUI screenshot above remains unchanged.
for attempt in $(seq 1 150); do
  if grep -q "DIPX mace landing world smoke complete scenarios=4" "$LOG"; then break; fi
  if grep -q "DIPX mace landing world smoke FAILED" "$LOG"; then
    echo "Loaded-world Mace landing integration test failed."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done
if ! grep -q "DIPX mace landing world smoke complete scenarios=4" "$LOG"; then
  echo "Timed out waiting for the loaded-world Mace landing integration test."
  tail -n 180 "$LOG"
  exit 1
fi
for scenario in one-block four-block twelve-block rising; do
  if ! grep -Fq "DIPX mace landing world smoke PASS scenario=$scenario " "$LOG"; then
    echo "Missing passing Mace landing world scenario: $scenario"
    tail -n 180 "$LOG"
    exit 1
  fi
done
for attempt in $(seq 1 60); do
  if grep -q "DIPX spear range world smoke complete scenarios=6" "$LOG"; then break; fi
  if grep -q "DIPX mace landing world smoke FAILED" "$LOG"; then
    echo "Loaded-world Mace/Spear integration test failed."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done
if ! grep -q "DIPX spear range world smoke complete scenarios=6" "$LOG"; then
  echo "Timed out waiting for all six Spear range world scenarios."
  tail -n 180 "$LOG"
  exit 1
fi
for scenario in too-close min-boundary in-range max-boundary out-of-range creative-range; do
  if ! grep -Fq "DIPX spear range world smoke PASS scenario=$scenario " "$LOG"; then
    echo "Missing passing Spear range world scenario: $scenario"
    tail -n 180 "$LOG"
    exit 1
  fi
done
echo "Loaded singleplayer world: Mace Landing raycast and six vanilla Spear reach classifications passed." \
  | tee -a gui-smoke/smoke-status.txt

for attempt in $(seq 1 60); do
  if grep -q "DIPX web escape world smoke complete scenarios=2" "$LOG"; then break; fi
  if grep -q "DIPX web escape world smoke FAILED" "$LOG"; then
    echo "Loaded-world Web Escape integration test failed."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done
if ! grep -q "DIPX web escape world smoke complete scenarios=2" "$LOG"; then
  echo "Timed out waiting for the loaded-world Web Escape integration test."
  tail -n 180 "$LOG"
  exit 1
fi
for scenario in contact clear; do
  if ! grep -Fq "DIPX web escape world smoke PASS scenario=$scenario " "$LOG"; then
    echo "Missing passing Web Escape world scenario: $scenario"
    tail -n 180 "$LOG"
    exit 1
  fi
done
echo "Loaded singleplayer world: Web Escape cobweb contact detection and cleanup passed." \
  | tee -a gui-smoke/smoke-status.txt

for attempt in $(seq 1 60); do
  if grep -q "DIPX spear charge world smoke complete scenarios=" "$LOG"; then break; fi
  if grep -q "DIPX spear charge world smoke FAILED" "$LOG"; then
    echo "Loaded-world Spear charge component/stage test failed."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done
if ! grep -q "DIPX spear charge world smoke complete scenarios=" "$LOG"; then
  echo "Timed out waiting for the vanilla Spear kinetic-component stage test."
  tail -n 180 "$LOG"
  exit 1
fi
for scenario in vanilla-component engaged tired disengaged ended; do
  if ! grep -Fq "DIPX spear charge world smoke PASS scenario=$scenario " "$LOG"; then
    echo "Missing passing Spear charge scenario: $scenario"
    tail -n 180 "$LOG"
    exit 1
  fi
done
echo "Loaded singleplayer world: vanilla Iron Spear component and Engaged/Tired/Disengaged charge windows passed." \
  | tee -a gui-smoke/smoke-status.txt

for attempt in $(seq 1 60); do
  if grep -q "DIPX spear speed world smoke complete scenarios=6" "$LOG"; then break; fi
  if grep -q "DIPX spear speed world smoke FAILED" "$LOG"; then
    echo "Loaded-world Spear projected-speed integration test failed."
    tail -n 180 "$LOG"
    exit 1
  fi
  sleep 2
done
if ! grep -q "DIPX spear speed world smoke complete scenarios=6" "$LOG"; then
  echo "Timed out waiting for the loaded-world Spear projected-speed integration test."
  tail -n 180 "$LOG"
  exit 1
fi
for scenario in thresholds-met attacker-speed-low relative-speed-low non-closing rotated-look-axis no-target; do
  if ! grep -Fq "DIPX spear speed world smoke PASS scenario=$scenario " "$LOG"; then
    echo "Missing passing Spear projected-speed world scenario: $scenario"
    tail -n 180 "$LOG"
    exit 1
  fi
done
echo "Loaded singleplayer world: crosshair-only Spear speed projections passed six velocity/orientation scenarios." \
  | tee -a gui-smoke/smoke-status.txt
