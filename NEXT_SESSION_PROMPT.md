# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

The **engineering-review remediation** of the Qponix Android app is complete (6/6 stages) and merged to `main`
(PR #2). Two follow-ups are complete on this branch, open as PR #3 to `main`: **coupons without an expiry date
expire one year after receipt**, and **duplicate coupons + "WhatsApp - <sender>"**. Work in the git worktree
`D:\AI_Agents\CuponsSMS\.claude\worktrees\coupons-no-expiry-date-4bd751`
(branch `claude/coupons-no-expiry-date-4bd751`). **Talk to the user in Hebrew.**

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → "Current effort — Duplicate coupons + WhatsApp sender name" (D21–D24),
   "Earlier in this branch — One-year expiry" (D19–D20), then "Previous effort — Engineering review remediation"
   (decisions D1–D18, per-stage history, device Manual QA checklist).
2. `git status` and `git log --oneline -10` — the last commits should be the dedup / WhatsApp-sender change and its docs.
3. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug lint`
   Expected: **268/268** tests, `assembleDebug` SUCCESS, lint **0 errors**.
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Engineering review stages 1–6 ✅ complete, merged to `main`. Do not repeat them.
- One-year expiry for dateless coupons ✅ (`domain/model/ExpiryRules.effectiveExpiry`).
- Duplicates ✅: same code + same expiry, or a personal code within 30 days = same coupon
  (`domain/model/DuplicateRules`), one-time soft-delete cleanup on start, WhatsApp sender "WhatsApp - <name>".
- Remaining: user review/merge of PR #3; device Manual QA in `PROJECT_HANDOFF.md`.
- Multi-language support: assessment only, in `docs/I18N_ASSESSMENT.md` on branch `claude/gallant-ramanujan-41f486`
  (separate session; recommended first step: move UI strings to Hebrew `strings.xml`). Not started.

## Rules

- One change at a time: implement → regression tests → `testDebugUnitTest` green → `assembleDebug` →
  lint 0 errors → update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md`, `docs/TESTING.md`,
  `docs/TECH_SPEC.md` → local commit.
- Never skip/disable failing tests. A test asserting the old behavior may be updated — say so.
- Ask the user before important decisions. No push/PR unless asked. No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
