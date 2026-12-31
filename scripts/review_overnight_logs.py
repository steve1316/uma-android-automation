#!/usr/bin/env python3
"""Review overnight Umamusume automation logs and optionally run a read-only watchdog.

Reports the four checks that matter after an overnight batch:
  1. Rankings & final stats ([CAREER_END] / outcome / leftover SP)
  2. Training quality (trains vs rests/dates, Wit count, SP OCR `sp=N`,
     Nakayama 0% preserves, rainbow-Wit risk swaps, E100-FAIL / ZERO-FAIL / WIT-ELIM,
     Grandmasters Insight Levels)
  3. Races (total, 1st-place wins, losses, retries, agenda/dialog bailouts)
  4. Skills bought (full list, watchlist flags for filler/mismatched skills, OCR errors)
Plus Dailies/presents/TP/exception reliability checks.

Optional `--watch` mode runs a non-intrusive read-only ADB watchdog that checks
device connectivity, running PIDs, and newest log growth every `--interval` seconds.
"""

from __future__ import annotations

import argparse
import collections
import datetime as dt
import re
import subprocess
import sys
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional, Tuple

DEFAULT_ADB_SERIAL = "127.0.0.1:5555"
DEFAULT_REMOTE_DIR = "/storage/self/primary/Pictures/umaauto/logs"
DEFAULT_EXPORT_DIR = Path.home() / "Desktop" / "android export"

FILENAME_TS_RE = re.compile(r"(\d{4}-\d{2}-\d{2})[ _](\d{2})[_:](\d{2})[_:](\d{2})")
CAREER_END_RE = re.compile(r"\[CAREER_END\]\s+(.+)")
BUY_SKILL_RE = re.compile(r'Buying "([^"]+)" for (\d+) pts')
EVOLVE_READY_RE = re.compile(r"Ready to evolve:\s*([^(]+?)\s*\((\d+) SP\)")
RACE_RESULT_RE = re.compile(r"Race result detected - 1st place:\s*(true|false)\.")
RACE_RETRY_RE = re.compile(r"Finished below 1st place\. Checking whether this race can be retried")
SP_GAIN_RE = re.compile(r"\bsp=(\d+)\b")
INSIGHT_ABSORB_RE = re.compile(r"Absorbed the ([A-Z]+) Divine Wisdom on turn (\d+)\.\s*Insight Levels\s*([^.]*)")
OUT_OF_TP_RE = re.compile(r"Out of TP[^.\n]*")
UNHANDLED_DIALOG_RE = re.compile(r"Unhandled dialog:\s*([^\s]+)")
TASK_RESULT_RE = re.compile(r"((?:Success|Error|Stopped|Breakpoint)\s*\(TASK_RESULT_[^)]+\):.*)")
DECISION_HEADER_RE = re.compile(r"^.*=+ Turn (\d+) \(([^)]+)\) Decision Report =+$")
PICK_OR_RUNNER_FAIL_RE = re.compile(r"(?:Pick:|^\s*-\s+[A-Z]+\s+\([^)]+\):)\s*fail=([5-9]|\d{2,})%")
ENERGY_100_RE = re.compile(r"^\s*Energy\s*=\s*100%\s*$")
REST_DONE_RE = re.compile(r"\[ENERGY\]\s+Successfully recovered energy via (?:Summer )?rest\.")
REST_ACTION_RE = re.compile(r"Training selected:\s*([A-Z]+)")

# Known low-ROI filler or distance-mismatched skills to flag for human review.
SKILL_WATCHLIST: Dict[str, str] = {
    "In Body and Mind": "low-ROI filler (backlog: deprioritize)",
    "Gourmand": "stamina recovery — check if unnecessary on Sprint/Mile spark run",
    "Focus": "low eval/SP filler",
    "Disorient": "low eval/SP debuff filler",
}


@dataclass
class RunReport:
    path: Path
    ts: Optional[dt.datetime]
    kind: str = "unknown"
    career_end: Dict[str, str] = field(default_factory=dict)
    task_result: str = ""
    trains: int = 0
    wit_trains: int = 0
    rests: int = 0
    dates: int = 0
    sp_reads: List[int] = field(default_factory=list)
    nakayama_zero_kept: int = 0
    rainbow_wit_swaps: int = 0
    wit_elim_skips: int = 0
    e100_fail_flags: int = 0
    zero_fail_warns: int = 0
    final_insight_levels: str = ""
    insight_absorbs: int = 0
    races_won: int = 0
    races_lost: int = 0
    race_retries: int = 0
    agenda_errors: int = 0
    race_bailouts: int = 0
    bought_skills: List[Tuple[str, int]] = field(default_factory=list)
    evolvable_skills: List[str] = field(default_factory=list)
    skill_ocr_errors: int = 0
    presents_issues: int = 0
    get_title_errors: int = 0
    out_of_tp: str = ""
    unhandled_dialogs: List[str] = field(default_factory=list)
    exceptions: int = 0


