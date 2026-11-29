# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

The **engineering-review remediation** of the Qponix Android app is complete (6/6 stages).
Work in the git worktree `D:\AI_Agents\CuponsSMS\.claude\worktrees\cuponssms-code-review-10b684`
(branch `claude/cuponssms-code-review-10b684`). **Talk to the user in Hebrew.**

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → section "Current effort — Engineering review remediation"
   (stages, approved decisions D1–D18, per-stage history, exact next step).
2. Read `docs/ENGINEERING_REVIEW.md` (the findings + status table at the top).
3. `git status` and `git log --oneline -10` — the last commit should be "Review stage 6: …".
4. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug lint`
   Expected: **251/251** tests, `assembleDebug` SUCCESS, lint **0 errors** (47 warnings).
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Stage 1 (balance, usage history, editing) ✅ complete and committed.
- Stage 2 (backup, restore, privacy) ✅ complete and committed.
- Stage 3 (permissions, notifications, ingestion) ✅ complete and committed.
- Stage 4 (SMS parser accuracy) ✅ complete and committed.
- Stage 5 (home, detail navigation, statistics) ✅ complete and committed.
- Stage 6 (Room schema export, v1/v2 upgrade verification, final docs) ✅ complete and committed.
- **The engineering-review remediation is COMPLETE.** Do not repeat it. Remaining: the device Manual QA
  checklist in `PROJECT_HANDOFF.md`, and — only if the user asks — push the branch / open a PR to `main`.

## Rules

- One stage at a time: implement → regression tests → `testDebugUnitTest` green → `assembleDebug` →
  lint 0 errors → update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md`, `docs/TESTING.md`,
  `docs/TECH_SPEC.md`, and the status table in `docs/ENGINEERING_REVIEW.md` → local commit → next stage.
- Never skip/disable failing tests. A test asserting the old buggy behavior may be updated — say so.
- Ask the user before important decisions. No push/PR unless asked. No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
