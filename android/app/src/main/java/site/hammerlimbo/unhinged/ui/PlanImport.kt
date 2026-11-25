package site.hammerlimbo.unhinged.ui

import android.animation.ValueAnimator
import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.core.MAX_PDF_BYTES
import site.hammerlimbo.unhinged.core.MAX_SIDE
import site.hammerlimbo.unhinged.core.Picked
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.kindOf
import site.hammerlimbo.unhinged.core.nextPlanDay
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
    /** The lifts of the session coming up, so the plan in use opens on the day it follows. */
    next: List<PlannedLift>? = null,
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
            Days(p, all = true)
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
                val open = remember(plan, next) { next?.let { nextPlanDay(plan, it) } ?: -1 }
                Days(plan, open = open)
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

private val DayName = Type.label.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.W800, letterSpacing = 0.08.em, color = Ink.porcelain)
private val DayCount = Type.label.copy(letterSpacing = 0.06.em)
private val LiftName = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 22.sp, color = Ink.porcelain)
private val LiftWork = Type.work.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W700, letterSpacing = 0.em, color = Ink.porcelain2)

/**
 * A plan a day at a time: each day is a row that opens to its lifts, one to a row. Every day starts open when
 * [all] (a plan just read, to be checked against the page); otherwise only day [open], the one the coming session
 * follows, or the only day there is. Each can be opened and closed by tapping its name.
 */
@Composable
private fun Days(plan: Plan, all: Boolean = false, open: Int = -1) {
    // With animations off on the phone, a day opens and its chevron turns at once.
    val reduced = remember { !ValueAnimator.areAnimatorsEnabled() }
    Column(Modifier.fillMaxWidth()) {
        plan.days.forEachIndexed { i, d ->
            val start = all || i == open || (open == -1 && plan.days.size == 1)
            var shown by remember(plan.id, i, start) { mutableStateOf(start) }
            val turn by animateFloatAsState(if (shown) 90f else 0f, if (reduced) snap() else tween(200, easing = Out), label = "chevron")
            val last = i == plan.days.lastIndex
            Column(
                Modifier.fillMaxWidth().topRule().then(
                    if (last) Modifier.drawBehind { drawRect(Ink.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) } else Modifier,
                ),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .press(sink = 0.99f) { shown = !shown }
                        .semantics { stateDescription = if (shown) "Open" else "Closed" }
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BasicText(caps(d.name), Modifier.weight(1f), style = DayName)
                    BasicText(caps("${d.lifts.size} ${if (d.lifts.size == 1) "lift" else "lifts"}"), style = DayCount)
                    Icon(Icons.right, Ink.porcelain2, 16.dp, stroke = 3f, modifier = Modifier.padding(end = 2.dp).rotate(turn))
                }
                AnimatedVisibility(
                    shown,
                    enter = if (reduced) EnterTransition.None else expandVertically(tween(240, easing = Out)) + fadeIn(tween(240, easing = Out)),
                    exit = if (reduced) ExitTransition.None else shrinkVertically(tween(200, easing = Out)) + fadeOut(tween(160)),
                ) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        d.lifts.forEachIndexed { j, l ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .drawBehind {
                                        // A strength-red edge down every row, and a hairline between rows.
                                        drawRect(Ink.strength, size = Size(3.dp.toPx(), size.height))
                                        if (j > 0) drawRect(Ink.rule, size = Size(size.width, 1.dp.toPx()))
                                    }
                                    .padding(start = 15.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BasicText(l.name, Modifier.weight(1f).alignByBaseline(), style = LiftName)
                                BasicText(fmtWork(l.sets, l.reps, l.seconds), Modifier.alignByBaseline(), style = LiftWork, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}
