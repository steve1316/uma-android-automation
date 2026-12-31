#!/usr/bin/env python3
"""Pull (optional), select latest, and slice Umamusume automation training logs.

Default output is a compact summary (~100-180 lines instead of 15k-20k lines)
covering run metadata, key training settings, a turn-by-turn Decision Report
table, Grandmasters Wisdom / recreation / energy events, anomalies, and
deduplicated WARN/ERROR lines.
"""

from __future__ import annotations

import argparse
import collections
import re
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Iterable, List, Optional, Tuple

DEFAULT_ADB_SERIAL = "127.0.0.1:5555"
DEFAULT_REMOTE_DIR = "/storage/self/primary/Pictures/umaauto/logs"
DEFAULT_REMOTE_SCREENSHOTS_DIR = "/storage/self/primary/Pictures/umaauto/screenshots"
DEFAULT_EXPORT_DIR = Path.home() / "Desktop" / "android export"

# Matches timestamps inside filenames such as:
#   "log @ 2026-12-30 12_00_52.txt"
#   "Oguri_Cap_2026-12-30 01_48_50.txt"
#   "Vega_log @ 2026-03-06 16_13_03.txt"
#   "2026-12-30 12_00_52_Oguri_Cap.txt"
FILENAME_TS_RE = re.compile(r"(\d{4}-\d{2}-\d{2})[ _](\d{2})[_:](\d{2})[_:](\d{2})")

LOG_LINE_RE = re.compile(r"^(\d+:\d+:\d+\.\d+)\s+\[([A-Z]+)\]\s*(.*)$")
TAG_RE = re.compile(r"^\[([A-Z0-9_]+)\]\s*(.*)$")
DECISION_HEADER_RE = re.compile(
    r"^=+ Turn (\d+) \(([^)]+)\) Decision Report =+$"
)
DECISION_END_RE = re.compile(r"^={20,}$")
RUNNER_UP_RE = re.compile(
    r"^\s*-\s+([A-Z]+)\s+\(([^)]+)\):\s*fail=(\d+)%,\s*gains=\[([^\]]*)\](?:,\s*(.*))?$"
)
PICK_RE = re.compile(r"^\s*Pick:\s*fail=(\d+)%,\s*gains=\[([^\]]*)\]")
TRAINING_SEL_RE = re.compile(r"^Training selected:\s*([A-Z]+)\s*\(source=([^)]+)\)")
INSIGHT_ABSORB_RE = re.compile(
    r"Absorbed the ([A-Z]+) Divine Wisdom on turn (\d+)\.\s*Insight Levels\s*([^.]*)"
)
INSIGHT_HOLD_RE = re.compile(
    r"Divine Wisdom ready \(([A-Z]+),\s*held (\d+) turn\(s\),\s*energy (\d+),\s*levels ([^,]+),\s*slots ([A-Z]+)\):\s*(.+?)\.?$"
)
RECREATION_PROGRESS_RE = re.compile(r"\[RECREATION_DATE\]\s+(Progress:.*|Event progress read.*|The partner list missed.*|Started a date.*|Next outing.*|Recreation date is already completed.*)")
ENERGY_RE = re.compile(r"\[ENERGY\]\s+(.+)")
TOTAL_RUNTIME_RE = re.compile(r"Total runtime of (\S+) and stopped at (\S+)\.")
TASK_RESULT_RE = re.compile(r"((?:Success|Error|Stopped|Breakpoint)\s*\(TASK_RESULT_[^)]+\):.*)")
FINAL_TRAINEE_RE = re.compile(r"\[TRAINEE\]\s+(Name|Stats|Energy|Mood|Fans|Skill Points|Estimated Rank|Positive Statuses|Negative Statuses):\s*(.+)")

POLL_NOISE_PATTERNS = (
    "Checking if the bot is sitting on the Training Event screen.",
    "Bot is not at the Training Event screen.",
    "Checking if the bot is sitting on the Race Preparation screen for a mandatory race.",
    "Bot is not at the Race Preparation screen for a mandatory race.",
    "Checking if the bot is sitting on the Racing screen.",
    "Bot is not at the Racing screen.",
    "Checking if the bot is sitting on the End screen.",
    "Bot is not at the End screen and can keep going.",
    "Beginning check for misc cases...",
    "Did not detect any popups or the Claw Machine on the screen. Moving on...",
    "Did not detect the bot being at the following screens:",
)

