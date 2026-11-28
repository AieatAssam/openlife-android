package org.openlife.vault.storage

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * C2-R52 boundary (P3-02): the UI never touches a DAO, and the fact and OCR
 * write methods are called only from the repository bodies that own them
 * (FactRepository's and FactExtractionRepository's helpers, and OcrRepository
 * for the OCR side). Reads the sources of the vault and app modules; run with
 * `--rerun` after a comment-only change, since Gradle does not track these
 * files as the test's inputs.
 */
class FactWriteBoundaryTest {
    private val vaultSources = File("src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }
    private val appSources = File("../app/src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }

    @Test
    fun theAppNeverNamesADao() {
        val offenders = appSources.filter { DAO_NAME.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals("the UI never touches DAOs (C2-R52)", emptyList<String>(), offenders)
    }

    @Test
    fun onlyTheRepositoryBodiesWriteFactAndOcrRows() {
        val offenders = (vaultSources.toList() + appSources.toList())
            .filter { it.name !in OWNERS && WRITE_CALL.containsMatchIn(it.readText()) }
            .map { it.name }
        assertEquals(
            "only FactRepository, FactExtractionRepository and OcrRepository write these rows (C2-R52)",
            emptyList<String>(),
            offenders,
        )
    }

    private companion object {
        /** FactWriter and FactStaleMarker serve FactRepository; FactExtractionCore serves FactExtractionRepository. */
        val OWNERS = setOf("FactWriter.kt", "FactStaleMarker.kt", "FactExtractionCore.kt", "OcrRepository.kt")

        val DAO_NAME = Regex("\\w*Dao\\b")

        val WRITE_CALL = Regex(
            "\\.(insertFact|insertRevision|insertEvidence|appendReviewEvent|moveCurrentRevision|" +
                "setStatus|markStale|bumpFactInputEpoch|insertRun)\\(",
        )
    }
}
