# Accessibility device failures, 2026-11-28

Device: U8BBB20806201256 (Huawei AGS2-W09, Android 8.0.0, API 26, 1200x1920 px,
density 2.0, 320 dpi). Each class below ran alone with
`./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<fqcn>`.

## 1. Shared clipped-text rule (ruling 1)

`ClippedText.kt` replaces `didOverflowWidth`/`hasVisualOverflow`. In ui-text 1.13.0
`didOverflowWidth` is true for any single-line text narrower than its constraint,
so fully visible text was flagged (measured: 195 findings in ScreenSemanticsTest
when that check is put back, every sampled one with `heightOverflow=false`,
`ellipsized=false`, `clippedByParent=false`).

Rule now: `isTruncated()` = `didOverflowHeight || any line ellipsized || widest line > size.width + 0.5`;
`isClippedByParent()` = node bounds in root narrower or shorter than its size, not under a scrolling ancestor.
Shared by `AccessibilityRule` and `LargeFontUiTest`.

Fixture `ClippedTextRuleTest` (final tree, tablet): 9 tests, 0 failures.
- Must flag: a (ellipsis, maxLines=1), b (unwrapped, wider than 80 dp box), c (maxLines=2 cut), d (clipped by 80x20 dp box).
- Must not flag: n1 "Verifying…", n2 centred short text, n3 partly scrolled lazy item, n4 trailing spaces in a wide box.
- Probe n5 (logged, not asserted): "Verifying…" plus 40 spaces in an 80 dp box is flagged. Trailing spaces widen the measured line. This is a rule defect on fully visible text; OPEN, owner decision.

Mutations:
- m1 (helper back to `hasVisualOverflow`/`didOverflowWidth`): n1 and n2 fail, with `widthOverflow=true` on fully visible text.
- m2 (drop the `isLineEllipsized` clause): the fixture stays green. Case a is caught by `didOverflowHeight=true`, so the ellipsis clause is not exercised by the fixture. Recorded as observed; the mutation was reverted, not forced.

## 2. Edge-to-edge insets (ruling 2)

- `contentClearsSystemBarsWithLargeInsets` has `@SdkSuppress(minSdkVersion = R)` with a one-line reason. Below API 30 the AndroidX core library animates injected insets, so they reach Compose only after an animator. On API 26 it does not run.
- New `contentClearsTheRealSystemBars` uses the window's real insets. Measured on the tablet: status bar inset 24.0 dp, navigation bar top 926.0 dp, title top 41.5 dp, import action 554.5 to 602.5 dp. PASS.
- Product mutation m3 (`TopAppBar(windowInsets = WindowInsets(0))` in `SourceListScreen.kt` `ListTopBar`): FAIL, `the title (top 17.5.dp) is under the status bar (inset 24.0.dp)`. Reverted.
- Weakness: the list is empty on this device, so the bottom check measures the centred empty-state button, not the FAB. The navigation-bar claim is not tested on the FAB.

## 3. LargeFontUiTest (2 tests, 0 failures)

- Off-screen controls (empty `boundsInRoot`, measured at y 4170 to 4362 px in the list detail and y 2011 to 2150 px in settings, below the 1280 px root) are skipped by the horizontal check and logged (tag `LargeFontOffscreen`). They are not clipped.
- Earlier FAB fix (`SourceListScreen.kt`, `FAB_MAX_WIDTH = 240.dp`) stands.

## 4. P3-05 facts clipped-text findings (24)

Under the new rule, ScreenSemanticsTest passes on the tablet (2 tests, 0 failures).
The 24 findings of `01180c1` (15 at FONT_2X, 9 at FONT_2X_LARGEST_DISPLAY) are not real
clipping: they are the same width false positive as section 1. Confirmed by the
diagnostic run that put the width check back (195 findings, all fully visible).
Limit: the fixture covers the four clip modes above; no other clip mechanism was
measured.

## 5. Regression and gate

Gate `./gradlew detekt lint :app:test assembleDebug :app:compileDebugAndroidTestKotlin`:
BUILD SUCCESSFUL in 2m 24s (final tree, foreground).

| Class | Tests | Failures | Notes |
| --- | --- | --- | --- |
| a11y.ClippedTextRuleTest | 9 | 0 | fixture, this stage |
| ui.LargeFontUiTest | 2 | 0 | this stage |
| a11y.ScreenSemanticsTest | 2 | 0 | this stage |
| ui.EdgeToEdgeUiTest | 1 | 0 | suppressed test absent on API 26; this stage |
| ui.AccessibilitySemanticsTest | 12 | 0 | this stage |
| ui.facts.FactsScreenTest | 2 | 0 | this stage |
| ui.facts.FactsFlowTest | 13 | 0 | this stage |
| ui.AdaptiveLayoutTest | 5 | 0 | this stage |

`IntakeAndListFlowTest` (19 tests) was not re-run in this stage.

Tablet setting `global stay_on_while_plugged_in` was set to 3 during runs and reset to 0.

## Device-verification gaps

- `contentClearsSystemBarsWithLargeInsets` cannot run on API 26; it needs API 30+ (CI leg or a later device).
- Bottom navigation-bar inset is verified only on the empty-state button, not on the FAB.
- Probe n5 (trailing spaces in a narrow box) is an open rule defect, not fixed.
- The product layout had no remaining findings to fix in this stage, so no product change was made beyond the FAB cap from the earlier stage.