TRAINING_SETTING_PREFIXES = (
    "Run Mode:",
    "Campaign Selected:",
    "Profile Selected:",
    "Training Blacklist:",
    "Stat Prioritization:",
    "Event Choice Stat Priority:",
    "Summer Training Stat Priority:",
    "Maximum Failure Chance Allowed:",
    "Enable Riskier Training:",
    "Minimum Energy to Train:",
    "Train Wit Instead of Resting:",
    "Rest Instead of a Lone Low-Value Training:",
    "Minimum Lone Training Main Stat Gain:",
    "Disable Training on Maxed Stat:",
    "Preferred Distance Override:",
    "Enable Rainbow Training Bonus:",
    "Prioritize Near-Max Friendship:",
    "Prioritize Skill Hints:",
    "Weight Score by Training Level:",
    "Must Rest Before Summer:",
    "Train Wit During Finale:",
    "Finish Card Dates Before Career End:",
    "Finish All Recreation Dates:",
    "Dating Schedule:",
    "Friend Card:",
    "Stamina Before Long Goal Races:",
    "Training Analysis Validation:",
    "Enable YOLO Stat Detection:",
    "Read Stat Caps from Screen:",
    "Disable Stat Targets:",
    "Limit Extra Races to Agenda:",
    "CareerComplete Skill Plan:",
)

TRAINING_STREAM_TAGS = {
    "TRAINING",
    "RECREATION_DATE",
    "ENERGY",
    "GRANDMASTERS",
    "MOOD",
    "INJURY",
    "ERROR",
    "WARN",
}


@dataclass
class DecisionBlock:
    turn: int
    date: str
    timestamp: str
    lines: List[str] = field(default_factory=list)
    energy: Optional[int] = None
    mood: str = ""
    neg_statuses: str = ""
    action: str = ""
    action_reason: str = ""
    selected: str = ""
    source: str = ""
    pick_fail: Optional[int] = None
    pick_gains: str = ""
    key_factor: str = ""
    runner_ups: List[Tuple[str, str, int, str]] = field(default_factory=list)


def strip_emoji_prefix(text: str) -> str:
    # Drop leading non-ASCII pictographs/symbols so matching on setting keys is stable.
    i = 0
    while i < len(text) and (ord(text[i]) > 127 or text[i].isspace()):
        i += 1
    return text[i:]


def parse_filename_timestamp(path: Path) -> Tuple[int, str, float]:
    m = FILENAME_TS_RE.search(path.name)
    if m:
        date_part, hh, mm, ss = m.groups()
        return (1, f"{date_part} {hh}:{mm}:{ss}", path.stat().st_mtime)
    return (0, "", path.stat().st_mtime)


def find_log_files(export_dir: Path) -> List[Path]:
    logs_subdir = export_dir / "logs"
    candidates: List[Path] = []
    if logs_subdir.is_dir():
        candidates.extend(logs_subdir.glob("*.txt"))
    if export_dir.is_dir():
        candidates.extend(export_dir.glob("*.txt"))
    # Deduplicate while preserving unique resolved paths.
    seen = set()
    unique: List[Path] = []
    for p in candidates:
        rp = p.resolve()
        if rp not in seen:
            seen.add(rp)
            unique.append(p)
    unique.sort(key=parse_filename_timestamp, reverse=True)
    return unique


def pull_logs(serial: str, remote_dir: str, export_dir: Path) -> None:
    export_dir.mkdir(parents=True, exist_ok=True)
    cmd_connect = ["adb", "connect", serial]
    print(f"$ {' '.join(cmd_connect)}", file=sys.stderr)
    subprocess.run(cmd_connect, check=False)
    cmd_pull = ["adb", "-s", serial, "pull", remote_dir, str(export_dir)]
    print(f"$ {' '.join(cmd_pull)}", file=sys.stderr)
    subprocess.run(cmd_pull, check=True)


