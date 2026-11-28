# P1-20: state-based waits in androidTest

Date: 2026-11-28. Code commit: `cac1d99` ("P1-20: replace observable-state sleeps in androidTest with state awaits").
Branch `plan/review-gaps-p208-p120`. No emulator was used. Nothing was pushed. No step status was changed.

## Scope and rule

Every `Thread.sleep`, `SystemClock.sleep`, `TimeUnit` sleep and `delay(` in `app/src/androidTest` and
`vault/src/androidTest` was inventoried. A wait was replaced with a state await when the awaited state is observable
(a `StateFlow`, a lifecycle callback, a monitor, or a `CompletableDeferred`). A sleep was kept, with a one-line comment,
when it is the behaviour under test (a slow source, a negative check, an engine delay, PSS sampling), when it paces
frames, when it is a Busy back-off, or when the state has no flow to observe.

## Site decisions

| Class | Site | Decision | Reason |
| --- | --- | --- | --- |
| app `intake.IntakeActivityTest` | status wait, `Thread.sleep(100)` poll | Replaced | `awaitIntakeStatus` on the activity's own `IntakeViewModel.state` |
| app `lock.AppLockFlowTest` | two intake status waits | Replaced | `awaitIntakeStatus` |
| app `lock.AppLockFlowTest` | process stop/start flag, lifecycle | Kept | No flow; bounded poll with comment |
| app `lock.ScriptedAuthenticator` | `POLL_MS` loop in `awaitRequest` | Replaced | `wait`/`notifyAll` on a monitor |
| app `intake.InternalLinkTest` | `SystemClock` poll for destroy | Replaced | `ActivityLifecycleCallback` latch on `Stage.DESTROYED`, with `isDestroyed` re-check |
| app `ui.MainThreadPolicyTest` | Preview, Busy, Saved, OCR, deletion waits | Replaced | `withTimeout { first {} }`; deletion via `CompletableDeferred` |
| app `ui.MainThreadPolicyTest` | Busy back-off | Kept | Lock held by an earlier test's read |
| app `ui.SourceListScreenTest` | `awaitIntake` (Saved) | Replaced | `first { Saved }` with `withTimeoutOrNull` |
| app `ui.SourceListScreenTest` | `delay(16)` frame pacing | Kept | Redraw cadence is the test subject; loop exits on a callback with no flow |
| app `ui.SourceListScreenTest` | Busy back-off | Kept | As above |
| app `ui.OcrPersistenceFlowTest` | three polling loops | Replaced | `first {}` on the OCR flow |
| app `ui.IntakeScreenFlowTest` | intake state waits | Replaced | `withTimeoutOrNull { first(predicate) }` |
| app `ui.IntakeScreenFlowTest` | `SlowInputStream` `Thread.sleep` | Kept | Slow source is the subject |
| app `ui.IntakeScreenFlowTest` | `awaitCondition` for files and DB | Kept | No flow for stage files or raw DB rows |
| app `ui.DeletionRetryFlowTest` | intake and list state waits | Replaced | `withTimeout(30_000) { first(predicate) }` |
| app `ui.DeletionRetryFlowTest` | `awaitCondition` for delete callback | Kept | Callback writes a local variable; no flow |
| app `ui.ViewerScreenC1Test` | OCR finished, intake settled, Saved | Replaced | `first {}` |
| app `ui.ViewerScreenC1Test` | Busy back-off | Kept | Lock held by an earlier read |
| app `ui.ViewerScreenC1Test` | `awaitNonNull` | Kept | Callback and UI-recomposition conditions; no flow |
| app `ui.ViewerScreenTest` | `awaitSource` poll | Kept | Per-id DB read through a suspend call; no flow for one id |
| app `ui.IntakeAndListFlowTest` | rotation, Not-imported, status prefix | Replaced | `awaitIntakeStatus` |
| app `ui.IntakeAndListFlowTest` | `importUntilPreview` | Replaced | `first { !Preparing }`, one Busy retry, then `first { !Preparing && !Busy }` |
| app `ui.IntakeAndListFlowTest` | intake `awaitState` | Replaced | `withTimeoutOrNull { first(predicate) }` |
| app `ui.IntakeAndListFlowTest` | `awaitCancelledOrFinished` poll | Kept | Activity may be DESTROYED before the status is readable |
| app `ui.IntakeAndListFlowTest` | stalled-provider `delay(1_000)` | Kept | Provider-side read; no entry signal (`app/src/debug` out of scope) |
| app `ui.IntakeAndListFlowTest` | slow-source `Thread.sleep(1_000)` | Kept | Slow source is the subject |
| app `ui.IntakeAndListFlowTest` | generic `awaitCondition` | Kept | File, DB and stream checks |
| app `ui.IntakeAndListFlowTest` | Busy back-off | Kept | As above |
| vault `ocr.TesseractOcrEngineTest` | three event-list polls | Replaced | `MutableStateFlow` of engine events, `first {}` |
| vault `repository.EnvelopeTamperingThroughRepositoryTest` | 50 ms and 200 ms negative checks | Kept | The read and deletion must still be blocked after the window |
| vault `repository.OcrRepositoryTest` | `delay(Long.MAX_VALUE)`, 50 ms and 5 s engine delays, 100 ms deadline, late-settle `Thread.sleep(200)` | Kept | Cancellation and timeout are the subject |
| vault `repository.OcrFactHooksTest` | `awaitRevisionCount` raw SQL poll | Kept | Rows are read by SQL with no flow |
| vault `ocr.OcrEngineMeasurementTest`, `ocr.eval.OcrEvaluationTest` | PSS sampling `Thread.sleep` | Kept (already annotated) | Sampling interval of the measurement; not changed in this commit |

