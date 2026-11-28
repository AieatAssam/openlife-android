package org.openlife.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.openlife.app.test.StrictModeRule
import org.openlife.app.OpenLifeApp
import org.openlife.vault.model.IntakeKind
import org.openlife.vault.storage.VaultPaths

/**
 * Intake flows that need the real IntakeScreen on top of the real
 * IntakeViewModel and vault (P1-13-R8, R10). Kept apart from
 * IntakeAndListFlowTest because a Compose host activity interferes with
 * that class's ActivityScenario and UiDevice checks.
 */
@RunWith(AndroidJUnit4::class)
class IntakeScreenFlowTest {
    @get:Rule
    val strictMode = StrictModeRule()


    /** Serves a valid JPEG slowly so a test can act while the import is still Preparing. */
    private class SlowInputStream(bytes: ByteArray, private val delayPerReadMs: Long = 400) : InputStream() {
        private val delegate = ByteArrayInputStream(bytes)
        @Volatile var reads = 0
        @Volatile var closed = false

        override fun read(): Int = delegate.read()

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            reads++
            if (closed) throw IOException("closed")
            // P1-20-R8: the delay is the behaviour under test (a slow source), not a wait.
            Thread.sleep(delayPerReadMs)
            return delegate.read(buffer, offset, minOf(length, 16))
        }

