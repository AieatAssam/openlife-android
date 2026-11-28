package org.openlife.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import org.openlife.app.R
import org.openlife.vault.storage.VaultUnavailableCause

/**
 * P1-18 (lost database): the state DATABASE_MISSING, with a surviving key and
 * surviving artefacts, must show its own explanation, not a generic one. The
 * screen renders [explanationString] for the cause it is given.
 */
class VaultUnavailableExplanationTest {
    @Test
    fun databaseMissingShowsTheLostDatabaseExplanation() {
        assertEquals(
            R.string.vault_unavailable_database_missing,
            VaultUnavailableCause.DATABASE_MISSING.explanationString(),
        )
    }

    @Test
    fun everyCauseHasItsOwnExplanation() {
        val explanations = VaultUnavailableCause.entries.map { it.explanationString() }
        assertEquals(explanations.size, explanations.toSet().size)
    }
}
