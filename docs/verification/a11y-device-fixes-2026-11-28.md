# Accessibility device failures, 2026-11-28 (partial)

Device: U8BBB20806201256 (Huawei AGS2-W09, Android 8.0.0, API 26, 320 dpi, density 2.0).
Status: partial. A and B were run on the device; C was run and diagnosed but is not
fixed. Regression runs: see the section at the end.

## A. LargeFontUiTest.noControlIsClippedAtFontScaleTwoOn320x640

Before (XML `scratchpad/a11y/xml/A-LargeFont-before.xml`): FAIL
`list: a control is clipped horizontally: 'null' 620 x 112`. The extended FAB
label ("Import from photos") was wider than the 608 px root at 200% font scale.

Change: `SourceListScreen.kt` caps the FAB at `FAB_MAX_WIDTH = 240.dp`
(`Modifier.widthIn(max = FAB_MAX_WIDTH)`), so the label wraps. Diagnostic runs
showed no clipped controls and no overflowing text on the list route afterwards.

After (device, class run alone): FAIL
`ListDetail(sourceId=...1f): text overflows its layout: 'Verifying…'`.

Diagnosis (measured on the tablet; temporary diagnostic test, removed from the
tree; its logcat `A11yDiag` output is kept at `scratchpad/diag-A.log`, source at
`scratchpad/A11yDiagTmpTest.kt.txt`).

Mechanism, verified in the bytecode of `androidx.compose.ui.text.TextLayoutResult`
in ui-text-android 1.13.0: `getDidOverflowWidth()` returns
`size.width < multiParagraph.width`. For a text whose layout width is its max
constraint, that is true whenever the laid-out width is narrower than the
constraint.

- A single-line text with default overflow (`Clip`, unlimited lines) gets
  `mpW = cMaxW`, so it is flagged whenever it is narrower than its constraint.
  Measured: 'Verifying…' `cMaxW=640 size=267x84 lines=1 maxLineRight=267
  hasVisualOverflow=true`; the logged text is the full string. It is fully drawn
  (right edge 267 equals its width, bounds 187..454 x 469..553 inside the
  640 x 1280 root).
- Multi-line texts (`lines>1`) get `mpW = size.width` and are not flagged.
- Single-line texts with `maxLines=1` and `Ellipsis` are not flagged.

Verdict: no text is truncated or clipped. The assertion flags fully visible
single-line text, so it is a false positive. The test is left UNCHANGED (owner
decision: the assertion, or the per-control rule, needs changing). No product
change was made; every single-line text would have to fill its constraint, or the
titles would have to use `Ellipsis` (which truncates).

Radio rows `viewer_content_kind_YES/NO/NOT_SURE` (ListDetail, detail pane) sit at
`positionInRoot` y = 4170 to 4362 in a 640 x 1280 root, inside the viewer's
`verticalScroll` column. They are off-screen, not clipped; no product change.

## B. ScreenSemanticsTest.everyScreenPassesAccessibilityChecks

Run 1 (before the touch-target fix): 263 findings, 258 `clipped-text` and 5
`touch-target`. The 5 were the OCR panel buttons "Correct", "Reject span",
"Accept text", "Reject" and "Run again" on `viewer-ocr-ready @ DEFAULT`, each
80 px high (40 dp).

Product fix (commit `33ac1fd`): `minimumInteractiveComponentSize()` reserves
the 48 dp touch area outside the content, but `AccessibilityRule` measures the
actionable node's own size (`max(node.size, touchBoundsInRoot)`), which stayed
40 dp. The Open*Button wrappers now use `heightIn(min = 48.dp)` on the
clickable node, the same pattern as the other 48 dp targets, and the OCR
panel's redundant per-call modifiers are removed.

Run 2 (after the fix, class run alone): `touch-target` findings 0 (was 5).
`clipped-text` 258, unchanged.

