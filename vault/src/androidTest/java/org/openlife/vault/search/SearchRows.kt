package org.openlife.vault.search

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * P2-08 test rows written straight into the encrypted vault, shared by [SearchRepositoryTest] and
 * [SearchTimingTest]. Each method is the SQL that a Source, an OCR reading, a span or a correction
 * needs; the search triggers index whatever these rows hold.
 */
internal class SearchRows(private val sql: SupportSQLiteDatabase) {
    private var clock = 1L

    /** A monotonically increasing value for the timestamp columns. */
    fun nextClock(): Long = clock++

    fun source(id: String, state: String = "READY") {
        if (state == "READY") {
            sql.execSQL(
                "INSERT INTO sources(id, state, importedAt, intakeKind, mimeType, byteCount, sha256, width, height, " +
                    "orientation, wrappedDek, artefactVersion) VALUES (?, 'READY', 1, 'SHARE', 'image/png', 10, X'01', " +
                    "10, 10, 'NORMAL', X'02', 1)",
                arrayOf<Any?>(id),
            )
        } else {
            sql.execSQL(
                "INSERT INTO sources(id, state, importedAt, intakeKind) VALUES (?, ?, 1, 'SHARE')",
                arrayOf<Any?>(id, state),
            )
        }
    }

    fun revision(id: String, sourceId: String, state: String = "READY", reviewState: String = "UNREVIEWED") {
        sql.execSQL(
            "INSERT INTO ocr_revisions(id, sourceId, state, engineId, modelVersion, orientation, sourceDigest, " +
                "startedAt, extractedAt, reviewState, failureReason, charCount, spanCount) " +
                "VALUES (?, ?, ?, 'test', '1', 'NORMAL', X'01', ?, ?, ?, NULL, 0, 0)",
            arrayOf<Any?>(id, sourceId, state, clock, clock++, reviewState),
        )
        // C2-R14: the first READY reading of a Source is its current reading; a later test moves it.
        if (state == "READY") {
            sql.execSQL(
                "UPDATE sources SET currentOcrRevisionId = ? WHERE id = ? AND currentOcrRevisionId IS NULL",
                arrayOf<Any?>(id, sourceId),
            )
        }
    }

    fun span(id: String, revisionId: String, ordinal: Int, text: String) {
        sql.execSQL(
            "INSERT INTO ocr_spans(id, revisionId, ordinal, text, confidence, coordinateSystem, `left`, top, `right`, " +
                "bottom) VALUES (?, ?, ?, ?, NULL, 'SOURCE_PIXELS', 1, 1, 5, 5)",
            arrayOf<Any?>(id, revisionId, ordinal, text),
        )
    }

    fun correction(id: String, revisionId: String, spanId: String?, text: String) {
        sql.execSQL(
            "INSERT INTO ocr_user_revisions(id, revisionId, spanId, correctedText, createdAt, actor) " +
                "VALUES (?, ?, ?, ?, ?, 'USER')",
            arrayOf<Any?>(id, revisionId, spanId, text, nextClock()),
        )
    }
}
