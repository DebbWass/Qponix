# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

Continue the **engineering-review remediation** of the Qponix Android app.
Work in the git worktree `D:\AI_Agents\CuponsSMS\.claude\worktrees\cuponssms-code-review-10b684`
(branch `claude/cuponssms-code-review-10b684`). **Talk to the user in Hebrew.**

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → section "Current effort — Engineering review remediation"
   (stages, approved decisions D1–D15, per-stage history, exact next step).
2. Read `docs/ENGINEERING_REVIEW.md` (the findings + status table at the top).
3. `git status` and `git log --oneline -10` — the last commit should be "Review stage 4: …".
4. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug lint`
   Expected: **233/233** tests, `assembleDebug` SUCCESS, lint **0 errors** (47 warnings).
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Stage 1 (balance, usage history, editing) ✅ complete and committed.
- Stage 2 (backup, restore, privacy) ✅ complete and committed.
- Stage 3 (permissions, notifications, ingestion) ✅ complete and committed.
- Stage 4 (SMS parser accuracy) ✅ complete and committed.
- **Next: Stage 5 — home, detail navigation & statistics.** First ask the user (Hebrew) to approve the Stage 5
  decisions listed under "Exact next step" in `PROJECT_HANDOFF.md`. Then implement.
- Remaining after that: Stage 6 (Room schema export + upgrade verification + final docs).

## Rules

- One stage at a time: implement → regression tests → `testDebugUnitTest` green → `assembleDebug` →
  lint 0 errors → update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md`, `docs/TESTING.md`,
  `docs/TECH_SPEC.md`, and the status table in `docs/ENGINEERING_REVIEW.md` → local commit → next stage.
- Never skip/disable failing tests. A test asserting the old buggy behavior may be updated — say so.
- Ask the user before important decisions. No push/PR unless asked. No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