Self-check: `grep -rn` for `Thread.sleep`, `SystemClock.sleep`, `TimeUnit` sleeps and `delay(` over both androidTest
trees. Every remaining hit has a comment on or above it.

## Compile

`./gradlew --offline :app:compileDebugAndroidTestKotlin :vault:compileDebugAndroidTestKotlin` exit 0.
One compile error was found and fixed during this step: `SourceListScreenTest` still called the removed `awaitIntake`.

## Device results (physical tablet, API 26, serial U8BBB20806201256)

Each touched behavioural class was run twice, alone, with `./gradlew :<module>:connectedDebugAndroidTest
-Pandroid.testInstrumentationRunnerArguments.class=<fqcn>`. Before the runs `stay_on_while_plugged_in` was set to 3 and
the screen was woken. It was set back to 0 afterwards (confirmed by `settings get`). The tablet was idle at the launcher
before the runs and no other instrumented run was active on the host or the device.

Counts are compared with the per-class baseline in `docs/verification/device-main-2026-11-28-b.md`. That baseline
records counts and failures, not per-class durations, so the before/after comparison is on counts only. Durations below
are wall-clock times for each Gradle invocation, recorded for reference.

| Module | Class | Baseline (tests / failures) | Run 1 | Run 2 | Result |
| --- | --- | --- | --- | --- | --- |
| vault | `repository.EnvelopeTamperingThroughRepositoryTest` | 5 / 0 | 5 / 0 (35 s) | 5 / 0 (29 s) | Same |
| vault | `repository.OcrFactHooksTest` | 11 / 0 | 11 / 0 (55 s) | 11 / 0 (52 s) | Same |
| vault | `repository.OcrRepositoryTest` | 19 / 0 | 19 / 0 (66 s) | 19 / 0 (67 s) | Same |
| vault | `ocr.TesseractOcrEngineTest` | 4 / 0 | 4 / 0 (25 s) | 4 / 0 (25 s) | Same |
| app | `intake.IntakeActivityTest` | 8 / 0 | 8 / 0 (61 s) | 8 / 0 (50 s) | Same |
| app | `intake.InternalLinkTest` | 2 / 0 | 2 / 0 (59 s) | 2 / 0 (58 s) | Same |
| app | `lock.AppLockFlowTest` | 6 / 1 | 6 / 1 (58 s) | 6 / 1 (58 s) | Same; the 1 failure is the known opt-in `deviceCredentialUnlockBelowApi30KeepsThePendingShare` (sets a device PIN; `allowDevicePinChange` not passed) |
| app | `ui.DeletionRetryFlowTest` | 1 / 0 | 1 / 0 (40 s) | 1 / 0 (40 s) | Same |
| app | `ui.IntakeAndListFlowTest` | 19 / 0 | 19 / 0 (81 s) | 19 / 0 (80 s) | Same |
| app | `ui.IntakeScreenFlowTest` | 3 / 0 | 3 / 0 (53 s) | 3 / 0 (51 s) | Same |
| app | `ui.MainThreadPolicyTest` | 1 / 0 | 1 / 0 (42 s) | 1 / 0 (41 s) | Same |
| app | `ui.OcrPersistenceFlowTest` | 2 / 0 | 2 / 0 (47 s) | 2 / 0 (54 s) | Same |
| app | `ui.SourceListScreenTest` | 3 / 0 | 3 / 0 (49 s) | 3 / 0 (48 s) | Same |
| app | `ui.ViewerScreenC1Test` | 10 / 0 | 10 / 0 (58 s) | 10 / 0 (58 s) | Same |
| app | `ui.ViewerScreenTest` | 3 / 0 | 3 / 0 (47 s) | 3 / 0 (47 s) | Same |

Raw Gradle logs are under `scratchpad/p120-device/` (`gradle-<module>-<run>-<class>.log`), with the per-run XML under
`scratchpad/p120-device/xml/run1` and `run2`, and the summary in `scratchpad/p120-device/summary.tsv`.

## Gaps

- The instrumented runs covered the 15 classes whose code changed. Classes not touched were not re-run.
- `AppLockFlowTest.deviceCredentialUnlockBelowApi30KeepsThePendingShare` is an assumption skip on this device, the same as
  the baseline. It is not an executed check here.
- Only the physical API 26 tablet was used. The CI API 29 leg (P0-04) was not run in this step.
- Gate commands are recorded in the step's `evidence` after this record is committed.
