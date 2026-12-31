#!/usr/bin/env python3
"""Ensure Uma Android Automation (UAA) is running on the emulator via ADB.

Handles permissions, launching UAA, tapping Start, accepting the Android
MediaProjection prompt, foregrounding Umamusume, tapping the floating overlay
button when needed, and verifying live ``[UAA]`` logcat activity.

If UAA is already actively running (MediaProjectionService foreground AND
recent ``[UAA]`` bot-loop logcat lines), this script leaves the live career
undisturbed and exits 0.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from typing import Any

DEFAULT_SERIAL = "127.0.0.1:5555"
UAA_PKG = "com.steve1316.uma_android_automation"
UAA_ACTIVITY = f"{UAA_PKG}/.MainActivity"
UAA_A11Y_SERVICE = (
    f"{UAA_PKG}/com.steve1316.automation_library.utils.MyAccessibilityService"
)
GAME_PKG = "com.cygames.umamusume"
GAME_ACTIVITY = f"{GAME_PKG}/jp.co.cygames.umamusume_activity.UmamusumeActivity"

SCENARIO_BUTTON_LABELS = (
    "Grandmasters",
    "URA Finale",
    "Unity Cup",
    "Trackblazer",
    "Grand Live",
    "Start",
)

_BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
_FRAME_RE = re.compile(r"\b(?:mFrame|frame)=\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
_PID_RE = re.compile(r"app=ProcessRecord\{[0-9a-fA-F]+\s+(\d+):")
_UAA_TAG_RE = re.compile(r"\[UAA\]([A-Za-z0-9_]+)")
_FOCUSED_RE = re.compile(r"mCurrentFocus=Window\{[^}]+\s+([^\s}]+)\}")

# Tags emitted during one-time app/module setup rather than an active bot loop.
_NON_LOOP_TAGS = {"StartModule"}


def parse_bounds_center(bounds: str) -> tuple[int, int] | None:
    """Parse ``[x1,y1][x2,y2]`` into its integer center ``(x, y)``."""
    if not bounds:
        return None
    match = _BOUNDS_RE.search(bounds)
    if not match:
        return None
    x1, y1, x2, y2 = (int(group) for group in match.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return ((x1 + x2) // 2, (y1 + y2) // 2)


def parse_service_state(dumpsys_services: str) -> dict[str, Any]:
    """Parse ``dumpsys activity services <UAA_PKG>`` into service flags and PID."""
    media_projection_running = False
    bot_service_present = False
    accessibility_present = False
    pid: int | None = None

    blocks = re.split(r"(?=\*\s+ServiceRecord\{)", dumpsys_services)
    for block in blocks:
        if "ServiceRecord{" not in block:
            continue
        if "MediaProjectionService" in block:
            if "isForeground=true" in block:
                media_projection_running = True
            if pid is None:
                m = _PID_RE.search(block)
                if m:
                    pid = int(m.group(1))
        elif "BotService" in block:
            bot_service_present = True
            if pid is None:
                m = _PID_RE.search(block)
                if m:
                    pid = int(m.group(1))
        elif "MyAccessibilityService" in block:
            accessibility_present = True
            if pid is None:
                m = _PID_RE.search(block)
                if m:
                    pid = int(m.group(1))

    return {
        "media_projection_running": media_projection_running,
        "bot_service_present": bot_service_present,
        "accessibility_present": accessibility_present,
        "pid": pid,
    }


def parse_touchable_overlay_center(dumpsys_windows: str) -> tuple[int, int] | None:
    """Return center ``(x, y)`` of UAA's touchable ``APPLICATION_OVERLAY`` window.

    Skips helper overlays that set ``NOT_TOUCHABLE`` in their window flags.
    """
    blocks = re.split(r"(?=\bWindow #\d+\s+Window\{)", dumpsys_windows)
    for block in blocks:
        if UAA_PKG not in block:
            continue
        if "ty=APPLICATION_OVERLAY" not in block:
            continue
        flags_match = re.search(r"\bfl=([^\n]+)", block)
        if flags_match and "NOT_TOUCHABLE" in flags_match.group(1):
            continue
        frame_match = _FRAME_RE.search(block)
        if not frame_match:
            continue
        x1, y1, x2, y2 = (int(group) for group in frame_match.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        return ((x1 + x2) // 2, (y1 + y2) // 2)
    return None


def _parse_xml_root(xml_str: str) -> ET.Element | None:
    if not xml_str:
        return None
    start = xml_str.find("<hierarchy")
    if start == -1:
        start = xml_str.find("<")
    if start == -1:
        return None
    try:
        return ET.fromstring(xml_str[start:])
    except ET.ParseError:
        return None


def _node_label(node: ET.Element) -> str:
    text = (node.attrib.get("text") or "").strip()
    if text:
        return text
    return (node.attrib.get("content-desc") or "").strip()


def _is_clickable_or_descendant_of_clickable(
    node: ET.Element, parent_map: dict[ET.Element, ET.Element]
) -> bool:
    cur: ET.Element | None = node
    depth = 0
    while cur is not None and depth < 3:
        if cur.attrib.get("clickable") == "true":
            return True
        cur = parent_map.get(cur)
        depth += 1
    return False


def find_uaa_start_button(xml_str: str) -> tuple[int, int, str] | None:
    """Locate the Home Start button in a ``uiautomator dump`` XML string.

    Prefers the ``SelectButton`` left half matching one of
    ``SCENARIO_BUTTON_LABELS``. Falls back to a clickable ``"Dailies"`` button
    while avoiding the HomeHero Career/Dailies mode toggle pill.
    """
    root = _parse_xml_root(xml_str)
    if root is None:
        return None

    parent_map = {child: parent for parent in root.iter() for child in parent}
    scenario_lookup = {label.lower(): label for label in SCENARIO_BUTTON_LABELS}
    dailies_candidates: list[tuple[int, int, str, int, int, bool]] = []

    for node in root.iter("node"):
        label = _node_label(node)
        if not label:
            continue
        low = label.lower()
        center = parse_bounds_center(node.attrib.get("bounds", ""))
        if center is None:
            continue

        if low in scenario_lookup:
            # Prefer nodes inside a clickable button container.
            if _is_clickable_or_descendant_of_clickable(node, parent_map):
                return (center[0], center[1], scenario_lookup[low])

        if low == "dailies":
            bounds_match = _BOUNDS_RE.search(node.attrib.get("bounds", ""))
            width = 0
            height = 0
            if bounds_match:
                x1, y1, x2, y2 = (int(g) for g in bounds_match.groups())
                width = x2 - x1
                height = y2 - y1
            sibling_has_career = False
            parent = parent_map.get(node)
            grandparent = parent_map.get(parent) if parent is not None else None
            # Only widen to grandparent when it is not the root FrameLayout/hierarchy.
            gp_is_root = grandparent is None or grandparent is root or parent_map.get(grandparent) is root
            scope = parent if gp_is_root else grandparent
            if scope is not None:
                for peer in scope.iter("node"):
                    if peer is not node and _node_label(peer).lower() == "career":
                        sibling_has_career = True
                        break
            clickable = _is_clickable_or_descendant_of_clickable(node, parent_map)
            dailies_candidates.append(
                (center[0], center[1], "Dailies", width, height, clickable and not sibling_has_career)
            )

    # Secondary pass for scenario label even if clickable is set on a distant wrapper.
    for node in root.iter("node"):
        label = _node_label(node)
        low = label.lower()
        if low in scenario_lookup:
            center = parse_bounds_center(node.attrib.get("bounds", ""))
            if center is not None:
                return (center[0], center[1], scenario_lookup[low])

    # Fallback: Dailies start button (exclude the Career/Dailies toggle pill).
    preferred_dailies = [c for c in dailies_candidates if c[5]]
    if preferred_dailies:
        # Pick the rightmost/widest candidate (start button sits right/below).
        best = max(preferred_dailies, key=lambda c: (c[3] * c[4], c[0], c[1]))
        return (best[0], best[1], best[2])

    return None


def find_media_projection_action(xml_str: str) -> tuple[str, int, int] | None:
    """Inspect ``uiautomator`` XML for the Android MediaProjection prompt.

    Returns ``("select_entire_screen", x, y)``, ``("select_spinner", x, y)``,
    or ``("accept", x, y)``.
    """
    root = _parse_xml_root(xml_str)
    if root is None:
        return None

    spinner_target: tuple[int, int] | None = None
    accept_target: tuple[int, int] | None = None
    button1_target: tuple[int, int] | None = None

    for node in root.iter("node"):
        center = parse_bounds_center(node.attrib.get("bounds", ""))
        if center is None:
            continue
        text = (node.attrib.get("text") or "").strip()
        low = text.lower()
        res_id = (node.attrib.get("resource-id") or "").strip()

        if "entire screen" in low:
            return ("select_entire_screen", center[0], center[1])

        if "a single app" in low and spinner_target is None:
            spinner_target = center

        if res_id == "android:id/button1":
            button1_target = center

        if low in {"start now", "allow", "start recording"}:
            accept_target = center

    if spinner_target is not None:
        return ("select_spinner", spinner_target[0], spinner_target[1])
    if accept_target is not None:
        return ("accept", accept_target[0], accept_target[1])
    if button1_target is not None:
        return ("accept", button1_target[0], button1_target[1])
    return None


def merge_accessibility_service(
    current: str | None, service: str = UAA_A11Y_SERVICE
) -> str:
    """Idempotently append ``service`` to Android's colon-separated setting."""
    raw = (current or "").strip()
    if not raw or raw.lower() == "null":
        return service
    parts = [part.strip() for part in raw.split(":") if part.strip()]
    if service not in parts:
        parts.append(service)
    return ":".join(parts)


