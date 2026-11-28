package org.openlife.vault.storage

/**
 * P1-18-R13: the compare-and-set statements of [SourceDao] and [OcrDao] as
 * constants, so the host SQLite tests run the statements Room runs (the same
 * pattern as [OcrPointerSql]). Each statement changes zero rows unless its
 * WHERE clause still sees the expected current state.
 */
object TransitionSql {
    /** Source state change; [SourceDao.transitionState]. */
    const val TRANSITION_STATE = "UPDATE sources SET state = :to WHERE id = :id AND state = :from"

    /** STAGED metadata commit; [SourceDao.updateStagedMetadata]. */
    const val UPDATE_STAGED_METADATA = """
        UPDATE sources SET mimeType = :mimeType, byteCount = :byteCount, sha256 = :sha256, width = :width,
            height = :height, orientation = :orientation, artefactVersion = :artefactVersion
        WHERE id = :id AND state = 'STAGED'
        """

    /** User content-kind label, READY only; [SourceDao.setUserContentKind]. */
    const val SET_USER_CONTENT_KIND =
        "UPDATE sources SET userContentKind = :kind, userContentKindAt = :at WHERE id = :id AND state = 'READY'"

    /** Removes a STAGED row only; [SourceDao.deleteStaged]. */
    const val DELETE_STAGED = "DELETE FROM sources WHERE id = :id AND state = 'STAGED'"

    /** RUNNING -> READY with counts; [OcrDao.completeRunning]. */
    const val COMPLETE_RUNNING = """
        UPDATE ocr_revisions SET state = 'READY', extractedAt = :extractedAt, charCount = :charCount,
            spanCount = :spanCount
        WHERE id = :id AND state = 'RUNNING'
        """

    /** RUNNING -> terminal state; [OcrDao.finishRunning]. */
    const val FINISH_RUNNING =
        "UPDATE ocr_revisions SET state = :state, failureReason = :reason WHERE id = :id AND state = 'RUNNING'"

    /** Review of a READY revision; [OcrDao.setReviewState]. */
    const val SET_REVIEW_STATE =
        "UPDATE ocr_revisions SET reviewState = :reviewState WHERE id = :id AND state = 'READY'"

    /** Startup sweep of RUNNING revisions; [OcrDao.markRunningStale]. */
    const val MARK_RUNNING_STALE =
        "UPDATE ocr_revisions SET state = 'STALE', failureReason = 'PROCESS_RESTART' WHERE state = 'RUNNING'"
}
