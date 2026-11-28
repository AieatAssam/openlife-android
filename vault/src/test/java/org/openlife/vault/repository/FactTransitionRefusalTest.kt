package org.openlife.vault.repository

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openlife.vault.facts.ReviewDecision
import org.openlife.vault.facts.StaleReason
import org.openlife.vault.storage.FactHost
import org.openlife.vault.storage.FactRows
import org.openlife.vault.storage.HostFactDao
import org.openlife.vault.storage.HostSqlite

/**
 * C2-R23 on host SQLite: every transition outside the C2 §5 table is refused
 * without writing (no revision row and no review event changes), and the
 * status compare-and-set matches zero rows when its from-status is stale.
 */
class FactTransitionRefusalTest {
    private val host = HostSqlite()
    private val rows = FactRows(host)
    private val dao = HostFactDao(host)
    private var now = 95_000L
    private val writer = FactWriter(dao, clock = { now++ })
    private val marker = FactStaleMarker(dao, clock = { now++ })

    @After
    fun close() = host.close()

    private val candidates = "{\"candidates\":[{\"date\":\"2026-03-04\"},{\"date\":\"2026-04-03\"}]}"

    /** Source `a`: fact `f` with EXTRACTED `x` on a-s1; fact `g` with a candidates revision `c` on a-s2. */
    private fun setUp() {
        val fixture = FactHost.fresh(host)
        rows.readySourceWithReading(fixture, "a")
        rows.fact("f", "a")
        rows.revision("x", "f")
        rows.current("f", "x")
        rows.evidence("e1", "x", "a", "a-s1")
        rows.fact("g", "a")
        rows.revision(
            "c",
            "g",
            status = "CLARIFICATION_NEEDED",
            valueJson = candidates,
            canonicalText = "2026-03-04 | 2026-04-03",
        )
        rows.current("g", "c")
        rows.evidence("e2", "c", "a", "a-s2")
    }

    /** Every revision's status and staleness, and the number of review events: what a write would change. */
    private fun snapshot(): List<Any?> = listOf(
        host.query("SELECT id, status, IFNULL(staleReason, '') FROM fact_revisions ORDER BY id"),
        host.long("SELECT COUNT(*) FROM review_events"),
    )

    private suspend fun assertRefusedAndUnwritten(step: String, attempt: suspend () -> FactWrite) {
        val before = snapshot()
        val outcome = attempt()
        assertTrue("$step: refused, got $outcome", outcome is FactWrite.Refused)
        assertEquals("$step: a refused transition writes nothing", before, snapshot())
    }

    @Test
    fun transitionsOutsideTheTableAreRefusedWithoutWriting() = runBlocking {
        setUp()
        assertRefusedAndUnwritten("UNREVIEWED, REOPEN") { writer.review("x", ReviewDecision.REOPEN) }
        assertRefusedAndUnwritten("CLARIFICATION_NEEDED, CONFIRM") { writer.review("c", ReviewDecision.CONFIRM) }
        assertRefusedAndUnwritten("CLARIFICATION_NEEDED, REOPEN") { writer.review("c", ReviewDecision.REOPEN) }
        writer.review("c", ReviewDecision.REJECT)
        assertRefusedAndUnwritten("REJECTED candidates, CONFIRM") { writer.review("c", ReviewDecision.CONFIRM) }
        assertRefusedAndUnwritten("REJECTED, REJECT") { writer.review("c", ReviewDecision.REJECT) }
        writer.review("x", ReviewDecision.CONFIRM)
        assertRefusedAndUnwritten("CONFIRMED, CONFIRM") { writer.review("x", ReviewDecision.CONFIRM) }
        marker.markForSpan("a-s1", StaleReason.SPAN_CORRECTED)
        assertRefusedAndUnwritten("STALE, REJECT") { writer.review("x", ReviewDecision.REJECT) }
        assertRefusedAndUnwritten("STALE, CONFIRM") { writer.review("x", ReviewDecision.CONFIRM) }
        assertRefusedAndUnwritten("STALE, REOPEN") { writer.review("x", ReviewDecision.REOPEN) }
    }

    @Test
    fun aStatusCompareAndSetWithAStaleFromStatusMatchesNoRow() = runBlocking {
        setUp()
        val stale = dao.setStatus("x", "CONFIRMED", "REJECTED")
        assertEquals("from CONFIRMED, but x is UNREVIEWED: zero rows", 0, stale)
        val status = host.query("SELECT status, staleReason FROM fact_revisions WHERE id = 'x'").single()
        assertEquals(listOf<Any?>("UNREVIEWED", null), status)
        assertEquals("the matching from-status updates one row", 1, dao.setStatus("x", "UNREVIEWED", "REJECTED"))
    }
}
