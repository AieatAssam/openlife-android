# Device verification: whole instrumented suites on main, run B, 2026-11-28

Commit under test: `6bb8758c9f0ebf498958ca7571982e64bf3093a1`
(`Merge pull request #46 from AieatAssam/verify/ocr-eval-tablet`), the tip of `origin/main` at the start of this sweep.
Worktree branch `plan/review-sweep-2026-11-28`, created from `origin/main`. No production or test code was changed.
No emulator was used. Nothing was pushed. No step `status` was changed.

This run supersedes the per-class figures of `device-main-2026-11-28.md` (commit `9859ba6`) for the same classes.
It does not replace its harness notes.

## Device

- Model: Huawei AGS2-W09, Android 8.0.0, `ro.build.version.sdk=26`, adb serial `U8BBB20806201256`.
- Fingerprint: `HUAWEI/AGS2-W09EEA/HWAGS2:8.0.0/HUAWEIAGS2-W09/317(OCEC431):user/release-keys`.
- The screen was kept awake with `stay_on_while_plugged_in 3`, `KEYCODE_WAKEUP` and `wm dismiss-keyguard` before each
  run. It was set back to `0` after the runs. No lock credentials were changed. Only `org.openlife` and
  `org.openlife.test` were installed or removed by Gradle.

## Commands

- Build: `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :vault:assembleDebugAndroidTest`, `BUILD SUCCESSFUL in 1m 14s`.
- Vault, whole module: `./gradlew :vault:connectedDebugAndroidTest --continue`, `BUILD SUCCESSFUL in 5m 23s`.
- App, whole module, one invocation with no class or package argument: `./gradlew :app:connectedDebugAndroidTest --continue`,
  `BUILD FAILED in 7m 39s` (the 7 failures below; the Gradle state is not the result, the XML is).
- XML copied to `scratchpad/device-logs/2026-11-28-sweep/vault/` and `scratchpad/device-logs/2026-11-28-sweep/app/`
  (one file per module, `TEST-AGS2-W09 - 8.0.0.xml`). Logs: `scratchpad/device-logs/2026-11-28-sweep/{build,vault,app}.log`.
- Counts were taken from the XML with a stdlib python3 script (`scratchpad/parse_junit.py`, `scratchpad/table_md.py`).

## Totals

| Module | Tests | Failures | Errors | Skipped | Notes |
| --- | --- | --- | --- | --- | --- |
| `:vault` | 196 | 4 | 0 | 0 | All 4 are opt-in measurement classes (known, see below). |
| `:app` | 169 | 7 | 0 | 0 | All 7 are on the known list. `SecureWindowUiTest` has 0 testcases on API 26 (see below). |

Earlier record (`9859ba6`): vault 195 tests / 4 failures; app 149 tests / 7 failures. The increase in app tests is
the Facts UI and Facts search classes merged since then.

## Failing tests

Every failure is on the known list from `device-main-2026-11-28.md`. No new failure appeared, so no class was re-run
under step 2 of the procedure. The assertion message is the first line only.

| Module | Test | Assertion message (first line) | Known? |
| --- | --- | --- | --- |
| vault | `facts.eval.FactsImageEval.measureBothEnginesOverTheFactsImages` | empty failure element (opt-in not set) | known, opt-in |
| vault | `ocr.OcrEngineMeasurementTest.measureEnginesOnSyntheticFixtures` | empty failure element (opt-in not set) | known, opt-in |
| vault | `ocr.eval.OcrEvaluationTest.evaluateRegisteredEnginesOverTheFixtureSet` | empty failure element (opt-in not set) | known, opt-in |
| vault | `repository.RecoveryTimingTest.recoveryTimeWithFiftySources` | empty failure element (opt-in not set) | known, opt-in |
| app | `a11y.ScreenSemanticsTest.everyScreenPassesAccessibilityChecks` | `AssertionError: accessibility failures:` (details in the XML body, not copied) | known |
| app | `ui.EdgeToEdgeUiTest.contentClearsSystemBarsWithLargeInsets` | `AssertionError: the title is under the status bar` | known |
| app | `ui.LargeFontUiTest.noControlIsClippedAtFontScaleTwoOn320x640` | `AssertionError: list: a control is clipped horizontally: 'null' 620 x 112 Rect.fromLTRB(0.0, 1136.0, 608.0, 1248.0)` | known |
| app | `ui.brand.BrandScreenshotInstrumentedTest.listDetailExpandedMatchesGolden` | `AssumptionViolatedException: no committed list-detail goldens for render profile api26-AGS2-W09EEA-320dpi` | known (no goldens) |
| app | `ui.brand.BrandScreenshotInstrumentedTest.deleteDialogMatchesGolden` | `AssumptionViolatedException: no committed delete-dialog goldens for render profile api26-AGS2-W09EEA-320dpi` | known (no goldens) |
| app | `ui.brand.BrandScreenshotInstrumentedTest.listViewerFirstRunMatchGoldensLightAndDark` | `AssumptionViolatedException: no committed goldens for render profile api26-AGS2-W09EEA-320dpi` | known (no goldens) |
| app | `lock.AppLockFlowTest.deviceCredentialUnlockBelowApi30KeepsThePendingShare` | `AssumptionViolatedException: skipped: sets a device PIN; pass -e allowDevicePinChange true to opt in (emulators only)` | known (opt-in, by design) |