def has_recent_uaa_logcat(logcat_output: str) -> bool:
    """Return True if logcat shows active ``[UAA]`` bot-loop tags."""
    if not logcat_output:
        return False
    for line in logcat_output.splitlines():
        match = _UAA_TAG_RE.search(line)
        if match and match.group(1) not in _NON_LOOP_TAGS:
            return True
    return False


def parse_focused_window(dumpsys_window: str) -> str | None:
    """Extract the most recent ``mCurrentFocus`` component from ``dumpsys window``."""
    matches = _FOCUSED_RE.findall(dumpsys_window)
    for component in reversed(matches):
        if component != "null":
            return component
    return None


def _run_cmd(cmd: list[str], timeout: float = 15.0) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        cmd,
        capture_output=True,
        text=True,
        timeout=timeout,
        check=False,
    )


def _adb(serial: str, *args: str, timeout: float = 15.0) -> subprocess.CompletedProcess[str]:
    return _run_cmd(["adb", "-s", serial, *args], timeout=timeout)


def _ensure_device(serial: str) -> None:
    devices = _run_cmd(["adb", "devices"], timeout=10.0).stdout
    if re.search(rf"^{re.escape(serial)}\s+device\b", devices, re.MULTILINE):
        return
    if ":" in serial:
        _run_cmd(["adb", "connect", serial], timeout=10.0)
        devices = _run_cmd(["adb", "devices"], timeout=10.0).stdout
        if re.search(rf"^{re.escape(serial)}\s+device\b", devices, re.MULTILINE):
            return
    raise RuntimeError(f"ADB device {serial} is not connected or not ready.")


