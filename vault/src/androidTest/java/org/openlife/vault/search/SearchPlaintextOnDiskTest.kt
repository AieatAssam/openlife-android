package org.openlife.vault.search

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.util.Random
import java.util.UUID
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

/**
 * P2-08 acceptance: "no plaintext outside the database". Search text is written through the encrypted
 * vault, searched, and the database is closed. Then every regular file the app can reach (data
 * directory, external cache and external files) is read as bytes and searched for each marker in UTF-8,
 * UTF-16LE and UTF-16BE. The markers are random ASCII letters from a fixed-seed [Random]; they are not
 * document text. A failure names only the relative path and the encoding, never the bytes or the marker.
 */
@RunWith(AndroidJUnit4::class)
class SearchPlaintextOnDiskTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "p208-plaintext-${UUID.randomUUID()}"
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
        OpenLifeDatabaseFactory.close(db)
        context.deleteDatabase(name)
    }

    /** Sanity leg: the scanner must find a marker planted in the cache directory in all three encodings. */
    @Test
    fun theScannerFindsAMarkerPlantedInTheCacheDirectory() {
        val marker = markers().first()
        val file = File(context.cacheDir, "p208-scanner-sanity-${UUID.randomUUID()}.bin")
        try {
            file.writeBytes(needles(marker).fold(ByteArray(0)) { acc, needle -> acc + needle.bytes })
            val found = scan(file, markers().flatMap { needles(it) })
            assertEquals(setOf(UTF_8, UTF_16LE, UTF_16BE), found.toSet())
        } finally {
            file.delete()
        }
    }

    @Test
    fun noSearchTextAppearsInAnyReachableFile() = runBlocking {
        val (first, second, third) = markers()
        val sql = db.openHelper.writableDatabase
        val rows = SearchRows(sql)
        rows.source(A)
        rows.revision(RA, A)
        rows.span(S1, RA, 0, "$first ledger notes")
        rows.span(S2, RA, 1, "$second reception desk")
        rows.correction(C1, RA, S2, "$third corrected")

        val repository = SearchRepository(db.searchDao())
        listOf(first, second, third).forEach { marker ->
            assertTrue("exact search hits the planted span", repository.search(marker).first().isNotEmpty())
        }
        assertTrue("prefix search hits", repository.search(first.take(PREFIX_LENGTH)).first().isNotEmpty())
        assertTrue("correction search hits", repository.search(third).first().any { it.isCorrection })

        sql.query("PRAGMA journal_mode").use {
            assertTrue(it.moveToFirst())
            Log.i(TAG, "journal_mode=${it.getString(0)}")
        }
        val needles = markers().flatMap { needles(it) }
        // SQLite removes -wal and -shm on the last clean close, so the live sidecars are scanned before close.
        val sidecars = sidecarsPresent()
        Log.i(TAG, "sidecars before close=${sidecars.map { it.name.removePrefix(name) }}")
        val liveHits = sidecars.flatMap { file -> scan(file, needles).map { "databases/${file.name} ($it)" } }
        OpenLifeDatabaseFactory.close(db)

        val roots = listOf(
            "data" to context.dataDir,
            "external-cache" to context.externalCacheDir,
            "external-files" to context.getExternalFilesDir(null),
        ).mapNotNull { (label, root) -> root?.let { label to it } }
        val files = roots.flatMap { (label, root) ->
            reachableFiles(root).map { "$label/${it.relativeTo(root).path}" to it }
        }
        Log.i(TAG, "roots=${roots.map { it.first }} scanned files=${files.size} dirs=${presentDirectories()}")
        assertTrue("the database file was reached", files.any { (_, file) -> file.name == name })

        val hits = liveHits + files.flatMap { (path, file) -> scan(file, needles).map { "$path ($it)" } }
        assertTrue("plaintext search text found in: ${hits.joinToString("; ")}", hits.isEmpty())
    }

    private fun reachableFiles(root: File): List<File> =
        root.walkTopDown()
            .onEnter { !isLink(it) }
            .filter { it.isFile && !isLink(it) }
            .toList()

    private fun isLink(file: File): Boolean = Files.isSymbolicLink(file.toPath())

    private fun presentDirectories(): List<String> =
        KNOWN_DIRECTORIES.filter { File(context.dataDir, it).isDirectory }

    private fun sidecarsPresent(): List<File> {
        val database = context.getDatabasePath(name).path
        return listOf("", "-wal", "-shm", "-journal").map { File(database + it) }.filter { it.exists() }
    }

    /** Returns the encodings of every needle found in [file]. */
    private fun scan(file: File, needles: List<Needle>): List<String> {
        val bytes = file.readBytes()
        return needles.filter { bytes.containsBytes(it.bytes) }.map { it.encoding }.distinct()
    }

    private fun needles(marker: String): List<Needle> = listOf(
        Needle(UTF_8, marker.toByteArray(Charsets.UTF_8)),
        Needle(UTF_16LE, marker.toByteArray(Charsets.UTF_16LE)),
        Needle(UTF_16BE, marker.toByteArray(Charsets.UTF_16BE)),
    )

    private fun ByteArray.containsBytes(needle: ByteArray): Boolean {
        for (start in 0..size - needle.size) {
            var offset = 0
            while (offset < needle.size && this[start + offset] == needle[offset]) offset++
            if (offset == needle.size) return true
        }
        return false
    }

    private data class Needle(val encoding: String, val bytes: ByteArray)

    private companion object {
        const val TAG = "P208Plaintext"
        const val SEED = 208L
        const val MARKER_COUNT = 3
        const val MARKER_LENGTH = 16
        const val PREFIX_LENGTH = 8
        const val LETTERS = "abcdefghijklmnopqrstuvwxyz"
        const val UTF_8 = "UTF-8"
        const val UTF_16LE = "UTF-16LE"
        const val UTF_16BE = "UTF-16BE"
        val KNOWN_DIRECTORIES = listOf("databases", "files", "cache", "no_backup", "shared_prefs", "code_cache")
        const val A = "a0000000-0000-0000-0000-00000000000a"
        const val RA = "a1000000-0000-0000-0000-00000000000a"
        const val S1 = "51000000-0000-0000-0000-000000000001"
        const val S2 = "52000000-0000-0000-0000-000000000002"
        const val C1 = "c1000000-0000-0000-0000-000000000001"

        /** Deterministic: the same three markers on every run, drawn from a fixed-seed generator. */
        fun markers(): List<String> {
            val random = Random(SEED)
            return List(MARKER_COUNT) {
                buildString { repeat(MARKER_LENGTH) { append(LETTERS[random.nextInt(LETTERS.length)]) } }
            }
        }
    }
}