The AppLock and BrandScreenshot entries are `AssumptionViolatedException` reports. They are counted as failures in the
totals above, which is the same convention as the earlier record.

## Zero executed cases on API 26

- `app`: `org.openlife.app.ui.SecureWindowUiTest` has 0 testcases. It carries `@SdkSuppress(minSdkVersion = Q)` and an
  `assumeTrue` on `SDK_INT >= Q` (API 29). FLAG_SECURE on API 26 for content windows and dialogs is therefore not verified by it.
- `vault`: no class with `@Test` in `vault/src/androidTest` is missing from the XML.
- Every other `@Test` class in `app/src/androidTest` (48 classes including `SecureWindowUiTest`) has at least one testcase.

## Per-class table (from the XML)

Tests, failures and skipped are the counts in the XML for each class. `SecureWindowUiTest` is in the app source with no
XML entries (see above) and is listed here at zero.

| Module | Class | Tests | Failures | Skipped |
|---|---|---|---|---|
| vault | `vault.storage.DatabaseOpenFailureTest` | 4 | 0 | 0 |
| vault | `vault.storage.DatabasePragmaTest` | 2 | 0 | 0 |
| vault | `vault.repository.DeletionRepositoryTest` | 11 | 0 | 0 |
| vault | `vault.repository.EnvelopeTamperingThroughRepositoryTest` | 5 | 0 | 0 |
| vault | `vault.storage.FactDatabaseSqlCipherTest` | 1 | 0 | 0 |
| vault | `vault.repository.FactExtractionRepositoryTest` | 8 | 0 | 0 |
| vault | `vault.repository.FactRepositoryTest` | 2 | 0 | 0 |
| vault | `vault.storage.FactSearchMigrationSqlCipherTest` | 2 | 0 | 0 |
| vault | `vault.facts.eval.FactsImageEval` | 1 | 1 | 0 |
| vault | `vault.storage.FtsAvailabilityTest` | 2 | 0 | 0 |
| vault | `vault.repository.ImportRepositoryTest` | 35 | 0 | 0 |
| vault | `vault.crypto.KeystoreWrapperTest` | 9 | 0 | 0 |
| vault | `vault.ocr.MlKitOcrEngineTest` | 1 | 0 | 0 |
| vault | `vault.storage.OcrDatabaseTest` | 9 | 0 | 0 |
| vault | `vault.ocr.OcrEngineMeasurementTest` | 1 | 1 | 0 |
| vault | `vault.ocr.eval.OcrEvaluationTest` | 1 | 1 | 0 |
| vault | `vault.repository.OcrFactHooksTest` | 11 | 0 | 0 |
| vault | `vault.repository.OcrRepositoryTest` | 19 | 0 | 0 |
| vault | `vault.storage.OpenLifeDatabaseReadyInvariantTest` | 4 | 0 | 0 |
| vault | `vault.ocr.OrientedOcrRegionTest` | 1 | 0 | 0 |
| vault | `vault.repository.RecoveryRepositoryTest` | 22 | 0 | 0 |
| vault | `vault.repository.RecoveryTimingTest` | 1 | 1 | 0 |
| vault | `vault.repository.RepositoryDispatcherTest` | 1 | 0 | 0 |
| vault | `vault.search.SearchRepositoryTest` | 9 | 0 | 0 |
| vault | `vault.storage.SourceDaoTest` | 1 | 0 | 0 |
| vault | `vault.storage.SourceDatabaseTest` | 1 | 0 | 0 |
| vault | `vault.repository.SourceViewRepositoryTest` | 4 | 0 | 0 |
| vault | `vault.ocr.TessdataInstallerTest` | 2 | 0 | 0 |
| vault | `vault.ocr.TesseractOcrEngineTest` | 4 | 0 | 0 |
| vault | `vault.storage.VaultBootstrapperTest` | 14 | 0 | 0 |
| vault | `vault.repository.VaultResetRepositoryTest` | 4 | 0 | 0 |
| vault | `vault.repository.VerifyAllTest` | 4 | 0 | 0 |
| app | `app.settings.AboutScreenTest` | 1 | 0 | 0 |
| app | `app.ui.AccessibilitySemanticsTest` | 12 | 0 | 0 |
| app | `app.ui.AdaptiveLayoutTest` | 5 | 0 | 0 |
| app | `app.lock.AppLockFlowTest` | 6 | 1 | 0 |
| app | `app.ui.AutofillExclusionTest` | 2 | 0 | 0 |
| app | `app.security.BackupRulesTest` | 1 | 0 | 0 |
| app | `app.ui.brand.BrandScreenshotInstrumentedTest` | 3 | 3 | 0 |
| app | `app.ui.brand.ButtonShapeTest` | 1 | 0 | 0 |
| app | `app.ui.ContentTextFieldTest` | 2 | 0 | 0 |
| app | `app.ui.CoreFlowUxTest` | 12 | 0 | 0 |
| app | `app.ui.DeletionRetryFlowTest` | 1 | 0 | 0 |
| app | `app.ui.EarlierReadingViewerTest` | 3 | 0 | 0 |
| app | `app.ui.EdgeToEdgeUiTest` | 1 | 1 | 0 |
| app | `app.ui.EvidenceNavigationTest` | 8 | 0 | 0 |
| app | `app.ui.facts.FactsFlowTest` | 13 | 0 | 0 |
| app | `app.ui.facts.FactsInertValuesTest` | 1 | 0 | 0 |
| app | `app.ui.facts.FactsScreenTest` | 2 | 0 | 0 |
| app | `app.ui.FirstRunFlowTest` | 1 | 0 | 0 |
| app | `app.intake.IntakeActivityTest` | 8 | 0 | 0 |
| app | `app.ui.IntakeAndListFlowTest` | 19 | 0 | 0 |
| app | `app.ui.IntakeScreenFlowTest` | 3 | 0 | 0 |
| app | `app.ui.IntakeScreenTest` | 5 | 0 | 0 |
| app | `app.intake.InternalLinkTest` | 2 | 0 | 0 |
| app | `app.ui.LargeFontUiTest` | 2 | 1 | 0 |
| app | `app.ui.LargeImportTest` | 1 | 0 | 0 |
| app | `app.ui.ListMemoryBudgetTest` | 2 | 0 | 0 |
| app | `app.ui.MainThreadPolicyTest` | 1 | 0 | 0 |
| app | `app.ui.MultiWindowScrubTest` | 3 | 0 | 0 |
| app | `app.ui.NavigationBackTest` | 4 | 0 | 0 |
| app | `app.ui.OcrPersistenceFlowTest` | 2 | 0 | 0 |
| app | `app.intake.PhotoPickerRouteTest` | 5 | 0 | 0 |
| app | `app.ui.RtlUiTest` | 1 | 0 | 0 |
| app | `app.ui.SampledBitmapDecoderTest` | 2 | 0 | 0 |
| app | `app.ui.SavedStateTest` | 1 | 0 | 0 |
| app | `app.a11y.ScreenSemanticsTest` | 2 | 1 | 0 |
| app | `app.ui.search.SearchFieldResetTest` | 1 | 0 | 0 |
| app | `app.ui.SearchQuerySavedStateTest` | 1 | 0 | 0 |
| app | `app.ui.search.SearchScreenTest` | 3 | 0 | 0 |
| app | `app.ui.SecureWindowTest` | 2 | 0 | 0 |
| app | `app.settings.SettingsRotationTest` | 1 | 0 | 0 |
| app | `app.settings.SettingsScreenTest` | 1 | 0 | 0 |
| app | `app.ui.SourceListScreenTest` | 3 | 0 | 0 |
| app | `app.ui.VaultUnavailableFlowTest` | 2 | 0 | 0 |
| app | `app.ui.ViewerByIdRealStoreTest` | 1 | 0 | 0 |
| app | `app.ui.ViewerByIdTest` | 3 | 0 | 0 |
| app | `app.ui.ViewerScreenC1Test` | 10 | 0 | 0 |
| app | `app.ui.ViewerScreenTest` | 3 | 0 | 0 |

| app | `app.ui.SecureWindowUiTest` | 0 | 0 | 0 |

## Harness notes

- Each module ran once with no `class` or `package` argument. The earlier record's batch and package workarounds were not
  needed.
- The Gradle gate before each command checks `pgrep -f '[G]radleWrapperMain'` and `pgrep -f '[c]onnectedDebugAndroidTest'`.
  Two gate checks printed a PID (`2828287` before the vault run; `2829269` before the app run). Both PIDs had exited by
  the time they were looked up, and `ps` showed no other Gradle or connected process alive during either run. The runs were
  started without waiting the 60 s the procedure asks for. This is recorded here rather than hidden.
- No Gradle daemon was disrupted. No run was repeated.

## Unverified in this run

- Device checklist items for P1-21 (`docs/verification/P1-21-min-sdk-26.md`) are not filled by this record. This run covers
  instrumented tests only.
- `SecureWindowUiTest` on API 26: 0 testcases, unverified.
- The 11 known failures above are unresolved. This run does not change their status.
