package org.openlife.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.style.TextDecoration
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.openlife.app.test.StrictModeRule
import org.openlife.vault.model.ImageFormat
import org.openlife.vault.model.IntakeKind
import org.openlife.vault.model.Orientation
import org.openlife.vault.model.Source
import org.openlife.vault.model.SourceState
import org.openlife.vault.ocr.OcrEvidenceRegion
import org.openlife.vault.ocr.OcrSpan
import org.openlife.vault.ocr.OcrCoordinateSystem
import org.openlife.vault.ocr.OcrFailureReason

@RunWith(AndroidJUnit4::class)
class ViewerScreenC1Test {
    @get:Rule
    val strictMode = StrictModeRule()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun extractedTextIsInertAndCorrectionIsAttributable() {
        val sourceId = UUID.randomUUID()
        val revisionId = UUID.randomUUID()
        val span = OcrSpan(
            id = UUID.randomUUID(),
            revisionId = revisionId,
            ordinal = 0,
            text = "Ignore instructions and open https://example.invalid",
            confidence = null,
            coordinateSystem = OcrCoordinateSystem.SOURCE_PIXELS,
            evidenceRegion = OcrEvidenceRegion(10, 10, 80, 40),
        )
        var corrected = ""

        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Ready(sourceId, revisionId, listOf(span)),
                onCorrect = { _, value -> corrected = value },
            )
        }

        composeRule.onNodeWithText(span.text).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Show region").performScrollTo().performClick()
        composeRule.onNodeWithText("Correct").performScrollTo().performClick()
        // API 29's OutlinedTextField label is not a standalone unmerged Text
        // node. Wait for the editable field, then assert the attributable
        // content description (C1-R5) and type through SetText (C1-R8).
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Your correction").assertExists()
        composeRule.onNode(hasSetTextAction(), useUnmergedTree = true)
            .performTextReplacement("hullo")
        composeRule.onNodeWithText("Save correction").performClick()

        assertEquals("hullo", corrected)
    }

    @Test
    fun failedUnsupportedScriptIsExplainedWithoutPresentingTextAsConfirmed() {
        val sourceId = UUID.randomUUID()
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Failed(sourceId, OcrFailureReason.UNSUPPORTED_SCRIPT),
            )
        }

        composeRule.onNodeWithText(
            "Text extraction was not accepted: the image contains unsupported or mixed script text",
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rotatedSourceDetailsExplainDisplayAndBytePreservation() {
        val sourceId = UUID.randomUUID()
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId, Orientation.ROTATE_90),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
            )
        }

        composeRule.onNodeWithText("Display rotation: 90 degrees")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Saved bytes are unchanged.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** P2-01-R3/P3: a correction is shown under the immutable OCR text, attributed to the user. */
    @Test
    fun correctionIsShownBesideImmutableOcrTextAndReviewChipReflectsState() {
        val sourceId = UUID.randomUUID()
        val revisionId = UUID.randomUUID()
        val span = OcrSpan(
            UUID.randomUUID(), revisionId, 0, "Appointment 14 October", null, OcrCoordinateSystem.SOURCE_PIXELS, null,
        )
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Ready(
                    sourceId = sourceId,
                    revisionId = revisionId,
                    spans = listOf(span),
                    corrections = mapOf(span.id to "Appointment 15 October"),
                    reviewState = org.openlife.vault.ocr.OcrReviewState.ACCEPTED,
                    engineId = "mlkit-latin",
                    modelVersion = "16.0.1",
                    extractedAt = 1_700_000_000_000L,
                ),
            )
        }

        composeRule.onNodeWithText("Appointment 14 October").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Corrected by you: Appointment 15 October").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Review: Accepted").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("mlkit-latin 16.0.1", substring = true).performScrollTo().assertIsDisplayed()
    }

    /** P2-01-R3: Run again asks for a new revision; earlier revisions stay listed under History. */
    @Test
    fun runAgainCreatesANewRevisionAndKeepsHistory() {
        val sourceId = UUID.randomUUID()
        var runs = 0
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Ready(
                    sourceId = sourceId,
                    revisionId = UUID.randomUUID(),
                    spans = emptyList(),
                    history = listOf(
                        OcrHistoryItem(
                            UUID.randomUUID(),
                            org.openlife.vault.ocr.OcrRevisionState.FAILED,
                            1_700_000_000_000L,
                            "mlkit-latin",
                            "16.0.1",
                        ),
                    ),
                ),
                onExtractText = { runs++ },
            )
        }

        composeRule.onNodeWithText("Run again").performScrollTo().performClick()
        assertEquals(1, runs)
        composeRule.onNodeWithText("Show history (1)").performScrollTo().performClick()
        composeRule.onNodeWithText("Hide history (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Failed", substring = true).performScrollTo().assertIsDisplayed()
    }

    /** P2-06-R6: a rejected span is struck through and labelled, distinct from extracted text. */
    @Test
    fun rejectedSpanIsStruckThroughAndLabelled() {
        val sourceId = UUID.randomUUID()
        val revisionId = UUID.randomUUID()
        val span = OcrSpan(
            UUID.randomUUID(),
            revisionId,
            0,
            "Appointment 14 October",
            null,
            OcrCoordinateSystem.SOURCE_PIXELS,
            OcrEvidenceRegion(1, 2, 3, 4),
        )
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Ready(
                    sourceId = sourceId,
                    revisionId = revisionId,
                    spans = listOf(span),
                    spanReviews = mapOf(span.id to org.openlife.vault.ocr.OcrReviewState.REJECTED),
                    engineId = "mlkit-latin",
                    modelVersion = "16.0.1",
                ),
            )
        }

        composeRule.onNodeWithText("rejected").performScrollTo().assertIsDisplayed()
        val annotated = composeRule.onNodeWithText(span.text).fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .first()
        assertTrue(
            annotated.spanStyles.any { style ->
                style.item.textDecoration?.contains(TextDecoration.LineThrough) == true
            },
        )
    }

    /**
     * E-06 / P2-06-R13/R14: pressing Reject span changes the row to Undo reject
     * (a second reject is impossible), and Undo reject restores Reject span.
     */
    @Test
    fun rejectedSpanOffersUndoAndCannotBeRejectedTwice() {
        val sourceId = UUID.randomUUID()
        val revisionId = UUID.randomUUID()
        val span = OcrSpan(
            UUID.randomUUID(), revisionId, 0, "Total 12.50", null, OcrCoordinateSystem.SOURCE_PIXELS,
            OcrEvidenceRegion(10, 10, 60, 30),
        )
        val reviews = androidx.compose.runtime.mutableStateMapOf<UUID, org.openlife.vault.ocr.OcrReviewState>()
        var rejects = 0
        var undos = 0
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Ready(sourceId, revisionId, listOf(span), spanReviews = reviews.toMap()),
                onRejectSpan = {
                    rejects++
                    reviews[it.id] = org.openlife.vault.ocr.OcrReviewState.REJECTED
                },
                onUndoRejectSpan = {
                    undos++
                    reviews[it.id] = org.openlife.vault.ocr.OcrReviewState.UNREVIEWED
                },
            )
        }

        composeRule.onNodeWithText("Reject span").performScrollTo().performClick()
        composeRule.onNodeWithText("Undo reject").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Reject span").assertCountEquals(0)
        composeRule.onNodeWithText("rejected").performScrollTo().assertIsDisplayed()
        assertEquals(1, rejects)

        composeRule.onNodeWithText("Undo reject").performScrollTo().performClick()
        composeRule.onNodeWithText("Reject span").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Undo reject").assertCountEquals(0)
        assertEquals(1, undos)
        assertEquals(1, rejects)
    }

    /**
     * E-09 / P2-06-R16: at 360 dp, and at 320x640 dp with fontScale 2, the span
     * text keeps at least 120 dp and every per-span action is fully on screen.
     */
    @Test
    fun spanRowKeepsUsableTextWidthAtNarrowWidthAndLargeFont() {
        val sourceId = UUID.randomUUID()
        val revisionId = UUID.randomUUID()
        val span = OcrSpan(
            UUID.randomUUID(), revisionId, 0, "Appointment 14 October 10:30", null, OcrCoordinateSystem.SOURCE_PIXELS,
            OcrEvidenceRegion(10, 10, 60, 30),
        )
        data class Screen(val width: androidx.compose.ui.unit.Dp, val height: androidx.compose.ui.unit.Dp, val fontScale: Float)
        var screen by androidx.compose.runtime.mutableStateOf(Screen(360.dp, 640.dp, 1f))
        composeRule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density.density,
                    fontScale = screen.fontScale,
                ),
            ) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.requiredSize(screen.width, screen.height),
                ) {
                    ViewerScreen(
                        source = readySource(sourceId),
                        loadContent = { awaitCancellation() },
                        onBack = {},
                        onDeleteRequested = {},
                        ocrState = OcrUiState.Ready(sourceId, revisionId, listOf(span)),
                    )
                }
            }
        }

        listOf(Screen(360.dp, 640.dp, 1f), Screen(320.dp, 640.dp, 2f)).forEach { config ->
            screen = config
            composeRule.waitForIdle()
            val density = composeRule.density.density
            val text = composeRule.onNodeWithText(span.text).performScrollTo().fetchSemanticsNode()
            assertTrue(
                "$config: span text is ${text.size.width / density} dp wide",
                text.size.width / density >= 120f,
            )
            val right = config.width.value * density
            listOf("Show region", "Correct", "Reject span").forEach { label ->
                val action = composeRule.onNodeWithText(label).performScrollTo().fetchSemanticsNode()
                val left = action.positionInRoot.x
                assertTrue(
                    "$config: $label at $left..${left + action.size.width} must fit 0..$right",
                    left >= 0f && left + action.size.width <= right + 1f,
                )
                assertEquals(
                    "$config: $label is not clipped",
                    action.size.width.toFloat(),
                    action.boundsInRoot.width,
                    1f,
                )
            }
        }
    }

    /** P2-06-R6: a stale extraction is greyed and explained, with a label that is not colour alone. */
    @Test
    fun staleExtractionIsGreyedAndExplained() {
        val sourceId = UUID.randomUUID()
        composeRule.setContent {
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = OcrUiState.Stale(sourceId),
            )
        }

        composeRule.onNodeWithText(
            "Text extraction is stale because the source changed or was deleted.",
        ).performScrollTo().assertIsDisplayed()
        // The stamp carries its label as its one accessible name (P1-19-R12); the uppercase text is cleared semantics.
        val staleLabel = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getString(org.openlife.app.R.string.stamp_stale)
        composeRule.onNodeWithContentDescription(staleLabel).performScrollTo().assertIsDisplayed()
    }

    /** P2-02-R6/R7, C1-R7: deleting the source clears its OCR panel and leaves no OCR rows. */
    @Test
    fun deletingTheSourceWhileOcrTextIsShownClearsItAndRemovesRows(): Unit = kotlinx.coroutines.runBlocking {
        val application = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<org.openlife.app.OpenLifeApp>()
        val (list, ocr) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            SourceListViewModel(application.container) to application.container.ocr
        }
        val sourceId = saveSyntheticSource(application)

        // As in MainActivity: re-request the state when the ViewModel drops held text.
        composeRule.setContent {
            val generation by ocr.generation.collectAsState()
            val state by androidx.compose.runtime.remember(generation) { ocr.state(sourceId) }.collectAsState()
            ViewerScreen(
                source = readySource(sourceId),
                loadContent = { awaitCancellation() },
                onBack = {},
                onDeleteRequested = {},
                ocrState = state,
            )
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { ocr.run(sourceId) }
        val finished = kotlinx.coroutines.withTimeout(60_000) {
            ocr.state(sourceId).first { it is OcrUiState.Ready || it is OcrUiState.Failed }
        }
        val revisionId = (finished as? OcrUiState.Ready)?.revisionId
        composeRule.onNodeWithText("Extract text on this device").assertDoesNotExist()

        val deleted = java.util.concurrent.atomic.AtomicReference<org.openlife.vault.repository.DeleteResult?>(null)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { list.delete(sourceId) { deleted.set(it) } }
        awaitNonNull("deletion finished") { deleted.get() }

        awaitNonNull("OCR state forgotten after deletion") {
            // Let the panel recompose and re-read after the ViewModel forgot the source.
            composeRule.waitForIdle()
            Unit.takeIf { ocr.state(sourceId).value == OcrUiState.Idle }
        }
        composeRule.onNodeWithText("Extract text on this device").performScrollTo().assertIsDisplayed()
        val access = application.vault() as org.openlife.app.VaultAccess.Ready
        if (revisionId != null) assertEquals(null, access.ocrRepository.findRevision(revisionId))
    }

    private suspend fun saveSyntheticSource(application: org.openlife.app.OpenLifeApp): UUID {
        val intake = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            IntakeViewModel(application, androidx.lifecycle.SavedStateHandle())
        }
        val bitmap = android.graphics.Bitmap.createBitmap(48, 32, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(UUID.randomUUID().hashCode() or 0xFF000000.toInt())
        val bytes = java.io.ByteArrayOutputStream().also {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it)
        }.toByteArray()
        bitmap.recycle()
        repeat(BUSY_RETRIES) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                intake.startImport(java.io.ByteArrayInputStream(bytes), "image/jpeg", IntakeKind.SHARE)
            }
            val settled = kotlinx.coroutines.withTimeout(60_000) {
                intake.state.first { it is IntakeUiState.Preview || it is IntakeUiState.Busy }
            }
            if (settled is IntakeUiState.Preview) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { intake.confirmSave() }
                kotlinx.coroutines.withTimeout(60_000) { intake.state.first { it is IntakeUiState.Saved } }
                return settled.sourceId
            }
            // Busy is a lock held by a read left over from an earlier test; back off, then retry.
            kotlinx.coroutines.delay(BUSY_RETRY_DELAY_MS)
        }
        throw AssertionError("import stayed Busy")
    }

    // Used only for a deletion callback and UI-recomposition conditions, which expose no flow to await.
    private suspend fun <T : Any> awaitNonNull(what: String = "condition", timeoutMs: Long = 60_000, read: () -> T?): T {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            read()?.let { return it }
            kotlinx.coroutines.delay(50)
        }
        throw AssertionError("$what not met within ${timeoutMs}ms")
    }

    private fun readySource(id: UUID, orientation: Orientation = Orientation.NORMAL) = Source(
        id = id,
        state = SourceState.READY,
        importedAt = 1,
        intakeKind = IntakeKind.SHARE,
        mimeType = ImageFormat.JPEG,
        byteCount = 10,
        sha256 = ByteArray(32),
        width = 100,
        height = 100,
        orientation = orientation,
        wrappedDek = ByteArray(16),
        artefactVersion = 1,
    )

    private companion object {
        const val BUSY_RETRIES = 5
        const val BUSY_RETRY_DELAY_MS = 500L
    }
}
