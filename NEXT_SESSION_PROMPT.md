# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

The **engineering-review remediation** of the Qponix Android app is complete (6/6 stages) and merged to `main`
(PR #2). The follow-up change **"coupons without an expiry date expire one year after receipt"** is complete and
committed locally. Work in the git worktree
`D:\AI_Agents\CuponsSMS\.claude\worktrees\coupons-no-expiry-date-4bd751`
(branch `claude/coupons-no-expiry-date-4bd751`). **Talk to the user in Hebrew.**

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → section "Current effort — One-year expiry for coupons without a date"
   (decisions D19–D20, what changed, next step), then "Previous effort — Engineering review remediation"
   (decisions D1–D18, per-stage history, device Manual QA checklist).
2. `git status` and `git log --oneline -10` — the last commits should be the one-year expiry change and its docs.
3. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug lint`
   Expected: **258/258** tests, `assembleDebug` SUCCESS, lint **0 errors**.
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Engineering review stages 1–6 ✅ complete, merged to `main`. Do not repeat them.
- One-year expiry for dateless coupons ✅ complete and committed (not pushed). Shared rule in
  `domain/model/ExpiryRules` (`effectiveExpiry`); "expiring soon" / reminders still use explicit dates only.
- Remaining (user's choice): push the branch / open a PR to `main`; device Manual QA in `PROJECT_HANDOFF.md`.

## Rules

- One change at a time: implement → regression tests → `testDebugUnitTest` green → `assembleDebug` →
  lint 0 errors → update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md`, `docs/TESTING.md`,
  `docs/TECH_SPEC.md` → local commit.
- Never skip/disable failing tests. A test asserting the old behavior may be updated — say so.
- Ask the user before important decisions. No push/PR unless asked. No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
