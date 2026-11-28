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

Finding, classed as a test false positive, not a product defect. The test asserts
`!TextLayoutResult.didOverflowWidth`. In Compose 1.13.0 this is true whenever a
single-line text is narrower than its max-width constraint. Measured on the
device, for every flagged node:
- `multiParagraph.width` equals the constraint (`cMaxW`), e.g. 'Verifying…'
  `mpW=640.0 cMaxW=640`, while the text's laid-out `size` is 267 px.
- The right edge of the text's last line equals the laid-out size
  (`maxLineRight=267.0`), so no text runs past its box.
The same pattern flags 'Yes', 'Details', 'Settings', 'Version' and about 20 other
texts that are fully visible. Texts that fill their constraint (the Facts route)
report false. The assertion cannot pass for ordinary text without changing layout
of every text, so the test was left unchanged.

Open item, not resolved: the three viewer `viewer_content_kind_*` rows on the
ListDetail route report `boundsInRoot` of 0,0,0,0 with size 512 x 96, so the
clickable-control check would fail on them. Not investigated further.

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
