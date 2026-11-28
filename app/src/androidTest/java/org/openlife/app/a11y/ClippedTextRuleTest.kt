package org.openlife.app.a11y

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.then
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fixture for the shared clipped-text rule ([isClippedText]) at 200 % font
 * scale on a 320 dp wide window. Each case states what the rule must (or
 * must not) flag; the measured values are in the failure message.
 */
@RunWith(AndroidJUnit4::class)
class ClippedTextRuleTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun ellipsizedSingleLineIsFlagged() = expectFlagged("a") {
        Text(LONG, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(80.dp).testTag("a"))
    }

    @Test
    fun unwrappedTextWiderThanItsBoxIsFlagged() = expectFlagged("b") {
        Text(LONG, softWrap = false, modifier = Modifier.width(80.dp).testTag("b"))
    }

    @Test
    fun textCutByMaxLinesIsFlagged() = expectFlagged("c") {
        // LONG fits in two lines at this width (measured: shownEnd == textLength), so it is not cut.
        Text(LONG_CUT_BY_TWO_LINES, maxLines = 2, modifier = Modifier.testTag("c"))
    }

    @Test
    fun textClippedByAShortBoxIsFlagged() = expectFlagged("d") {
        Box(Modifier.size(80.dp, 20.dp).clipToBounds()) {
            Text(LONG, Modifier.wrapContentSize(unbounded = true).testTag("d"))
        }
    }

    @Test
    fun shortSingleLineTextIsNotFlagged() = expectNotFlagged("n1") {
        Text("Verifying…", modifier = Modifier.testTag("n1"))
    }

    @Test
    fun centredShortTextIsNotFlagged() = expectNotFlagged("n2") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Centred", modifier = Modifier.testTag("n2"))
        }
    }

    /** Probe for the unverified claim: a partly scrolled-off item in a lazy list is under a scrolling ancestor. */
    @Test
    fun partlyScrolledLazyItemIsNotFlagged() = expectNotFlagged("n3") {
        LazyColumn(Modifier.size(200.dp, 60.dp)) {
            items(3) { index ->
                Text(LONG, modifier = Modifier.testTag(if (index == 0) "n3" else "n3-other"))
            }
        }
    }

    /** Probe for the unverified claim: trailing whitespace does not count as width overflow. */
    @Test
    fun trailingWhitespaceIsNotFlagged() = expectNotFlagged("n4") {
        Text("Verifying…" + " ".repeat(40), modifier = Modifier.testTag("n4"))
    }

    /**
     * Probe only (logged, not asserted): trailing spaces widen the measured line in a narrow box.
     * The measured line decides whether the rule over-flags a text that is fully visible.
     */
    @Test
    fun trailingWhitespaceInNarrowBoxProbe() {
        show {
            Text("Verifying…" + " ".repeat(40), modifier = Modifier.width(80.dp).testTag("n5"))
        }
        val node = nodeWithTag("n5")
        Log.i(TAG, "n5 probe flagged=${node.isClippedText()} ${node.describeClip()}")
    }

    private fun expectFlagged(tag: String, content: @Composable () -> Unit) {
        show(content)
        val node = nodeWithTag(tag)
        Log.i(TAG, "$tag flagged=${node.isClippedText()} ${node.describeClip()}")
        assertTrue("$tag must be flagged: ${node.describeClip()}", node.isClippedText())
    }

    private fun expectNotFlagged(tag: String, content: @Composable () -> Unit) {
        show(content)
        val node = nodeWithTag(tag)
        Log.i(TAG, "$tag flagged=${node.isClippedText()} ${node.describeClip()}")
        assertTrue("$tag must not be flagged: ${node.describeClip()}", !node.isClippedText())
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            val config = DeviceConfigurationOverride.FontScale(2f) then
                DeviceConfigurationOverride.ForcedSize(DpSize(320.dp, 640.dp))
            DeviceConfigurationOverride(config) {
                Box(Modifier.fillMaxWidth()) { content() }
            }
        }
        composeRule.waitForIdle()
    }

    private fun nodeWithTag(tag: String): SemanticsNode {
        composeRule.waitForIdle()
        return composeRule.onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode()
    }

    private companion object {
        const val TAG = "ClippedTextRule"
        const val LONG = "Synthetic appointment confirmation reference 0042 for the clinic on the third floor, " +
            "bring the printed letter and the reference number"
        const val LONG_CUT_BY_TWO_LINES = "$LONG. $LONG. $LONG."
    }
}
