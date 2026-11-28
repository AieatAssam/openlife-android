package org.openlife.vault.search

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import java.util.Random
import java.util.UUID
import kotlin.math.ceil
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.openlife.vault.repository.SearchRepository
import org.openlife.vault.storage.OpenLifeDatabase
import org.openlife.vault.storage.OpenLifeDatabaseFactory
import org.openlife.vault.storage.VaultPaths
import org.openlife.vault.testing.OptInHarness
import org.openlife.vault.testing.OptInHarnessRunner

/**
 * P2-08 acceptance measurement: search latency over 500 OCR spans in the encrypted vault, measured
 * through [SearchRepository.search] including the result linking. Opt-in with
 * `-Pandroid.testInstrumentationRunnerArguments.p208Timing=true`; the numbers go to logcat under the
 * tag `P208Timing` and into docs/verification. Without that argument the test is reported ignored.
 *
 * The rows are synthetic: a fixed-seed generator writes 10 Sources of 50 spans. Three query shapes
 * (one term, two terms, a prefix) run one warm-up each, then 20 measured runs in rotation. Only the
 * shape index is logged, never the query text. The one assertion is the acceptance threshold: p95
 * under [THRESHOLD_MS]. Each measured hit must carry a span id, so a fast empty result cannot pass.
 */
@RunWith(OptInHarnessRunner::class)
@OptInHarness("p208Timing")
class SearchTimingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "p208-timing-${UUID.randomUUID()}"
    private lateinit var db: OpenLifeDatabase

    @Before
    fun setUp() {
        db = OpenLifeDatabaseFactory.create(
            context = context,
            paths = VaultPaths(context),
            databaseSecret = ByteArray(32) { 9 },
            databasePath = context.getDatabasePath(name).absolutePath,
        )
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun searchLatencyWithFiveHundredSpans(): Unit = runBlocking {
        val sql = db.openHelper.writableDatabase
        val rows = SearchRows(sql)
        val random = Random(SEED)
        sql.beginTransaction()
        try {
            repeat(SOURCES) { source ->
                val sourceId = UUID(SOURCE_BASE, source.toLong()).toString()
                val revisionId = UUID(REVISION_BASE, source.toLong()).toString()
                rows.source(sourceId)
                rows.revision(revisionId, sourceId)
                repeat(SPANS_PER_SOURCE) { ordinal ->
                    val index = source * SPANS_PER_SOURCE + ordinal
                    rows.span(UUID(SPAN_BASE, index.toLong()).toString(), revisionId, ordinal, sentence(random, index))
                }
            }
            sql.setTransactionSuccessful()
        } finally {
            sql.endTransaction()
        }
        sql.query("SELECT COUNT(*) FROM ocr_spans").use {
            assertTrue(it.moveToFirst())
            assertEquals(SPAN_COUNT, it.getInt(0))
        }

        val repository = SearchRepository(db.searchDao())
        // Warm-up, not measured: one run of each query shape.
        QUERIES.forEach { repository.search(it).first() }

        val nanos = LongArray(RUNS)
        for (run in 0 until RUNS) {
            val shape = run % QUERIES.size
            val start = System.nanoTime()
            val hits = repository.search(QUERIES[shape]).first()
            nanos[run] = System.nanoTime() - start
            assertTrue("shape $shape has hits", hits.isNotEmpty())
            assertTrue("shape $shape hits all link to a span", hits.all { it.spanId != null })
        }

        val ms = nanos.map { it / NANOS_PER_MS }
        val sorted = ms.sorted()
        val median = (sorted[RUNS / 2 - 1] + sorted[RUNS / 2]) / 2
        // Nearest-rank p95 over the 20 runs: the ceil(0.95 * 20) = 19th value.
        val p95 = sorted[ceil(P95 * RUNS).toInt() - 1]
        Log.i(
            TAG,
            String.format(
                Locale.ROOT,
                "spans=%d sources=%d runs=%d minMs=%.2f medianMs=%.2f p95Ms=%.2f maxMs=%.2f runsMs=%s",
                SPAN_COUNT, SOURCES, RUNS, sorted.first(), median, p95, sorted.last(),
                ms.joinToString(prefix = "[", postfix = "]") { String.format(Locale.ROOT, "%.2f", it) },
            ),
        )
        assertTrue("p95 $p95 ms is not under $THRESHOLD_MS ms", p95 < THRESHOLD_MS)
    }

    /** Two or three syllables of synthetic letters; the first two words of every span are fixed markers. */
    private fun sentence(random: Random, index: Int): String {
        val words = MutableList(WORDS_PER_SPAN) { syllableWord(random) }
        if (index % 10 == 0) words[0] = MARKER_SINGLE
        if (index % 20 == 0) words[1] = MARKER_PAIR
        return words.joinToString(" ")
    }

    private fun syllableWord(random: Random): String = buildString {
        repeat(2 + random.nextInt(2)) {
            append(CONSONANTS[random.nextInt(CONSONANTS.length)])
            append(VOWELS[random.nextInt(VOWELS.length)])
        }
    }

    private companion object {
        const val TAG = "P208Timing"
        const val SEED = 208L
        const val SOURCES = 10
        const val SPANS_PER_SOURCE = 50
        const val SPAN_COUNT = SOURCES * SPANS_PER_SOURCE
        const val WORDS_PER_SPAN = 8
        const val RUNS = 20
        const val P95 = 0.95
        const val THRESHOLD_MS = 200.0
        const val NANOS_PER_MS = 1_000_000.0
        const val CONSONANTS = "bdfgklmnprstv"
        const val VOWELS = "aeiou"
        const val MARKER_SINGLE = "ledger"
        const val MARKER_PAIR = "harbour"
        const val SOURCE_BASE = 0x5000_0000_0000_0000L
        const val REVISION_BASE = 0x5100_0000_0000_0000L
        const val SPAN_BASE = 0x5200_0000_0000_0000L
        val QUERIES = listOf(MARKER_SINGLE, "$MARKER_SINGLE $MARKER_PAIR", "ledg")
    }
}