Classification of the 258 clipped-text findings (temporary logging in
`AccessibilityRule.findClippedText`, reverted; logcat tag `A11yDiagB`, 260 logged
layouts for 258 findings): every layout is `lines=1`, `ovf=Clip`,
`maxLines=unlimited`, `didOverflowWidth=true`, `didOverflowHeight=false`. None
is a height overflow or a `maxLines` truncation. This is the same false positive
as section A: a fully visible single-line text narrower than its constraint. A
single-line layout cannot be truncated horizontally (it would wrap), so these
texts are not cut off by their own layout. Not checked: whether a scrolling or
clipping ancestor cuts them off (the rule does not measure parent clipping).

Verdict: the touch-target product defect is fixed. The test still FAILS on the
258 clipped-text false positives. They are measured leftovers. The test is left
UNCHANGED (owner decision: `hasVisualOverflow` should not count width overflow
for single-line `Clip` text, or the rule should check the parent clip).

## C. EdgeToEdgeUiTest.contentClearsSystemBarsWithLargeInsets

Before: FAIL `the title is under the status bar`.

Diagnosis (temporary logging, reverted):
- Injected via `ViewCompat.dispatchApplyWindowInsets(decorView, insets)`
  with `systemBars = (0, 300, 0, 300)` px. The compat accessor reads back
  `top = 300`.
- The title's `boundsInRoot` after `waitForIdle()` is `top = 41.5 dp` (83 px).
  The test requires `>= 150 dp` (300 px / density 2.0). The title is at the
  real 24 dp (48 px) status bar plus TopAppBar padding, so Compose did not
  receive the injected insets.
- Hypothesis 2, tested: the API 26 compat builder does not populate the
  platform `systemWindowInsets`, which Compose reads on API < 30. Adding
  `.setSystemWindowInsets(0, 300, 0, 300)` to the same builder changed nothing
  (title still 41.5 dp). Hypothesis 2 is rejected.
- `MainActivity` calls `enableEdgeToEdge()`. `SourceListScreen` uses a
  `Scaffold` whose `topBar` is a `TopAppBar` (default `statusBars` insets), so
  the product is built to honour the status bar. No product defect was found in
  the code path.

Verdict: NOT FIXED. The product honours the real system insets, and the
injection does not reach Compose on this device. The cause is not yet known
(it is not the compat builder's platform insets). Next step for the owner: either
inject the insets through a path Compose observes on API 26, or assert the
padding on a `setContent` harness that supplies insets directly. The test is
left UNCHANGED. The second assertion (import clears the navigation bar) was not
reached.

## Regression runs

Gate `./gradlew detekt lint :app:test assembleDebug :app:compileDebugAndroidTestKotlin`
after commit `33ac1fd`: BUILD SUCCESSFUL (4m 27s).

Each class run alone on the tablet (`connectedDebugAndroidTest -Pandroid...class=<fqcn>`):

| Class | Result |
| --- | --- |
| org.openlife.app.ui.LargeFontUiTest | 2 tests, 1 failure: noControlIsClippedAtFontScaleTwoOn320x640 (section A, test unchanged) |
| org.openlife.app.a11y.ScreenSemanticsTest | 2 tests, 1 failure: clipped-text 258 false positives, 0 touch-target (section B) |
| org.openlife.app.ui.EdgeToEdgeUiTest | 1 test, 1 failure (section C) |
| org.openlife.app.ui.AccessibilitySemanticsTest | 12 tests, 0 failures |
| org.openlife.app.ui.facts.FactsScreenTest | 2 tests, 0 failures |
| org.openlife.app.ui.facts.FactsFlowTest | 13 tests, 0 failures |
| org.openlife.app.ui.AdaptiveLayoutTest | 5 tests, 0 failures |
| org.openlife.app.ui.IntakeAndListFlowTest | 19 tests, 0 failures |

`settings put global stay_on_while_plugged_in` was reset to 0 after the runs.

## Device-verification gaps

- B: run 2 has `clipped-text` 258 (false positives, section B). Not green.
- C: injection does not reach Compose on API 26 (section C). Not green.
- Regression classes: run on the device (see the table); the failures listed there
  are the open items for A, B and C.