def is_poll_noise(text: str) -> bool:
    return any(p in text for p in POLL_NOISE_PATTERNS)


def parse_turn_filter(spec: Optional[str]) -> Optional[Tuple[int, int]]:
    if not spec:
        return None
    if "-" in spec:
        a, b = spec.split("-", 1)
        return (int(a.strip()), int(b.strip()))
    n = int(spec.strip())
    return (n, n)


def in_turn_filter(turn: int, filt: Optional[Tuple[int, int]]) -> bool:
    return filt is None or (filt[0] <= turn <= filt[1])


def parse_decision_block(turn: int, date: str, ts: str, block_lines: List[str]) -> DecisionBlock:
    db = DecisionBlock(turn=turn, date=date, timestamp=ts, lines=block_lines)
    section = ""
    for raw in block_lines:
        s = raw.strip()
        if s.startswith("Energy ="):
            m = re.search(r"(-?\d+)%", s)
            if m:
                db.energy = int(m.group(1))
        elif s.startswith("Mood ="):
            db.mood = s.split("=", 1)[1].strip()
        elif s.startswith("Negative Statuses ="):
            db.neg_statuses = s.split("=", 1)[1].strip()
        elif s.startswith("Action:"):
            db.action = s.split(":", 1)[1].strip()
            section = "action"
        elif section == "action" and s.startswith("Reason:"):
            db.action_reason = s.split(":", 1)[1].strip()
            section = ""
        elif s.startswith("Training selected:"):
            m = TRAINING_SEL_RE.match(s)
            if m:
                db.selected, db.source = m.group(1), m.group(2)
        elif s.startswith("Pick:"):
            m = PICK_RE.match(raw)
            if m:
                db.pick_fail = int(m.group(1))
                db.pick_gains = m.group(2)
        elif s.startswith("Key factor:"):
            db.key_factor = s.split(":", 1)[1].strip()
        else:
            m = RUNNER_UP_RE.match(raw)
            if m:
                db.runner_ups.append((m.group(1), m.group(2), int(m.group(3)), m.group(4)))
    return db


def compact_gains(gains: str) -> str:
    # "SPD:43 STA:0 PWR:12 GUTS:0 WIT:0" -> "SPD:43 PWR:12"
    parts = []
    for tok in gains.split():
        if ":" in tok:
            k, v = tok.split(":", 1)
            if v not in ("0", ""):
                parts.append(f"{k}:{v}")
    return " ".join(parts) if parts else "-"


def compact_date(date: str) -> str:
    return (
        date.replace("JUNIOR ", "J-")
        .replace("CLASSIC ", "C-")
        .replace("SENIOR ", "S-")
        .replace("YEAR ", "")
        .replace("EARLY ", "E ")
        .replace("LATE ", "L ")
        .replace("PRE-DEBUT", "PRE")
        .title()
    )