def parse_filename_ts(path: Path) -> Optional[dt.datetime]:
    m = FILENAME_TS_RE.search(path.name)
    if not m:
        return None
    date_part, hh, mm, ss = m.groups()
    return dt.datetime.strptime(f"{date_part} {hh}:{mm}:{ss}", "%Y-%m-%d %H:%M:%S")


def pull_logs(serial: str, remote_dir: str, export_dir: Path) -> Path:
    export_dir.mkdir(parents=True, exist_ok=True)
    cmd = ["adb", "-s", serial, "pull", remote_dir, str(export_dir)]
    res = subprocess.run(cmd, capture_output=True, text=True)
    if res.returncode != 0:
        print(f"[WARN] adb pull failed ({res.returncode}): {res.stderr.strip()}", file=sys.stderr)
    return export_dir / "logs"


def parse_log(path: Path) -> RunReport:
    rep = RunReport(path=path, ts=parse_filename_ts(path))
    saw_career = False
    saw_dailies = False
    seen_e100_turns = set()
    cur_turn: Optional[int] = None
    cur_turn_e100 = False

    with path.open("r", encoding="utf-8", errors="replace") as fh:
        for line in fh:
            if "[CAREER_END]" in line:
                m = CAREER_END_RE.search(line)
                if m:
                    for tok in m.group(1).split():
                        if "=" in tok:
                            k, v = tok.split("=", 1)
                            rep.career_end[k] = v
                saw_career = True
            elif "[DAILIES]" in line:
                saw_dailies = True
                if "Could not find Close" in line or 'Closing the "presents"' in line:
                    rep.presents_issues += 1

            tm = DECISION_HEADER_RE.match(line.strip())
            if tm:
                cur_turn = int(tm.group(1))
                cur_turn_e100 = False
                saw_career = True

            if ENERGY_100_RE.match(line):
                cur_turn_e100 = True

            rm = REST_ACTION_RE.search(line)
            if rm:
                rep.trains += 1
                if rm.group(1) == "WIT":
                    rep.wit_trains += 1
                saw_career = True

            if REST_DONE_RE.search(line):
                rep.rests += 1
            if "[RECREATION_DATE] Started a date" in line:
                rep.dates += 1

            if "sp=" in line and ("Training Analysis" in line or "gains=" in line or "score=" in line):
                for spm in SP_GAIN_RE.finditer(line):
                    val = int(spm.group(1))
                    if val > 0:
                        rep.sp_reads.append(val)

            if "Keeping " in line and "failure chance at 0%" in line:
                rep.nakayama_zero_kept += 1
            if "Preferring rainbow WIT" in line:
                rep.rainbow_wit_swaps += 1
            if "wit-by-elimination" in line.lower() or "only WIT passed the failure-chance gate" in line.lower():
                rep.wit_elim_skips += 1
            if cur_turn_e100 and PICK_OR_RUNNER_FAIL_RE.search(line) and cur_turn not in seen_e100_turns:
                seen_e100_turns.add(cur_turn)
                rep.e100_fail_flags += 1
            if "normalizeFailureChances::" in line and "from 0% to" in line:
                rep.zero_fail_warns += 1

            im = INSIGHT_ABSORB_RE.search(line)
            if im:
                rep.insight_absorbs += 1
                levels = im.group(3).strip()
                rep.final_insight_levels = levels.split("->", 1)[-1].strip() if "->" in levels else levels

            rr = RACE_RESULT_RE.search(line)
            if rr:
                if rr.group(1) == "true":
                    rep.races_won += 1
                else:
                    rep.races_lost += 1
                saw_career = True
            if RACE_RETRY_RE.search(line):
                rep.race_retries += 1
            if "loadUserRaceAgenda" in line and "[ERROR]" in line:
                rep.agenda_errors += 1
            if "scheduled_race_available" in line and "bail" in line.lower():
                rep.race_bailouts += 1

            bm = BUY_SKILL_RE.search(line)
            if bm:
                rep.bought_skills.append((bm.group(1), int(bm.group(2))))
            em = EVOLVE_READY_RE.search(line)
            if em:
                rep.evolvable_skills.append(em.group(1).strip())
            if "analyzeSkillListEntry:: Failed to parse skillName" in line:
                rep.skill_ocr_errors += 1

            if "getTitle:: Failed to match" in line:
                rep.get_title_errors += 1
            if "Could not find Close button on Presents" in line:
                rep.presents_issues += 1
            om = OUT_OF_TP_RE.search(line)
            if om:
                rep.out_of_tp = om.group(0).strip()
            um = UNHANDLED_DIALOG_RE.search(line)
            if um:
                rep.unhandled_dialogs.append(um.group(1))
            if "encountered an Exception:" in line:
                rep.exceptions += 1
            tr = TASK_RESULT_RE.search(line)
            if tr:
                rep.task_result = tr.group(1).strip()

    rep.kind = "career" if saw_career else ("dailies" if saw_dailies else "other")
    return rep