        override fun close() {
            closed = true
            delegate.close()
        }
    }

    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<OpenLifeApp>()

    /** P1-13-R8: Preparing has a Cancel control that closes the stream and leaves no stage behind. */
    @Test
    fun cancelDuringPreparingClosesStreamAndLeavesNoStage(): Unit = runBlocking {
        val stream = SlowInputStream(syntheticJpegBytes(variant = 8))
        val intake = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            IntakeViewModel(application, SavedStateHandle())
        }
        composeRule.setContent {
            val state by intake.state.collectAsState()
            IntakeScreen(state = state, onSave = intake::confirmSave, onCancel = intake::cancel, onDone = {})
        }
        val stagesBefore = stageFiles()
        try {
            intake.startImport(stream, "image/jpeg", IntakeKind.SHARE)
            awaitCondition { stream.reads > 0 }

            composeRule.onNodeWithText("Cancel").performClick()
            awaitState(intake) { it is IntakeUiState.Cancelled }
        } finally {
            // Never leave the process-wide import slot taken for later tests.
            intake.cancel()
        }

        assertTrue("provider stream must close", stream.closed)
        awaitCondition(describe = { "new stage files remain: ${stageFiles() - stagesBefore}" }) {
            (stageFiles() - stagesBefore).isEmpty()
        }
    }

    /** C0-R29 from the UI: a second share while an import is active is refused with an explanation. */
    @Test
    fun secondShareDuringActiveImportShowsBusyCopy(): Unit = runBlocking {
        // Holds the first import inside its provider read until released, so
        // the check does not depend on read speed or the 15 s deadline.
        val release = java.util.concurrent.CountDownLatch(1)
        val first = HeldInputStream(syntheticJpegBytes(variant = 9), release)
        val firstIntake = IntakeViewModel(application, SavedStateHandle())
        val secondIntake = IntakeViewModel(application, SavedStateHandle())
        composeRule.setContent {
            val state by secondIntake.state.collectAsState()
            IntakeScreen(state = state, onSave = {}, onCancel = {}, onDone = {})
        }
        try {
            firstIntake.startImport(first, "image/jpeg", IntakeKind.SHARE)
            awaitCondition { first.reads > 0 }

            secondIntake.startImport(ByteArrayInputStream(syntheticJpegBytes(variant = 10)), "image/jpeg", IntakeKind.SHARE)
            awaitState(secondIntake) { it is IntakeUiState.Busy }
            composeRule.onNodeWithText("Another import is already in progress. Finish or cancel it first.")
                .assertExists()
        } finally {
            // Never leave the process-wide import slot taken for later tests.
            release.countDown()
            firstIntake.cancel()
            secondIntake.cancel()
            awaitState(firstIntake) { it is IntakeUiState.Cancelled }
        }
    }

    /**
     * A-03 (P1-19-R7): Save then Home. IntakeActivity is noHistory, so
     * stopping it finishes it and clears its ViewModel right after Save is
     * tapped. The save must still end READY (and listed), or leave no stage
     * and no row; it must never stay half-done with nothing claiming it.
     */
    @Test
    fun saveThenHomeEndsReadyOrCleanlyCancelledNeverUnknown(): Unit = runBlocking {
        val store = androidx.lifecycle.ViewModelStore()
        // IntakeViewModel reads a SavedStateHandle, which needs the owner's registry. IntakeActivity supplies
        // it through viewModels(); here a ComponentActivity supplies it through CreationExtras (test defect fix).
        val intake = ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var created: IntakeViewModel
            scenario.onActivity { activity ->
                val extras = MutableCreationExtras().apply {
                    set(SAVED_STATE_REGISTRY_OWNER_KEY, activity)
                    set(VIEW_MODEL_STORE_OWNER_KEY, activity)
                }
                created = ViewModelProvider.create(store, IntakeViewModel.factory(application), extras)[IntakeViewModel::class.java]
            }
            created
        }
        val access = application.vault() as org.openlife.app.VaultAccess.Ready
        intake.startImport(ByteArrayInputStream(syntheticJpegBytes(variant = 19)), "image/jpeg", IntakeKind.SHARE)
        awaitState(intake) { it is IntakeUiState.Preview && it.previewBytes != null }
        val id = (intake.state.value as IntakeUiState.Preview).sourceId

        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            intake.confirmSave()
            // The activity finishing (noHistory + Home) clears the ViewModel at once.
            store.clear()
        }
        application.importHousekeeping.awaitIdleForTest()
        awaitCondition(describe = { "source state=${runBlocking { access.viewRepository.findSource(id)?.state }}" }) {
            val state = runBlocking { access.viewRepository.findSource(id)?.state }
            state == null || state == org.openlife.vault.model.SourceState.READY
        }
        val source = access.viewRepository.findSource(id)
        try {
            if (source == null) {
                assertTrue("a cancelled save leaves no stage behind", id.toString() !in stageFiles().joinToString())
            } else {
                val listed = access.viewRepository.observeVisibleSources().first().map { it.id }
                assertTrue("a READY save is listed", id in listed)
            }
            assertTrue(
                "the import slot is free afterwards",
                access.importRepository.importSlot.isOccupied.not(),
            )
        } finally {
            if (source != null) access.deletionRepository.deleteSource(id)
        }
    }

    /** Blocks every read until [release] opens, then serves the bytes. */
    private class HeldInputStream(bytes: ByteArray, private val release: java.util.concurrent.CountDownLatch) :
        InputStream() {
        private val delegate = ByteArrayInputStream(bytes)
        @Volatile var reads = 0

        override fun read(): Int = delegate.read()

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            reads++
            release.await(RELEASE_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
            return delegate.read(buffer, offset, length)
        }
    }

    private fun syntheticJpegBytes(variant: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF000000.toInt() or (variant * 0x010203))
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun stageFiles(): Set<String> =
        VaultPaths(application).vaultDir.walkTopDown().filter { it.isFile && it.name.endsWith(".stage") }
            .map { it.name }.toSet()

    private suspend fun awaitState(viewModel: IntakeViewModel, predicate: (IntakeUiState) -> Boolean) {
        if (withTimeoutOrNull(WAIT_MS) { viewModel.state.first(predicate) } == null) {
            throw AssertionError("condition not met within ${WAIT_MS}ms; last intake state=${viewModel.state.value}")
        }
    }

    // Used for file and database checks, which have no flow to observe; the loop is the only wait.
    private suspend fun awaitCondition(describe: () -> String = { "condition" }, check: () -> Boolean) {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            if (check()) return
            delay(POLL_MS)
        }
        throw AssertionError("condition not met within ${WAIT_MS}ms; ${describe()}")
    }

    private companion object {
        const val WAIT_MS = 60_000L
        const val RELEASE_TIMEOUT_SECONDS = 10L
        const val POLL_MS = 50L
    }
}