def analyze_log(path: Path, turn_filter: Optional[Tuple[int, int]], mode: str) -> str:
    lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    total_lines = len(lines)
    poll_lines = 0
    settings_lines: List[str] = []
    in_settings = False
    decisions: List[DecisionBlock] = []
    gm_absorbs: List[Tuple[int, str, str, str]] = []
    gm_holds_discards: List[str] = []
    rec_events: List[str] = []
    energy_events: List[str] = []
    warns: collections.Counter[str] = collections.Counter()
    errors: collections.Counter[str] = collections.Counter()
    error_screenshots: List[str] = []
    task_results: List[str] = []
    runtime_line = ""
    final_trainee: dict[str, str] = {}
    training_stream: List[str] = []
    wit_elim_raw: List[str] = []

    i = 0
    current_turn = 0
    while i < total_lines:
        line = lines[i]
        m = LOG_LINE_RE.match(line)
        ts = m.group(1) if m else ""
        level = m.group(2) if m else ""
        rest = m.group(3) if m else line

        if is_poll_noise(rest):
            poll_lines += 1
            i += 1
            continue

        # Capture Decision Report blocks
        dh = DECISION_HEADER_RE.match(rest.strip())
        if dh:
            turn = int(dh.group(1))
            date = dh.group(2)
            current_turn = turn
            block = [line]
            i += 1
            while i < total_lines:
                block.append(lines[i])
                if DECISION_END_RE.match(lines[i].strip()):
                    i += 1
                    break
                i += 1
            db = parse_decision_block(turn, date, ts, block[1:])
            decisions.append(db)
            if in_turn_filter(turn, turn_filter):
                training_stream.extend(block)
            continue

        # Settings header
        if "[SETTINGS] Current Bot Configuration:" in rest:
            in_settings = True
        elif in_settings:
            if rest.startswith("====") or rest.startswith("----------"):
                pass
            elif strip_emoji_prefix(rest).startswith("Started") or "[INFO]" in rest or rest.strip() == "":
                if settings_lines and (rest.strip() == "" or not strip_emoji_prefix(rest)):
                    in_settings = False
            cleaned = strip_emoji_prefix(rest).strip()
            if any(cleaned.startswith(p) for p in TRAINING_SETTING_PREFIXES):
                settings_lines.append(cleaned)
            elif cleaned.startswith("Card") or "Date" in cleaned and "Chain" in cleaned:
                settings_lines.append(cleaned)
            elif "Finish" in cleaned and "Recreation" in cleaned:
                settings_lines.append(cleaned)
            elif "Friend" in cleaned and ":" in cleaned:
                settings_lines.append(cleaned)
            elif "Wit" in cleaned and "Elimination" in cleaned:
                settings_lines.append(cleaned)
            elif current_turn > 0:
                in_settings = False

        # Warnings / errors (deduped by message body with timestamps removed)
        if level == "WARN" or rest.startswith("[WARN]"):
            msg = TAG_RE.sub(r"\2", rest).strip()
            msg = re.sub(r"\b\d+:\d+:\d+\.\d+\b", "", msg).strip()
            warns[msg] += 1
        elif level == "ERROR" or rest.startswith("[ERROR]"):
            msg = TAG_RE.sub(r"\2", rest).strip()
            msg = re.sub(r"\b\d+:\d+:\d+\.\d+\b", "", msg).strip()
            errors[msg] += 1

        if "[SCREENSHOT] error:" in rest:
            shot_path = rest.split("[SCREENSHOT] error:", 1)[1].strip()
            if shot_path:
                error_screenshots.append(shot_path)

        # Capture Key factor elimination notes from Selection Explanation blocks (outside Decision Report).
        if "Key factor:" in rest and "elimination" in rest.lower():
            wit_elim_raw.append(f"(after T{current_turn}) {rest.strip().removeprefix('Key factor:').strip()}")

        # Specific high-signal events
        am = INSIGHT_ABSORB_RE.search(rest)
        if am:
            gm_absorbs.append((int(am.group(2)), am.group(1), am.group(3).strip(), ts))
        hm = INSIGHT_HOLD_RE.search(rest)
        if hm:
            status = hm.group(6).strip()
            if "holding" in status.lower() or "discard" in status.lower():
                gm_holds_discards.append(
                    f"{ts} T{current_turn}: {hm.group(1)} held={hm.group(2)} E={hm.group(3)}% {hm.group(4)} ({status})"
                )

        if "[RECREATION_DATE]" in rest:
            rm = RECREATION_PROGRESS_RE.search(rest)
            if rm:
                rec_events.append(f"{ts} (after T{current_turn}): {rm.group(1)}")
        if "[ENERGY]" in rest:
            em = ENERGY_RE.search(rest)
            if em:
                tm_turn = re.search(r"\(Turn (\d+)\)", em.group(1))
                label = f"T{tm_turn.group(1)}" if tm_turn else f"after T{current_turn}"
                energy_events.append(f"{ts} ({label}): {em.group(1)}")

        tr = TOTAL_RUNTIME_RE.search(rest)
        if tr:
            runtime_line = f"{tr.group(1)} (stopped at {tr.group(2)})"
        tkr = TASK_RESULT_RE.search(rest)
        if tkr:
            task_results.append(tkr.group(1))
        fm = FINAL_TRAINEE_RE.search(rest)
        if fm:
            final_trainee[fm.group(1)] = fm.group(2)

        # Filtered training stream
        if in_turn_filter(current_turn, turn_filter):
            tm = TAG_RE.match(rest)
            tag = tm.group(1) if tm else ""
            if tag in TRAINING_STREAM_TAGS or level in ("WARN", "ERROR"):
                training_stream.append(line)

        i += 1

    if mode == "decisions":
        out = [f"# Decisions: {path.name}", ""]
        for db in decisions:
            if in_turn_filter(db.turn, turn_filter):
                out.append(f"=== Turn {db.turn} ({db.date}) [{db.timestamp}] ===")
                out.extend(db.lines)
                out.append("")
        return "\n".join(out).rstrip() + "\n"

    if mode == "training":
        out = [
            f"# Training Stream: {path.name}",
            f"# Lines: {total_lines} total, {poll_lines} poll noise dropped ({(poll_lines / total_lines * 100) if total_lines else 0:.1f}%)",
            "",
        ]
        out.extend(training_stream)
        return "\n".join(out).rstrip() + "\n"

    # Default: compact summary
    out: List[str] = []
    out.append(f"# Training Log Summary: {path.name}")
    out.append(f"- Path: `{path}`")
    pct = (poll_lines / total_lines * 100.0) if total_lines else 0.0
    out.append(f"- Lines: **{total_lines:,}** total | Poll noise: **{poll_lines:,}** ({pct:.1f}%)")
    if runtime_line:
        out.append(f"- Runtime: {runtime_line}")
    if decisions:
        out.append(f"- Turns logged: T{decisions[0].turn} ({decisions[0].date}) -> T{decisions[-1].turn} ({decisions[-1].date}) [{len(decisions)} Decision Reports]")
    if task_results:
        out.append(f"- Result: `{task_results[-1]}`")
    if final_trainee:
        summary_bits = []
        for k in ("Name", "Estimated Rank", "Stats", "Skill Points", "Fans", "Mood", "Energy", "Positive Statuses"):
            if k in final_trainee:
                summary_bits.append(f"{k}={final_trainee[k]}")
        if summary_bits:
            out.append("- Final Trainee: " + " | ".join(summary_bits))

    if settings_lines:
        out.append("")
        out.append("## Key Settings")
        for s in settings_lines:
            out.append(f"- {s}")

    # Anomalies & counts
    wit_elim: List[str] = []
    wit_nonwit_high_fail: List[str] = []
    energy100_fail: List[str] = []
    fail0_outlier: List[str] = []
    practice_poor_train: List[str] = []
    action_counts: collections.Counter[str] = collections.Counter()
    train_stat_counts: collections.Counter[str] = collections.Counter()

    out.append("")
    out.append("## Turn-by-Turn Decisions")
    out.append("| Turn | Date | E% | Mood | Action | Pick (fail) | Gains | Flags / Note |")
    out.append("| ---: | --- | ---: | --- | --- | --- | --- | --- |")

    for db in decisions:
        if not in_turn_filter(db.turn, turn_filter):
            continue
        action_counts[db.action or "?"] += 1
        flags: List[str] = []
        non_wit_fails = [f for stat, _, f, _ in db.runner_ups if stat != "WIT"]
        if db.selected == "WIT" and db.pick_fail is not None and db.selected not in [s for s, _, _, _ in db.runner_ups]:
            pass
        if db.selected:
            train_stat_counts[db.selected] += 1

        if "elimination" in db.key_factor.lower():
            flags.append("WIT-ELIM")
            wit_elim.append(f"T{db.turn} ({db.date}) E={db.energy}%: {db.key_factor}")
        if db.selected == "WIT" and non_wit_fails and max(non_wit_fails) >= 10:
            flags.append(f"nonWitMaxFail={max(non_wit_fails)}%")
            wit_nonwit_high_fail.append(
                f"T{db.turn} ({db.date}) E={db.energy}% WIT fail={db.pick_fail}% vs non-WIT fails {non_wit_fails}"
            )
        all_fails = ([db.pick_fail] if db.pick_fail is not None else []) + [f for _, _, f, _ in db.runner_ups]
        if db.energy == 100 and all_fails and max(all_fails) >= 5:
            flags.append("E100-FAIL")
            energy100_fail.append(f"T{db.turn} ({db.date}) E=100% with fails {all_fails}")
        # Only flag non-WIT 0% outliers (WIT genuinely sits at 0% while physical stats are 20%+).
        non_wit_all_fails = [
            (s, f)
            for s, f in ([(db.selected, db.pick_fail)] if db.selected and db.pick_fail is not None else [])
            + [(stat, f) for stat, _, f, _ in db.runner_ups]
            if s != "WIT"
        ]
        if non_wit_all_fails and min(f for _, f in non_wit_all_fails) == 0 and max(f for _, f in non_wit_all_fails) >= 20:
            zero_stats = [s for s, f in non_wit_all_fails if f == 0]
            max_f = max(f for _, f in non_wit_all_fails)
            flags.append(f"ZERO-FAIL({','.join(zero_stats)})")
            fail0_outlier.append(f"T{db.turn} ({db.date}) E={db.energy}% zero={zero_stats} maxNonWitFail={max_f}%")
        if "Practice Poor" in db.neg_statuses and db.action == "TRAIN":
            flags.append("PRACTICE_POOR")
            practice_poor_train.append(f"T{db.turn} ({db.date}) neg={db.neg_statuses}")
        if db.neg_statuses and db.neg_statuses != "[]":
            if "PRACTICE_POOR" not in flags:
                flags.append(f"neg={db.neg_statuses}")

        pick_str = f"{db.selected} ({db.pick_fail}%)" if db.selected else "-"
        if db.source and db.source != "ANALYSIS":
            pick_str += f" [{db.source}]"
        gains_str = compact_gains(db.pick_gains) if db.pick_gains else "-"
        out.append(
            f"| {db.turn} | {compact_date(db.date)} | {db.energy if db.energy is not None else '?'} | {db.mood or '-'} | {db.action or '-'} | {pick_str} | {gains_str} | {', '.join(flags) or '-'} |"
        )

    out.append("")
    out.append("## Training Breakdown")
    out.append(f"- Actions: {dict(action_counts.most_common())}")
    out.append(f"- Training picks: {dict(train_stat_counts.most_common())}")

    out.append("")
    out.append("## Optimization & Anomaly Signals")
    all_wit_elim = wit_elim or wit_elim_raw
    out.append(f"- WIT-by-elimination (key factor): **{len(all_wit_elim)}**")
    for x in all_wit_elim[:12]:
        out.append(f"  - {x}")
    out.append(f"- WIT picked with non-WIT fail >=10%: **{len(wit_nonwit_high_fail)}**")
    for x in wit_nonwit_high_fail[:12]:
        out.append(f"  - {x}")
    out.append(f"- E=100% paired with fail >=5%: **{len(energy100_fail)}**")
    for x in energy100_fail:
        out.append(f"  - {x}")
    out.append(f"- Zero-fail outlier (0% next to >=20%): **{len(fail0_outlier)}**")
    for x in fail0_outlier:
        out.append(f"  - {x}")
    if practice_poor_train:
        out.append(f"- Practice Poor on TRAIN turn: **{len(practice_poor_train)}** ({', '.join(x.split()[0] for x in practice_poor_train[:20])}{' ...' if len(practice_poor_train) > 20 else ''})")
    else:
        out.append("- Practice Poor on TRAIN turn: **0**")

    out.append("")
    out.append("## Grandmasters Wisdom")
    color_counts = collections.Counter(c for _, c, _, _ in gm_absorbs)
    out.append(f"- Absorbed counts: B={color_counts['BLUE']} / R={color_counts['RED']} / Y={color_counts['YELLOW']} (total {len(gm_absorbs)})")
    for turn, color, levels, ts in gm_absorbs:
        out.append(f"  - T{turn} ({ts}): {color} | {levels}")
    if gm_holds_discards:
        # Deduplicate repeated consecutive polling lines for same turn/color/held/energy
        dedup_holds = list(dict.fromkeys(re.sub(r"^\d+:\d+:\d+\.\d+\s+", "", h) for h in gm_holds_discards))
        out.append(f"- Holds / Discards ({len(dedup_holds)} unique):")
        for h in dedup_holds[:20]:
            out.append(f"  - {h}")

    out.append("")
    out.append("## Recreation Dates & Energy Recovery")
    for e in rec_events:
        out.append(f"- [REC] {e}")
    for e in energy_events:
        out.append(f"- [ENG] {e}")
    if not rec_events and not energy_events:
        out.append("- (none)")

    out.append("")
    out.append(f"## Warnings ({sum(warns.values())} total, {len(warns)} unique) & Errors ({sum(errors.values())} total, {len(errors)} unique)")
    for msg, cnt in warns.most_common(12):
        out.append(f"- WARN x{cnt}: {msg[:180]}")
    for msg, cnt in errors.most_common(15):
        out.append(f"- ERROR x{cnt}: {msg[:180]}")
    if error_screenshots:
        out.append(f"- Error screenshots saved: {len(error_screenshots)}")
        for shot in error_screenshots[:25]:
            out.append(f"  - `{shot}`")
        if len(error_screenshots) > 25:
            out.append(f"  - ... (+{len(error_screenshots) - 25} more)")

    return "\n".join(out) + "\n"


