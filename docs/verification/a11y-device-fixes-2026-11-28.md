# Accessibility device failures, 2026-11-28 (partial)

Device: U8BBB20806201256 (Huawei AGS2-W09, Android 8.0.0, API 26, 320 dpi).
Status: partial. Only class A was run on the device. B and C are not done.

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
tree; its logcat `A11yDiag` output is kept at
`scratchpad/diag-A.log`, source at `scratchpad/A11yDiagTmpTest.kt.txt`).

Mechanism, verified in the bytecode of `androidx.compose.ui.text.TextLayoutResult`
in ui-text-android 1.13.0: `getDidOverflowWidth()` returns
`size.width < multiParagraph.width`. For a text whose layout width is its max
constraint, that is true whenever the laid-out width is narrower than the
constraint.

Which texts are flagged, from the logged values (`mpW` = `multiParagraph.width`):
- A single-line text with default overflow (`Clip`, unlimited lines) gets
  `mpW = cMaxW`, so it is flagged whenever it is narrower than its constraint.
  Measured: 'Verifying…' `cMaxW=640 size=267x84 lines=1 maxLineRight=267
  hasVisualOverflow=true`, and the logged text is the full string 'Verifying…'.
  It is fully drawn (right edge 267 equals its width, bounds 187..454 x 469..553
  inside the 640 x 1280 root).
- Multi-line texts (`lines>1`) get `mpW = size.width` and are not flagged.
- Single-line texts with `maxLines=1` and `Ellipsis` are not flagged.
- Other fully visible, single-line `Clip` texts flagged on the same run: 'Extracted
  text', 'Details', 'Yes', 'No', 'Not sure' (ListDetail); 'Search', 'Words in your
  items', 'Settings', 'Vault', 'Verify all items', 'Reset vault', 'About', 'This
  build', 'Version', '0.0.0-test' (Search, Settings, About routes).

Why the list route passes: it is not made of many single-line texts. Its texts
are 'Imported 1 Jan 1970 01:00' (3 lines), 'Import from photos' (2 lines after the
FAB cap) and the 'OpenLife' title (`maxLines=1`, `Ellipsis`, not flagged). It has
no single-line `Clip` text, so the assertion passes there by chance of wrapping.

Verdict: no text is truncated or clipped (no `maxLines` limit, one line, full
string laid out within its width). The assertion flags fully visible text, so it
is a false positive for single-line text. Test left UNCHANGED, owner decision. To
pass it, every single-line text would have to fill its constraint, or the titles
would have to use `Ellipsis` (which truncates). Neither is a product fix, so
neither was made.

Radio rows `viewer_content_kind_YES/NO/NOT_SURE` (ListDetail, detail pane): size
512 x 96 and `positionInRoot` y = 4170, 4266 and 4362 in a 640 x 1280 root. They
sit about three screen heights below the top, inside the viewer's
`verticalScroll` column (`ViewerScreen.kt:258`, `DetailsSection`). `boundsInRoot`
is Rect.Zero because the node is wholly outside the scroll viewport (the
'Details' text reports zero bounds the same way). This is off-screen, not
product clipping, so no product change was made. The LargeFont walk does not
scroll to off-screen nodes (`ScreenSemanticsTest.unreachableActions` does). The
test is left UNCHANGED; the owner decides whether it should scroll.

## B. ScreenSemanticsTest.everyScreenPassesAccessibilityChecks

Not run after changes. Partial product change, uncommitted:
`app/src/main/java/org/openlife/app/ui/brand/Buttons.kt` adds
`minimumInteractiveComponentSize()` to the Open*Button wrappers to fix the
40 dp touch-target findings on the viewer OCR panel. Device result pending.

## C. EdgeToEdgeUiTest.contentClearsSystemBarsWithLargeInsets

Not started. Failure before: `the title is under the status bar`.

## Regression runs

Not run. Gate `./gradlew detekt lint :app:test assembleDebug :app:compileDebugAndroidTestKotlin` not run.

## Device-verification gaps

- B and C device runs: not performed in this session.
- Regression classes (AccessibilitySemanticsTest, FactsScreenTest, FactsFlowTest,
  AdaptiveLayoutTest): not performed.
