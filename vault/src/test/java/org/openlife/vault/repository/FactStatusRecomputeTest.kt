package org.openlife.vault.repository

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openlife.vault.facts.FactOrigin
import org.openlife.vault.facts.FactStatusRules
import org.openlife.vault.facts.FactValue
import org.openlife.vault.facts.ReviewDecision
import org.openlife.vault.facts.StaleReason
import org.openlife.vault.storage.FactHost
import org.openlife.vault.storage.FactRows
import org.openlife.vault.storage.HostFactDao
import org.openlife.vault.storage.HostSqlite

/**
 * C2-R22 on host SQLite (production triggers and SQL): after every operation,
 * each revision's stored status equals [FactStatusRules.recompute] of its
 * initial status, its latest review event and its staleness.
 */
class FactStatusRecomputeTest {
    private val host = HostSqlite()
    private val rows = FactRows(host)
    private val dao = HostFactDao(host)
    private var now = 90_000L
    private val writer = FactWriter(dao, clock = { now++ })
    private val marker = FactStaleMarker(dao, clock = { now++ })

    @After
    fun close() = host.close()

    private val date = FactValue("{\"date\":\"2026-11-27\"}", "2026-11-27")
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

    /** Compares every revision of Source `a` with its recomputed status (C2-R22). */
    private fun assertEveryRevisionRecomputes(step: String) {
        val revisions = host.query(
            "SELECT r.id, r.origin, r.valueJson, r.canonicalText, r.status, r.staleReason " +
                "FROM fact_revisions r JOIN facts f ON f.id = r.factId WHERE f.sourceId = ? ORDER BY r.id",
            "a",
        )
        assertTrue("$step: the Source has revisions", revisions.isNotEmpty())
        revisions.forEach { row ->
            val id = row[0] as String
            val initial = FactStatusRules.initial(
                FactOrigin.valueOf(row[1] as String),
                FactValue(row[2] as String, row[3] as String).isCandidates,
            )
            val latest = host.query(
                "SELECT decision FROM review_events WHERE revisionId = ? ORDER BY sequence DESC LIMIT 1",
                id,
            ).singleOrNull()?.single()?.let { ReviewDecision.valueOf(it as String) }
            val stale = (row[5] as String?)?.let { StaleReason.valueOf(it) }
            val expected = FactStatusRules.recompute(initial, latest, stale)
            assertEquals("$step: status of $id is its recomputed status", expected.name, row[4])
        }
    }

    @Test
    fun everyRevisionEqualsItsRecomputedStatusAfterEveryOperation() = runBlocking {
        setUp()
        assertEveryRevisionRecomputes("setup")
        writer.review("x", ReviewDecision.CONFIRM)
        assertEveryRevisionRecomputes("x confirmed")
        writer.review("x", ReviewDecision.REJECT)
        assertEveryRevisionRecomputes("x rejected")
        writer.review("x", ReviewDecision.REOPEN)
        assertEveryRevisionRecomputes("x reopened to its initial status")
        writer.review("c", ReviewDecision.REJECT)
        assertEveryRevisionRecomputes("candidates rejected")
        writer.review("c", ReviewDecision.REOPEN)
        assertEveryRevisionRecomputes("candidates reopened to CLARIFICATION_NEEDED")
        val chosen = writer.clarify("c", FactValue("{\"date\":\"2026-04-03\"}", "2026-04-03")) as FactWrite.Written
        assertEveryRevisionRecomputes("candidates clarified by a USER revision")
        writer.correct("x", date)
        assertEveryRevisionRecomputes("x superseded by a correction")
        marker.markForSpan("a-s2", StaleReason.SPAN_CORRECTED)
        assertEveryRevisionRecomputes("span a-s2 corrected: c and its clarification stale")
        val refused = writer.review(chosen.revisionId, ReviewDecision.REJECT)
        assertTrue("a STALE revision accepts no review: $refused", refused is FactWrite.Refused)
        assertEveryRevisionRecomputes("refused review on a stale revision")
    }
}