def main(argv: Optional[Iterable[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Pull and slice Umamusume training logs.")
    parser.add_argument("--pull", action="store_true", help="Pull logs from ADB before analyzing.")
    parser.add_argument("--pull-screenshots", action="store_true", help="Pull all screenshots (debug + error) from ADB.")
    parser.add_argument("--pull-errors", action="store_true", help="Pull only persistent error PNG screenshots from ADB.")
    parser.add_argument("--adb-serial", default=DEFAULT_ADB_SERIAL, help=f"ADB serial (default: {DEFAULT_ADB_SERIAL}).")
    parser.add_argument("--remote-dir", default=DEFAULT_REMOTE_DIR, help=f"Android logs path (default: {DEFAULT_REMOTE_DIR}).")
    parser.add_argument("--export-dir", type=Path, default=DEFAULT_EXPORT_DIR, help=f"Local export dir (default: {DEFAULT_EXPORT_DIR}).")
    parser.add_argument("--file", type=Path, help="Analyze a specific log file instead of auto-selecting latest.")
    parser.add_argument("--list", action="store_true", help="List recent log files sorted by embedded timestamp.")
    parser.add_argument("--limit", type=int, default=10, help="Number of files to show with --list.")
    parser.add_argument("--decisions", action="store_true", help="Print full Decision Report blocks only.")
    parser.add_argument("--training", action="store_true", help="Print filtered training log stream (no polling spam).")
    parser.add_argument("--turns", help="Filter turns, e.g. '50-77' or '63'.")
    args = parser.parse_args(argv)

    if args.pull:
        pull_logs(args.adb_serial, args.remote_dir, args.export_dir)
    if args.pull_screenshots:
        pull_logs(args.adb_serial, DEFAULT_REMOTE_SCREENSHOTS_DIR, args.export_dir)
    elif args.pull_errors:
        pull_logs(args.adb_serial, f"{DEFAULT_REMOTE_SCREENSHOTS_DIR}/error", args.export_dir / "screenshots")

    if args.list:
        files = find_log_files(args.export_dir)
        for p in files[: args.limit]:
            has_ts, ts_str, _ = parse_filename_timestamp(p)
            label = ts_str if has_ts else "mtime-only"
            print(f"{label:19s}  {p.stat().st_size:9d}  {p.name}")
        return 0

    if args.file:
        target = args.file
    else:
        files = find_log_files(args.export_dir)
        if not files:
            print(f"No .txt logs found under {args.export_dir}", file=sys.stderr)
            return 1
        target = files[0]

    if not target.is_file():
        print(f"Log file not found: {target}", file=sys.stderr)
        return 1

    mode = "decisions" if args.decisions else ("training" if args.training else "summary")
    print(analyze_log(target, parse_turn_filter(args.turns), mode), end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
