package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/**
 * A way to flag anything a model wrote as wrong or inappropriate. One tap opens two choices; the flag is
 * stored and the person is told it was received.
 */
@Composable
fun ReportControl(onReport: (reason: String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    when {
        done -> Label("Reported. Thank you.", modifier.semantics { liveRegion = LiveRegionMode.Polite }, bright = true)
        !open -> TextAction("Report", modifier) { open = true }
        else -> Row(modifier) {
            TextAction("Wrong") { onReport("wrong"); done = true }
            TextAction("Inappropriate") { onReport("inappropriate"); done = true }
        }
    }
}
