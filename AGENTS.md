# Repository Agent Instructions

## Local-Only Git (Overrides Global Push Rule)
- **NEVER run `git push`** in this repository. Keep all commits local on the active branch (`origin` and `upstream` push URLs are disabled and `.git/hooks/pre-push` blocks pushes).
- Never ask the user to push or switch GitHub accounts.
- `docs/` is gitignored and stays local.

## Deploy & Resume UAA via ADB
- **NEVER ask the user to manually tap Start, accept the Android MediaProjection prompt, or tap the floating overlay button.**
- After installing an APK (`adb install -r`) or whenever UAA needs to be started or resumed, run:
  ```bash
  python3 scripts/adb_resume_uaa.py
  ```
  It targets `127.0.0.1:5555` by default, safely leaves an already-active career undisturbed, enables accessibility/overlay permissions if needed, taps Start, accepts Android's MediaProjection prompt, foregrounds Umamusume, taps the floating overlay button if needed, and verifies `[UAA]` logcat activity.
- Use `python3 scripts/adb_resume_uaa.py --status` for a quick read-only JSON check.

## Key Workflows
- **Build & deploy:** See `docs/local-build-and-deploy.md`.
- **Training log inspection:** See `docs/training-log-inspection.md` and use `python3 scripts/slice_training_log.py` rather than dumping raw logs.
