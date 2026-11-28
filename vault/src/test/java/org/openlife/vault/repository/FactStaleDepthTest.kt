package org.openlife.vault.repository

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.openlife.vault.facts.FactLimits
import org.openlife.vault.facts.StaleReason
import org.openlife.vault.storage.DependencyNode
import org.openlife.vault.storage.FactHost
import org.openlife.vault.storage.HostFactDao
import org.openlife.vault.storage.HostSqlite

/**
 * C2-R19 depth bound. The C2 triggers admit only one BASIS hop (C2-R18: a
 * BASIS edge points from a USER revision to a non-USER one), so no database
 * built through the triggers reaches the bound. The chain here is served by a
 * stub over [HostFactDao]; the stale traversal itself is the production code.
 */
class FactStaleDepthTest {
    private val host = HostSqlite()

    init {
        FactHost.fresh(host)
    }

    @After
    fun close() = host.close()

    /** A dependency chain r0 <- r1 <- ... <- r(length - 1), entered from span `s` of Source `a`. */
    private fun chain(length: Int) = object : HostFactDao(host) {
        override suspend fun sourceOfSpan(spanId: String): String? = "a"

        override suspend fun dependentsOfSpan(spanId: String): List<DependencyNode> = listOf(node(0))

        override suspend fun dependentsOf(kind: String, ids: List<String>): List<DependencyNode> =
            ids.map { it.drop(1).toInt() + 1 }.filter { it < length }.map { node(it) }

        private fun node(index: Int) = DependencyNode("FACT_REVISION", "r$index")
    }

    @Test
    fun aChainWithinTheBoundIsWalkedToItsEnd() {
        val marked = runBlocking {
            FactStaleMarker(chain(10), clock = { 1L }).markForSpan("s", StaleReason.SPAN_CORRECTED)
        }
        assertEquals("no revision row exists for the stub nodes", 0, marked)
    }

    @Test
    fun aChainDeeperThanTheBoundIsRefusedNotTruncated() {
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                FactStaleMarker(chain(FactLimits.MAX_TRAVERSAL_DEPTH + 5), clock = { 1L })
                    .markForSpan("s", StaleReason.SPAN_CORRECTED)
            }
        }
        assertEquals("dependency chain exceeds the traversal depth", error.message)
    }
}