def print_report(reports: List[RunReport]) -> None:
    if not reports:
        print("No matching log files found.")
        return

    careers = [r for r in reports if r.kind == "career"]
    print(f"=== Overnight Log Review ({len(reports)} log(s), {len(careers)} career(s)) ===\n")

    for r in reports:
        ts_str = r.ts.strftime("%Y-%m-%d %H:%M:%S") if r.ts else "unknown-time"
        print(f"--- [{r.kind.upper()}] {r.path.name} ({ts_str}) ---")
        if r.career_end:
            ce = r.career_end
            print(
                f"  Rank/Result : {ce.get('result', '?')} | {ce.get('estRank', '?')} ({ce.get('estScore', '?')}) "
                f"| Turn {ce.get('turn', '?')} | Fans {ce.get('fans', '?')} | Leftover SP {ce.get('skillPts', '?')}"
            )
            print(
                f"  Final Stats : SPD {ce.get('spd', '?')} / STA {ce.get('sta', '?')} / PWR {ce.get('pwr', '?')} "
                f"/ GRT {ce.get('grt', '?')} / WIT {ce.get('wit', '?')} (statScore={ce.get('statScore', '?')})"
            )
        elif r.task_result:
            print(f"  Outcome     : {r.task_result}")

        if r.kind == "career":
            sp_summary = (
                f"{len(r.sp_reads)} reads (min={min(r.sp_reads)}, max={max(r.sp_reads)}, avg={sum(r.sp_reads)/len(r.sp_reads):.1f})"
                if r.sp_reads
                else "0 non-zero reads (CHECK SP OCR CROP!)"
            )
            print(
                f"  Training    : trains={r.trains} (wit={r.wit_trains}) | rests={r.rests} | dates={r.dates} "
                f"| witSwaps={r.rainbow_wit_swaps} | nakayama0%={r.nakayama_zero_kept}"
            )
            print(f"  SP OCR      : {sp_summary}")
            print(
                f"  Anomalies   : E100-FAIL={r.e100_fail_flags} | ZERO-FAIL-WARN={r.zero_fail_warns} "
                f"| WIT-ELIM={r.wit_elim_skips}"
            )
            if r.insight_absorbs or r.final_insight_levels:
                print(f"  Grandmasters: absorbs={r.insight_absorbs} | final levels={r.final_insight_levels or '?'}")
            print(
                f"  Races       : {r.races_won}W / {r.races_lost}L (retries={r.race_retries}, "
                f"agendaErr={r.agenda_errors}, bailouts={r.race_bailouts})"
            )
            if r.bought_skills:
                names = [n for n, _ in r.bought_skills]
                spent = sum(p for _, p in r.bought_skills)
                print(f"  Skills ({len(names)}, {spent} SP): {', '.join(names)}")
                flagged = [(n, SKILL_WATCHLIST[n]) for n in names if n in SKILL_WATCHLIST]
                if flagged:
                    for n, why in flagged:
                        print(f"    [WATCHLIST] {n}: {why}")
            else:
                print("  Skills      : none logged (or run stopped early)")
            if r.evolvable_skills:
                print(f"  Evolvable   : {', '.join(sorted(set(r.evolvable_skills)))}")
            if r.skill_ocr_errors:
                print(f"  Skill OCR   : {r.skill_ocr_errors} parse failure(s)")

        issues = []
        if r.presents_issues:
            issues.append(f"presents_issues={r.presents_issues}")
        if r.unhandled_dialogs:
            issues.append(f"unhandled_dialogs={collections.Counter(r.unhandled_dialogs)}")
        if r.exceptions:
            issues.append(f"exceptions={r.exceptions}")
        if r.get_title_errors:
            issues.append(f"getTitle_errors={r.get_title_errors}")
        if r.out_of_tp:
            issues.append(f"TP={r.out_of_tp}")
        if issues:
            print(f"  Health/Flags: {' | '.join(issues)}")
        print()


