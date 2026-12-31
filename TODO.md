# TODO

Three **Now** fixes from `docs/training-log-analysis-2026-12-30.md` are implemented and verified (`yarn tsc --noEmit` + targeted Gradle unit tests passed — see `docs/handoffs/2026-12-30-training-log-analysis.md`). Display scale is intentionally ignored per user direction.

## Now
- [ ] `[agent]` Clean up training logs: demote polling boilerplate (`~37%` of log lines) to `TRACE`/`DEBUG`, promote `[TRAINING]`/`[RECREATION_DATE]`/`[ENERGY]` to `[INFO]`, drop double tags (`[INFO] [INFO]`), trim inactive scenario settings from header, add Career/training-only view.
- [ ] `[agent]` Harden energy/fail-rate OCR checks: cross-validate `GUTS` (and `WIT`) in `normalizeFailureChances` (`01_48_50` T75 left `GUTS fail=0%` next to `39–41%`); investigate `E=100%` paired with `6–11%` fail rates (`T62` Summer / `T19`).
- [ ] `[agent]` Audit skill buying & end-of-run reliability: `analyzeSkillListEntry:: Failed to parse skillName` (up to 8x/run in `01_04_01`/`01_48_50`), `loadUserRaceAgenda` (`schedule_race` dialog + `date.update()` fail), `getTitle` OCR errors, and `01_48_50` post-career `event_home` loop (`Career Setup did not finish`).

## Next
- [ ] `[human]` Review profile settings in `2026-12-28 new GM Oguri`: confirm whether `Wit` should be #1 in `Stat Prioritization` and whether `Digital` agenda is intended for Oguri Cap.

## Waiting
- (none)

## Backlog
- [ ] `[agent]` Skill priority tiers for buying skills: not every skill has equal ROI — deprioritize/skip low-ROI filler (e.g., `In Body and Mind`) and distance/purpose-mismatched golds (e.g., `Gourmand` during Sprint/Mile spark-farming runs).
- [ ] `[agent]` Add user-selectable override for Grandmasters `"Those Who Ran Before"` event (currently auto-picks highest Insight Level, ties `blue > red > yellow`, not listed in `scenarios.json` / Event Selection UI).
- [ ] `[agent]` Grandmasters Divine Wisdom color balancing (avoid `B5/R1/Y4`, `B4/R1/Y5`, `B5/R1/Y2` runs; aim closer to `4/4/4` or `3/4/3`). Lower priority / stretch goal.
- [ ] `[agent]` Verify whether `Practice Poor` should trigger Infirmary on non-Summer turns before training (`00_10_31` T27, T43).
- [ ] `[agent]` Discord notifications via webhook: support standard Discord webhook URL (instead of requiring bot token + user ID), keeping the existing bot token + user ID mode as an option to avoid regressions.

## Done / Archived
- [x] `[agent]` Prefix saved log filenames with date (`YYYY-MM-DD HH_mm_ss_<Trainee>.txt` or `YYYY-MM-DD HH_mm_ss_log.txt`) (2026-12-31) — switched `Trainee.kt` from `logFileNamePrefix` to `logFileNameSuffix`, defaulted `logFileNamePrefix = ""` / `logFileNameSuffix = "log"` in `Game.kt`, mirrored suffix handling in `LogStreamServer.kt` `/logs/download`, and updated `src/lib/eventLogParser.ts` to parse the date-first format (with legacy fallback).
- [x] `[agent]` Fix T64 Wit rainbow over rest / elimination (`numRainbow > 0`, 30% fail ceiling), T62 `normalizeFailureChances` 4-stat agreement guard, WIT `mainStatThresholds` `15 -> 25` (KMP + TS + synced JS), Grandmasters `describeWisdomColour` tie/hidden-panel logging, and `analyzeSkillListEntry` direct-OCR fallback + raw title logging (2026-12-30).
- [x] `[agent]` Fix Wit-by-elimination at low energy + Grandmasters Final `bIsFinaleSeason` bug (2026-12-30) — added `Training.restsOverWitByElimination()` and switched `restsOverLoneTraining` from `bIsFinaleSeason` to `campaign.checkFinals() || lastTrainingTurn`.
- [x] `[agent]` Add "Finish Card Dates Before Career End" setting/policy (`enableFinishAllRecreationDates`, default `true`) + fix `Choose Recreation Partner` dialog scroll-list corners (`IconDialogScrollListTopLeft`/`BottomRight`) (2026-12-30). Confirmed `00_10_31` duplicate `3/4 → 4/4` is Grandmasters Three Goddesses' legitimate 5th outing (`From Goddesses to Students` at T55 + `From Students to You` at T73), not an OCR bug.
- [x] `[agent]` Fix Oguri Cap Junior 3k-fan goal race timing (2026-12-30) — `Racing.checkRacingRequirements` reads `turnsRemainingBeforeGoal`, and `requirementForcesRacing` defers fan goals >3 turns out and waits inside the 2–3 turn window for an upcoming G1 (e.g. T23 Asahi Hai Futurity Stakes / T24 Hopeful Stakes).
- [x] `[agent]` Baseline `2026-12-28` + fresh `2026-12-29/30` Grandmasters log analysis (2026-12-30) — `docs/training-log-analysis-2026-12-30.md`.