def _dump_ui_xml(serial: str) -> str:
    remote_path = "/sdcard/uaa_resume_dump.xml"
    _adb(serial, "shell", "uiautomator", "dump", remote_path, timeout=10.0)
    res = _adb(serial, "shell", "cat", remote_path, timeout=10.0)
    return res.stdout


def _tap(serial: str, x: int, y: int) -> None:
    _adb(serial, "shell", "input", "tap", str(x), str(y), timeout=10.0)


def _get_focused_app(serial: str) -> str | None:
    res = _adb(serial, "shell", "dumpsys", "window", timeout=10.0)
    return parse_focused_window(res.stdout)


def _get_service_state(serial: str) -> dict[str, Any]:
    res = _adb(serial, "shell", "dumpsys", "activity", "services", UAA_PKG, timeout=10.0)
    return parse_service_state(res.stdout)


def _get_overlay_center(serial: str) -> tuple[int, int] | None:
    res = _adb(serial, "shell", "dumpsys", "window", "windows", timeout=10.0)
    return parse_touchable_overlay_center(res.stdout)


def _check_logcat_active(serial: str, tail_lines: int = 80) -> bool:
    res = _adb(serial, "logcat", "-d", "-v", "time", "-t", str(tail_lines), timeout=10.0)
    return has_recent_uaa_logcat(res.stdout)


