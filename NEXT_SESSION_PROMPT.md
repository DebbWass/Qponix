# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

The Qponix Android app is getting **multi-language support (Hebrew + English)**. The assessment and all user
decisions are in `docs/I18N_ASSESSMENT.md`. **Phase 0 (all UI strings moved to resources, `UiText` in
ViewModels), Phase 0b (selectable Hebrew addressing male/female/neutral) and Phase 1 (English UI + in-app
language picker) and Phase 2 (English messages + month-first dates) are complete** and committed locally. Work in the git worktree
`D:\AI_Agents\CuponsSMS\.claude\worktrees\gallant-ramanujan-41f486`
(branch `claude/gallant-ramanujan-41f486`). **Talk to the user in Hebrew.**

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → "Current effort — Multi-language support" (decisions I1–I5, what changed,
   next step), then `docs/I18N_ASSESSMENT.md` (§2.6 content stays original, §2.7 gender, §3.3 month-first
   dates, §5 phased plan).
2. `git status` and `git log --oneline -10` — the last commits should be the assessment docs and phase 0.
3. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug lint`
   Expected: **315/315** tests, `assembleDebug` SUCCESS, lint **0 errors**.
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Phase 0 ✅ — strings in `res/values/strings*.xml` (Hebrew default), `util/UiText`, plurals, `Locale.ROOT` dates.
- Phase 0b ✅ — `util/Gendered.kt` (ICU `select`, `appStringResource`), Settings "פנייה בממשק", default neutral.
- Phase 1 ✅ — `values-en`, `util/AppLanguage` (AppCompat per-app locales), Settings language chips, direction from
  `R.bool.ui_is_rtl`, `ContentDirection` for message content, localized notifications.
- Phase 2 ✅ — `SmsParser.resolveExpiry` ladder + `DateHints` (per-sender memory, English default), textual
  dates, English labels/blocklist; Detail "Use this date" card; Settings English-date order.
- Next (user's choice): push / PR; device QA on Android 8–12; follow-ups listed in I18N_ASSESSMENT Phase 2.
- Remaining (user's choice): push the branch / open a PR to `main`; device Manual QA in `PROJECT_HANDOFF.md`.

## Rules

- No new hard-coded UI text in Kotlin: `appStringResource` in composables (never raw `stringResource`), `UiText`
  from ViewModels/`util/`. Strings that address the user use `{gender, select, male {…} female {…} other {…}}`.
- Coupon content and stored markers (`Coupon.MANUAL_SENDER`, `CORRECTION_PREFIX`, currency) are data — never translate.
- Every new string needs a `values-en` entry too (`EnglishUiTest` fails otherwise). Content texts use `ContentDirection`.
- One change at a time: implement → regression tests → `testDebugUnitTest` green → `assembleDebug` →
  lint 0 errors → update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md`, `docs/TESTING.md`,
  `docs/TECH_SPEC.md`, `docs/I18N_ASSESSMENT.md` → local commit.
- Parser changes start with regression tests in `SmsParserRegressionTest` (CLAUDE.md).
- Never skip/disable failing tests. A test asserting the old behavior may be updated — say so.
- Ask the user before important decisions. No push/PR unless asked. No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
