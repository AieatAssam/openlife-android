package org.openlife.app.a11y

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult

/**
 * Clipped-text rule shared by [AccessibilityRule] and the large-font tests
 * (ruling on docs/verification/a11y-device-fixes-2026-11-28.md).
 *
 * `TextLayoutResult.didOverflowWidth` is not usable: in ui-text 1.13.0 a
 * single-line text is laid out at its max constraint but reports the size of
 * the text, so every narrower single-line text is flagged.
 */
fun TextLayoutResult.isTruncated(): Boolean {
    if (lineCount == 0) return false
    val lines = 0 until lineCount
    // Line width, so alignment does not matter.
    val widest = lines.maxOf { getLineRight(it) - getLineLeft(it) }
    val ellipsized = lines.any { isLineEllipsized(it) }
    val tooWide = widest > size.width + 0.5f
    // Exceeded maxLines, or a box shorter than the text.
    return didOverflowHeight || ellipsized || tooWide
}

/**
 * True when an ancestor clips this node: its bounds in the root are smaller
 * than its size. A node under a scrolling ancestor is not flagged, because
 * scrolling reveals the rest of it.
 */
fun SemanticsNode.isClippedByParent(): Boolean {
    val scrolls = generateSequence(parent) { it.parent }.any {
        it.config.contains(SemanticsProperties.VerticalScrollAxisRange) ||
            it.config.contains(SemanticsProperties.HorizontalScrollAxisRange)
    }
    val bounds = boundsInRoot // clipped by ancestors; size is not
    val narrower = bounds.width + 1f < size.width
    val shorter = bounds.height + 1f < size.height
    return !scrolls && !bounds.isEmpty && (narrower || shorter)
}

/** The layouts of this node (empty for a node with no text layout). */
fun SemanticsNode.textLayouts(): List<TextLayoutResult> {
    val layouts = mutableListOf<TextLayoutResult>()
    config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    return layouts
}

/**
 * A text node is clipped if one of its layouts is truncated, or an ancestor
 * clips it. A node with no text layout is never flagged.
 */
fun SemanticsNode.isClippedText(): Boolean {
    val layouts = textLayouts()
    if (layouts.isEmpty()) return false
    val truncated = layouts.any { it.isTruncated() }
    return truncated || isClippedByParent()
}

/** Measured values for a failure message. */
fun SemanticsNode.describeClip(): String {
    val layouts = textLayouts().joinToString("; ") { layout ->
        val lines = 0 until layout.lineCount
        val widest = if (layout.lineCount == 0) {
            0f
        } else {
            lines.maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
        }
        val ellipsized = lines.any { layout.isLineEllipsized(it) }
        val shownEnd = if (layout.lineCount == 0) 0 else layout.getLineEnd(layout.lineCount - 1)
        "lines=${layout.lineCount} heightOverflow=${layout.didOverflowHeight} ellipsized=$ellipsized " +
            "widest=$widest layoutSize=${layout.size} widthOverflow=${layout.didOverflowWidth} " +
            "shownEnd=$shownEnd textLength=${layout.layoutInput.text.length}"
    }
    return "bounds=$boundsInRoot size=$size clippedByParent=${isClippedByParent()} [$layouts]"
}
