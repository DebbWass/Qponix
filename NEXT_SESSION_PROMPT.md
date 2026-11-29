# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

The Qponix Android app is getting **multi-language support (Hebrew + English)**. The assessment and all user
decisions are in `docs/I18N_ASSESSMENT.md`. **Phase 0 (all UI strings moved to resources, `UiText` in
ViewModels) is complete** and committed locally. Work in the git worktree
`D:\AI_Agents\CuponsSMS\.claude\worktrees\gallant-ramanujan-41f486`
(branch `claude/gallant-ramanujan-41f486`). **Talk to the user in Hebrew.**

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → "Current effort — Multi-language support" (decisions I1–I5, what changed,
   next step), then `docs/I18N_ASSESSMENT.md` (§2.6 content stays original, §2.7 gender, §3.3 month-first
   dates, §5 phased plan).
2. `git status` and `git log --oneline -10` — the last commits should be the assessment docs and phase 0.
3. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug lint`
   Expected: **264/264** tests, `assembleDebug` SUCCESS, lint **0 errors**.
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Phase 0 ✅ — strings in `res/values/strings*.xml` (Hebrew default), `util/UiText`, plurals, `Locale.ROOT` dates.
- Next (ask the user first): **0b** selectable Hebrew gender → **1** English UI → **2** English messages +
  month-first dates.
- Remaining (user's choice): push the branch / open a PR to `main`; device Manual QA in `PROJECT_HANDOFF.md`.

## Rules

- No new hard-coded UI text in Kotlin: `stringResource` in composables, `UiText` from ViewModels/`util/`.
- Coupon content and stored markers (`Coupon.MANUAL_SENDER`, `CORRECTION_PREFIX`, currency) are data — never translate.
- One change at a time: implement → regression tests → `testDebugUnitTest` green → `assembleDebug` →
  lint 0 errors → update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md`, `docs/TESTING.md`,
  `docs/TECH_SPEC.md`, `docs/I18N_ASSESSMENT.md` → local commit.
- Parser changes start with regression tests in `SmsParserRegressionTest` (CLAUDE.md).
- Never skip/disable failing tests. A test asserting the old behavior may be updated — say so.
- Ask the user before important decisions. No push/PR unless asked. No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
