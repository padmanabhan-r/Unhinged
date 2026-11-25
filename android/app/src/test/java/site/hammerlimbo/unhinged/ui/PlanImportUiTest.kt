package site.hammerlimbo.unhinged.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.PlanDay
import site.hammerlimbo.unhinged.core.PlannedLift

/** A plan being read, and the plan that was read, each come into view when they appear, as on the web. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class PlanImportUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** [content] far below the fold of a scrolling page, as the import sits under "Change the plan". */
    private fun belowTheFold(scroll: ScrollState, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = true
        compose.setContent {
            Column(Modifier.height(600.dp).verticalScroll(scroll)) {
                Spacer(Modifier.height(2000.dp))
                content()
                Spacer(Modifier.height(800.dp))
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `the wait comes into view the moment a file is picked`() {
        val scroll = ScrollState(0)
        belowTheFold(scroll) { ReadingCard(pdf = true, name = "plan.pdf") }
        assertTrue(scroll.value > 0)
        compose.onNodeWithText("A PDF takes about ten seconds.").assertIsDisplayed()
    }

    @Test
    fun `the plan that was read comes into view to be checked`() {
        val scroll = ScrollState(0)
        val plan = Plan("p", "2026-11-25T06:00:00Z", "Upper / Lower", "pdf", listOf(PlanDay("Upper", listOf(PlannedLift("Bench press", Group.PUSH, 4, 8)))))
        belowTheFold(scroll) { PlanBox(null, reading = null, online = true, onSave = {}, onRemove = {}, onReport = null, review = plan, inline = true) }
        assertTrue(scroll.value > 0)
        compose.onNodeWithText("Upper / Lower").assertIsDisplayed()
    }
}