def adb_shell(serial: str, cmd: str) -> Tuple[int, str]:
    res = subprocess.run(["adb", "-s", serial, "shell", cmd], capture_output=True, text=True)
    return res.returncode, (res.stdout or res.stderr).strip()


def run_watchdog(serial: str, remote_dir: str, interval_sec: int, stall_sec: int, notify: bool) -> int:
    print(f"[WATCHDOG] Read-only monitor on {serial} (interval={interval_sec}s, stall={stall_sec}s). Ctrl+C to stop.")
    last_sig = ""
    last_change = time.time()
    alerted = False

    def alert(msg: str) -> None:
        print(f"[{dt.datetime.now().strftime('%H:%M:%S')}] [ALERT] {msg}", flush=True)
        if notify and sys.platform == "darwin":
            subprocess.run(
                ["osascript", "-e", f'display notification "{msg}" with title "UAA Overnight Watchdog"'],
                capture_output=True,
            )

    while True:
        now_s = dt.datetime.now().strftime("%H:%M:%S")
        rc_uaa, uaa_pid = adb_shell(serial, "pidof com.steve1316.uma_android_automation")
        rc_uma, uma_pid = adb_shell(serial, "pidof com.cygames.umamusume")
        rc_log, latest_log = adb_shell(serial, f"ls -lt '{remote_dir}' 2>/dev/null | sed -n '2p'")
        rc_run, run_stat = adb_shell(serial, "ls -l /storage/self/primary/Pictures/umaauto/analytics/current_run.json 2>/dev/null")

        if rc_uaa != 0 and "device" in (uaa_pid or "").lower():
            alert(f"ADB offline or unreachable: {uaa_pid}")
            time.sleep(interval_sec)
            continue

        sig = f"{latest_log}|{run_stat}"
        if sig != last_sig:
            last_sig = sig
            last_change = time.time()
            alerted = False

        idle = int(time.time() - last_change)
        print(
            f"[{now_s}] UAA={uaa_pid or 'DOWN'} | Uma={uma_pid or 'DOWN'} | idle={idle}s | {latest_log}",
            flush=True,
        )
        if not uma_pid and not alerted:
            alert("Umamusume process is not running.")
            alerted = True
        elif not uaa_pid and not alerted:
            alert("UmaAndroidAutomation process is not running.")
            alerted = True
        elif idle >= stall_sec and not alerted:
            alert(f"No log or analytics file change for {idle}s.")
            alerted = True

        time.sleep(interval_sec)


def main() -> int:
    ap = argparse.ArgumentParser(description="Review overnight Umamusume automation logs or run a read-only ADB watchdog.")
    ap.add_argument("--pull", action="store_true", help="Pull logs from ADB before reviewing.")
    ap.add_argument("--serial", default=DEFAULT_ADB_SERIAL, help=f"ADB serial (default: {DEFAULT_ADB_SERIAL}).")
    ap.add_argument("--remote-dir", default=DEFAULT_REMOTE_DIR, help="Remote logs directory on device.")
    ap.add_argument("--log-dir", type=Path, default=DEFAULT_EXPORT_DIR / "logs", help="Local logs directory.")
    ap.add_argument("--since", help="Only include logs with filename timestamp >= 'YYYY-MM-DD HH:MM'.")
    ap.add_argument("--latest", type=int, default=10, help="Show at most N newest logs when --since is not set.")
    ap.add_argument("--watch", action="store_true", help="Run read-only ADB watchdog loop instead of reviewing logs.")
    ap.add_argument("--interval", type=int, default=60, help="Watchdog poll interval in seconds.")
    ap.add_argument("--stall-sec", type=int, default=600, help="Seconds without log/analytics update before stall alert.")
    ap.add_argument("--notify", action="store_true", help="Send macOS notification on watchdog alerts.")
    args = ap.parse_args()

    if args.watch:
        try:
            return run_watchdog(args.serial, args.remote_dir, args.interval, args.stall_sec, args.notify)
        except KeyboardInterrupt:
            print("\n[WATCHDOG] Stopped.")
            return 0

    log_dir = pull_logs(args.serial, args.remote_dir, DEFAULT_EXPORT_DIR) if args.pull else args.log_dir
    if not log_dir.exists():
        print(f"Log directory not found: {log_dir}", file=sys.stderr)
        return 1

    files = sorted(log_dir.glob("*.txt"), key=lambda p: (parse_filename_ts(p) or dt.datetime.min, p.name))
    if args.since:
        cutoff = dt.datetime.strptime(args.since, "%Y-%m-%d %H:%M")
        files = [p for p in files if (parse_filename_ts(p) or dt.datetime.min) >= cutoff]
    else:
        files = files[-args.latest :]

    reports = [parse_log(p) for p in files]
    print_report(reports)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
