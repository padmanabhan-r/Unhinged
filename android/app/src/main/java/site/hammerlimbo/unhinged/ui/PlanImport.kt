package site.hammerlimbo.unhinged.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.core.MAX_PDF_BYTES
import site.hammerlimbo.unhinged.core.MAX_SIDE
import site.hammerlimbo.unhinged.core.Picked
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.kindOf
import site.hammerlimbo.unhinged.core.planLines
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.UUID

private sealed interface Import {
    data object Idle : Import
    data object Reading : Import
    data class Review(val plan: Plan) : Import
    data class Failed(val text: String) : Import
}

private val QUOTA = site.hammerlimbo.unhinged.core.QUOTA_ERROR

/** The file's name and size, as the system reports them. */
private fun describe(resolver: ContentResolver, uri: Uri): Pair<String?, Long> =
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) to (if (c.isNull(1)) 0L else c.getLong(1)) else null
        }
    }.getOrNull() ?: (null to 0L)

/** A photo shrunk so its longest side is at most MAX_SIDE, as a JPEG. Turned the right way up where the phone can tell. */
private fun photoToJpeg(resolver: ContentResolver, uri: Uri): ByteArray? {
    val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize(maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()))
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    }
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

/**
 * A training plan from a photo or a PDF. The picture or file goes to the cloud to be read; what comes back is
 * shown here to be checked, and is only stored when the person saves it. A saved plan is what each evening's
 * session then follows.
 */
@Composable
fun PlanBox(
    /** The plan in use, if there is one. */
    plan: Plan?,
    reading: ReadingModel?,
    online: Boolean,
    onSave: (Plan) -> Unit,
    onRemove: (Plan) -> Unit,
    onReport: ((Report) -> Unit)?,
    modifier: Modifier = Modifier,
    /** A plan just read, for rendering the check in a test. */
    review: Plan? = null,
    /**
     * Drawn as one of the buttons in Plan's "Change the plan" block: the import button, or the plan in use with
     * Replace and Remove, and the privacy note, with no card or introduction of its own.
     */
    inline: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<Import>(review?.let { Import.Review(it) } ?: Import.Idle) }

    suspend fun read(uri: Uri) {
        val resolver = context.contentResolver
        val (name, size) = describe(resolver, uri)
        val kind = kindOf(resolver.getType(uri), name, size)
        if (kind is Picked.No) {
            state = Import.Failed(kind.why)
            return
        }
        if (!online) {
            state = Import.Failed("Reading a plan needs a connection. Try again when you are online.")
            return
        }
        state = Import.Reading
        state = try {
            val pdf = (kind as Picked.As).from == "pdf"
            val bytes = withContext(Dispatchers.IO) {
                if (pdf) resolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size <= MAX_PDF_BYTES } else photoToJpeg(resolver, uri)
            }
            val found = bytes?.let { reading?.importPlan(it, if (pdf) "application/pdf" else "image/jpeg") }
            if (found != null) Import.Review(found) else Import.Failed("Could not find a training plan in that. Try a clearer photo of the page.")
        } catch (e: Exception) {
            // What failed, for logcat: the kind of error and its message, never the file.
            android.util.Log.w("UnhingedImport", "plan import failed: $e", e)
            Import.Failed(if (QUOTA.containsMatchIn(e.toString())) "The free cloud allowance is used up for now. It resets daily." else "Could not read that just now. Try again in a moment.")
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { read(uri) } }

    Column(if (inline) modifier.fillMaxWidth() else modifier.fillMaxWidth().card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(if (inline) 8.dp else 10.dp)) {
        val s = state
        if (s is Import.Review) {
            val p = s.plan
            val what = if (p.from == "pdf") "PDF" else "photo"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(if (LocalShowWhere.current) "Read in the cloud from your $what" else "Read from your $what", Modifier.weight(1f), bright = true)
                if (onReport != null) ReportControl({ reason ->
                    onReport(Report(UUID.randomUUID().toString(), Instant.now().toString(), "plan", reason, "A $what of a plan", (listOf(p.title) + planLines(p)).joinToString("; "), "cloud"))
                })
            }
            BasicText(p.title, Modifier.semantics { heading() }, style = Type.heading)
            Days(p)
            BasicText("Check it against the page. Weights are not taken from it: yours come from what you log.", style = Type.small.copy(color = Ink.porcelain2))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Save this plan", filled = true) {
                    onSave(p)
                    state = Import.Idle
                }
                Btn("Discard") { state = Import.Idle }
            }
            return@Column
        }
        val pick = { picker.launch(arrayOf("image/*", "application/pdf")) }
        if (plan != null) {
            Column(if (inline) Modifier.fillMaxWidth().card().padding(14.dp) else Modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText("Your plan: ${plan.title}", Modifier.semantics { heading() }, style = Type.heading)
                Days(plan)
                BasicText("Each evening’s session follows it.", style = Type.small.copy(color = Ink.porcelain2))
            }
        } else if (!inline) {
            BasicText("Have a plan on paper or as a PDF? Import it, and each evening’s session follows it.", style = Type.body)
        }
        if (s is Import.Reading) {
            Label(if (LocalShowWhere.current) "Reading your plan in the cloud" else "Reading your plan", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, bright = true)
        } else if (inline && plan == null) {
            Btn("Import a plan (photo or PDF)", Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = pick)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn(if (plan != null) "Replace it" else "Import a plan", onClick = pick)
                if (plan != null) Btn("Remove it") { onRemove(plan) }
            }
        }
        if (s is Import.Failed) BasicText(s.text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body.copy(color = Ink.strength))
        BasicText("The photo or PDF is sent to the cloud to be read, and is not kept. Pick one with nothing personal on it.", style = Type.small.copy(color = Ink.porcelain2))
    }
}

@Composable
private fun Days(plan: Plan) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (d in plan.days) {
            Column {
                Label(d.name)
                BasicText(d.lifts.joinToString(", ") { "${it.name} ${fmtWork(it.sets, it.reps, it.seconds)}" }, style = Type.body.copy(color = Ink.porcelain, fontWeight = FontWeight.W500))
            }
        }
    }
}
