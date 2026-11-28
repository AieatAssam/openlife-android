package org.openlife.app.intake

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.openlife.app.OpenLifeApp
import org.openlife.app.R
import org.openlife.app.ui.IntakeUiState
import org.openlife.app.ui.IntakeViewModel

/**
 * English status strings for the instrumented intake tests (moved out of the
 * shipping IntakeActivity by P1-19-R20). Rejections use the same resource the
 * screen shows (C0-R12).
 */
fun IntakeActivity.currentStatusForTest(): String = describeForTest(this, currentStateForTest())

internal fun describeForTest(activity: IntakeActivity, state: IntakeUiState): String = when (state) {
    IntakeUiState.Preparing -> "Preparing"

    is IntakeUiState.Preview -> "Prepared ${state.format} ${state.width}x${state.height}"

    is IntakeUiState.Saving -> "Saving"

    is IntakeUiState.Saved -> "Saved on this device"

    is IntakeUiState.Duplicate -> "Not imported again"

    // C0-R12: a vanished provider must prompt reselection. Report the same
    // user-visible copy the screen shows, not the enum name.
    is IntakeUiState.Rejected -> activity.getString(
        R.string.intake_not_imported,
        activity.getString(state.message.stringRes),
    )

    IntakeUiState.Busy -> "Another import is already in progress."

    IntakeUiState.Failed -> "Import failed"

    IntakeUiState.StorageUnavailable -> "Storage unavailable"

    is IntakeUiState.VaultUnavailable -> "Vault unavailable: ${state.cause.name}"

    IntakeUiState.Cancelled -> "Cancelled"
}

/**
 * Waits until the intake status of this scenario's activity satisfies [matches] and returns it, or
 * null at [timeoutMs]. It observes the activity's own [IntakeViewModel.state] flow (the instance its
 * `viewModels` delegate holds, found through the same factory and store), so it needs no poll of the
 * activity. The state survives recreation, so a rotated activity still reaches its terminal status.
 */
fun ActivityScenario<IntakeActivity>.awaitIntakeStatus(timeoutMs: Long, matches: (String) -> Boolean): String? {
    var owner: IntakeActivity? = null
    var viewModel: IntakeViewModel? = null
    onActivity {
        owner = it
        viewModel = ViewModelProvider(it, IntakeViewModel.factory(it.application as OpenLifeApp))[IntakeViewModel::class.java]
    }
    val activity = checkNotNull(owner)
    val state = checkNotNull(viewModel).state
    return runBlocking {
        withTimeoutOrNull(timeoutMs) {
            describeForTest(activity, state.first { matches(describeForTest(activity, it)) })
        }
    }
}
