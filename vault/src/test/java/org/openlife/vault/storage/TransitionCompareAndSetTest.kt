package org.openlife.vault.storage

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * P1-18-R13 on host SQLite: each compare-and-set statement of SourceDao and
 * OcrDao changes zero rows when the row has already left the expected state,
 * and the stale write leaves the row as the winner wrote it.
 */
class TransitionCompareAndSetTest {
    private val host = HostSqlite()

    @After
    fun close() = host.close()

    /** Rows changed by one Room-style named statement. */
    private fun changed(sql: String, vararg params: Pair<String, Any?>): Int = with(FactHost) {
        host.named(sql, *params)
        host.changes()
    }

    private fun sourceState(id: String) = host.query("SELECT state FROM sources WHERE id = ?", id).single().single()

    private fun revisionState(id: String) =
        host.query("SELECT state FROM ocr_revisions WHERE id = ?", id).single().single()

    private fun revisionReview(id: String) =
        host.query("SELECT reviewState FROM ocr_revisions WHERE id = ?", id).single().single()

    @Test
    fun sourceStateTransitionFromAStaleSnapshotChangesNoRow() {
        FactHost.fresh(host).source("s", "STAGED")
        assertEquals(1, changed(TransitionSql.TRANSITION_STATE, "id" to "s", "from" to "STAGED", "to" to "DELETING"))
        assertEquals(0, changed(TransitionSql.TRANSITION_STATE, "id" to "s", "from" to "STAGED", "to" to "CORRUPT"))
        assertEquals("DELETING", sourceState("s"))
    }

    @Test
    fun stagedMetadataIsNotWrittenOntoARowThatLeftStaged() {
        FactHost.fresh(host).source("s", "STAGED")
        changed(TransitionSql.TRANSITION_STATE, "id" to "s", "from" to "STAGED", "to" to "DELETING")
        val written = changed(
            TransitionSql.UPDATE_STAGED_METADATA,
            "id" to "s",
            "mimeType" to "image/jpeg",
            "byteCount" to 10L,
            "sha256" to ByteArray(32) { 1 },
            "width" to 10,
            "height" to 10,
            "orientation" to "NORMAL",
            "artefactVersion" to 1,
        )
        assertEquals(0, written)
        assertNull(host.query("SELECT mimeType FROM sources WHERE id = ?", "s").single().single())
        assertEquals("DELETING", sourceState("s"))
    }

    @Test
    fun deleteStagedNeverRemovesARowThatLeftStaged() {
        FactHost.fresh(host).source("s", "STAGED")
        changed(TransitionSql.TRANSITION_STATE, "id" to "s", "from" to "STAGED", "to" to "DELETING")
        assertEquals(0, changed(TransitionSql.DELETE_STAGED, "id" to "s"))
        assertEquals("DELETING", sourceState("s"))
    }

    @Test
    fun userContentKindIsNotWrittenOntoANonReadyRow() {
        FactHost.fresh(host).source("s", "STAGED")
        val written = changed(
            TransitionSql.SET_USER_CONTENT_KIND,
            "id" to "s",
            "kind" to "APPOINTMENT",
            "at" to 5L,
        )
        assertEquals(0, written)
        assertNull(host.query("SELECT userContentKind FROM sources WHERE id = ?", "s").single().single())
    }

    @Test
    fun completeRunningLosesRaceAfterAFailureAndKeepsTheFailure() {
        val fixture = FactHost.fresh(host)
        fixture.source("a")
        fixture.revision("r", "a", state = "RUNNING")
        assertEquals(1, changed(TransitionSql.FINISH_RUNNING, "id" to "r", "state" to "FAILED", "reason" to "STORAGE"))
        val lateCompletion = changed(
            TransitionSql.COMPLETE_RUNNING,
            "id" to "r",
            "extractedAt" to 9L,
            "charCount" to 3,
            "spanCount" to 1,
        )
        assertEquals(0, lateCompletion)
        assertEquals("FAILED", revisionState("r"))
    }

    @Test
    fun finishRunningLosesRaceAfterCompletionAndKeepsTheReading() {
        val fixture = FactHost.fresh(host)
        fixture.source("a")
        fixture.revision("r", "a", state = "RUNNING")
        assertEquals(
            1,
            changed(
                TransitionSql.COMPLETE_RUNNING,
                "id" to "r",
                "extractedAt" to 9L,
                "charCount" to 3,
                "spanCount" to 1,
            ),
        )
        assertEquals(0, changed(TransitionSql.FINISH_RUNNING, "id" to "r", "state" to "FAILED", "reason" to "STORAGE"))
        assertEquals("READY", revisionState("r"))
    }

    @Test
    fun reviewStateIsNotWrittenOntoARevisionThatIsNotReady() {
        val fixture = FactHost.fresh(host)
        fixture.source("a")
        fixture.revision("r", "a", state = "RUNNING")
        assertEquals(0, changed(TransitionSql.SET_REVIEW_STATE, "id" to "r", "reviewState" to "REJECTED"))
        assertEquals("UNREVIEWED", revisionReview("r"))
    }

    @Test
    fun startupSweepOnlyMarksRunningRevisionsStale() {
        val fixture = FactHost.fresh(host)
        fixture.source("a")
        fixture.revision("run", "a", state = "RUNNING")
        fixture.revision("ready", "a", state = "READY")
        host.exec(TransitionSql.MARK_RUNNING_STALE)
        assertEquals(1, with(FactHost) { host.changes() })
        assertEquals("STALE", revisionState("run"))
        assertEquals("READY", revisionState("ready"))
    }
}