def _wait_for_new_uaa_activity(serial: str, wait_seconds: float) -> bool:
    marker_res = _adb(serial, "logcat", "-d", "-v", "time", "-t", "1", timeout=10.0)
    baseline_lines = set(marker_res.stdout.splitlines())
    deadline = time.monotonic() + wait_seconds
    while time.monotonic() < deadline:
        res = _adb(serial, "logcat", "-d", "-v", "time", "-t", "40", timeout=10.0)
        new_lines = [line for line in res.stdout.splitlines() if line not in baseline_lines]
        if has_recent_uaa_logcat("\n".join(new_lines)):
            return True
        time.sleep(1.0)
    return False


def _ensure_permissions(serial: str) -> None:
    current = _adb(
        serial, "shell", "settings", "get", "secure", "enabled_accessibility_services"
    ).stdout.strip()
    merged = merge_accessibility_service(current)
    if merged != current:
        _adb(
            serial,
            "shell",
            "settings",
            "put",
            "secure",
            "enabled_accessibility_services",
            merged,
        )
    _adb(serial, "shell", "settings", "put", "secure", "accessibility_enabled", "1")
    _adb(serial, "shell", "appops", "set", UAA_PKG, "SYSTEM_ALERT_WINDOW", "allow")


def _build_status(serial: str) -> dict[str, Any]:
    services = _get_service_state(serial)
    overlay_center = _get_overlay_center(serial)
    focused_app = _get_focused_app(serial)
    bot_active = _check_logcat_active(serial)
    return {
        "serial": serial,
        **services,
        "overlay_center": list(overlay_center) if overlay_center else None,
        "focused_app": focused_app,
        "bot_active_in_logcat": bot_active,
    }


def resume_uaa(
    serial: str, timeout: float = 25.0, no_overlay_tap: bool = False
) -> int:
    _ensure_device(serial)
    status = _build_status(serial)

    if status["media_projection_running"] and status["bot_active_in_logcat"]:
        print("UAA is already actively running; leaving the live run undisturbed.")
        return 0

    _ensure_permissions(serial)
    services = _get_service_state(serial)

    if not services["media_projection_running"]:
        print(f"Launching UAA ({UAA_ACTIVITY}) on {serial}...")
        _adb(serial, "shell", "am", "start", "-n", UAA_ACTIVITY, timeout=10.0)

        start_deadline = time.monotonic() + min(12.0, timeout)
        tapped_start = False
        while time.monotonic() < start_deadline:
            xml = _dump_ui_xml(serial)
            btn = find_uaa_start_button(xml)
            if btn is not None:
                x, y, label = btn
                print(f"Tapping UAA start button '{label}' at ({x}, {y}).")
                _tap(serial, x, y)
                tapped_start = True
                break
            time.sleep(1.0)
        if not tapped_start:
            print("ERROR: Could not locate UAA Start button in UI hierarchy.", file=sys.stderr)
            return 1

        mp_deadline = time.monotonic() + min(12.0, timeout)
        accepted_mp = False
        while time.monotonic() < mp_deadline:
            xml = _dump_ui_xml(serial)
            action = find_media_projection_action(xml)
            if action is not None:
                kind, x, y = action
                print(f"MediaProjection prompt action '{kind}' at ({x}, {y}).")
                _tap(serial, x, y)
                if kind == "accept":
                    accepted_mp = True
                    break
            time.sleep(0.8)

        if not accepted_mp:
            services = _get_service_state(serial)
            if not services["media_projection_running"]:
                print(
                    "ERROR: Could not accept Android MediaProjection prompt.",
                    file=sys.stderr,
                )
                return 1

        fg_deadline = time.monotonic() + 8.0
        while time.monotonic() < fg_deadline:
            services = _get_service_state(serial)
            if services["media_projection_running"]:
                break
            time.sleep(0.5)
        if not services["media_projection_running"]:
            print(
                "ERROR: MediaProjectionService did not enter foreground state.",
                file=sys.stderr,
            )
            return 1

    # Wait briefly for the game to come to the foreground; otherwise launch it.
    game_deadline = time.monotonic() + 4.0
    focused = _get_focused_app(serial)
    while time.monotonic() < game_deadline:
        if focused and GAME_PKG in focused:
            break
        time.sleep(0.5)
        focused = _get_focused_app(serial)

    if not focused or GAME_PKG not in focused:
        print(f"Foregrounding Umamusume ({GAME_ACTIVITY})...")
        _adb(serial, "shell", "am", "start", "-n", GAME_ACTIVITY, timeout=10.0)
        time.sleep(1.5)

    # Confirm whether bot loop is already active before tapping the overlay button.
    if _wait_for_new_uaa_activity(serial, 3.0):
        print("UAA bot loop is active.")
        return 0

    if no_overlay_tap:
        print("MediaProjectionService is running (--no-overlay-tap specified).")
        return 0

    overlay_center = _get_overlay_center(serial)
    if overlay_center is None:
        print(
            "ERROR: Could not locate touchable UAA floating overlay button.",
            file=sys.stderr,
        )
        return 1

    ox, oy = overlay_center
    print(f"Tapping UAA floating overlay button at ({ox}, {oy})...")
    _tap(serial, ox, oy)

    if _wait_for_new_uaa_activity(serial, 10.0):
        print("UAA resumed and [UAA] logcat activity confirmed.")
        return 0

    final_status = _build_status(serial)
    print(
        f"ERROR: No [UAA] bot-loop activity detected after overlay tap. Status: {json.dumps(final_status)}",
        file=sys.stderr,
    )
    return 1


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Start or resume Uma Android Automation on an Android device/emulator via ADB."
    )
    parser.add_argument(
        "--serial",
        default=DEFAULT_SERIAL,
        help=f"ADB device serial (default: {DEFAULT_SERIAL}).",
    )
    parser.add_argument(
        "--status",
        action="store_true",
        help="Print current UAA service/overlay/logcat status as JSON and exit (0 if running, 1 otherwise).",
    )
    parser.add_argument(
        "--timeout",
        type=float,
        default=25.0,
        help="Timeout in seconds for UI prompts (default: 25).",
    )
    parser.add_argument(
        "--no-overlay-tap",
        action="store_true",
        help="Do not tap the floating overlay button after ensuring MediaProjection is running.",
    )
    args = parser.parse_args(argv)

    try:
        if args.status:
            _ensure_device(args.serial)
            status = _build_status(args.serial)
            print(json.dumps(status, indent=2))
            running = bool(
                status["media_projection_running"] and status["bot_active_in_logcat"]
            )
            return 0 if running else 1
        return resume_uaa(
            serial=args.serial,
            timeout=args.timeout,
            no_overlay_tap=args.no_overlay_tap,
        )
    except Exception as exc:  # noqa: BLE001
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
