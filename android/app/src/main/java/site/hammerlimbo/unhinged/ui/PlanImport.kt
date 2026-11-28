package site.hammerlimbo.unhinged.ui

import android.animation.ValueAnimator
import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.delay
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
import site.hammerlimbo.unhinged.core.readingNote
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.UUID

private sealed interface Import {
    data object Idle : Import
    /** A file being read: whether it is a PDF, and its name as the phone reports it. */
    data class Reading(val pdf: Boolean, val name: String?) : Import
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
 * shown here to be checked, and is only stored when the person saves it. A saved plan is what tomorrow's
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
    /** Setting a day of the plan in use as the next session; null leaves the days without the button. */
    dayPick: PlanPick? = null,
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
        val pdf = (kind as Picked.As).from == "pdf"
        state = Import.Reading(pdf, name)
        state = try {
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

    // The plan that was read comes into view to be checked, as the wait did.
    val result = remember { BringIntoViewRequester() }
    val reviewing = state is Import.Review
    LaunchedEffect(reviewing) {
        if (reviewing) {
            // Once it has been laid out: asked for before then, the request is dropped.
            withFrameNanos {}
            result.bringIntoView()
        }
    }

    Column(
        (if (inline) modifier.fillMaxWidth() else modifier.fillMaxWidth().card().padding(14.dp)).bringIntoViewRequester(result),
        verticalArrangement = Arrangement.spacedBy(if (inline) 8.dp else 10.dp),
    ) {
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
            BasicText("Check it against the page. Only the lifts are brought in: runs, rides and classes on it are not, and weights are not taken from it (yours come from what you log).", style = Type.small.copy(color = Ink.porcelain2))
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
                Days(plan, open = open, pick = dayPick)
                BasicText(if (dayPick != null) "Tomorrow’s session follows it, or pick a day yourself." else "Tomorrow’s session follows it.", style = Type.small.copy(color = Ink.porcelain2))
            }
        } else if (!inline) {
            BasicText("Have a plan on paper or as a PDF? Import it, and tomorrow’s session follows it.", style = Type.body)
        }
        if (s is Import.Reading) {
            ReadingCard(s.pdf, s.name)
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

private val ReadingTitle = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 18.sp, lineHeight = 24.sp, color = Ink.porcelain)
private val ReadingNote = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp)

/**
 * The wait while a plan is read, as on the web (.importing): a card that comes into view the moment a file is
 * picked, with a porcelain station travelling along a line that fills in the Strength colour, the file's name, and
 * what the wait usually is, updated each second. With animations off on the phone, the line is drawn still, half
 * filled. Read out by a screen reader when it comes in, and again when what it says changes.
 */
@Composable
internal fun ReadingCard(
    pdf: Boolean,
    name: String?,
    modifier: Modifier = Modifier,
    /** Draws the line still at half, as with animations off; null follows the phone's setting. */
    still: Boolean? = null,
) {
    val reduced = remember(still) { still ?: !ValueAnimator.areAnimatorsEnabled() }
    val where = LocalShowWhere.current
    val card = remember { BringIntoViewRequester() }
    val rise = remember { Animatable(if (reduced) 1f else 0f) }
    var note by remember(pdf) { mutableStateOf(readingNote(0, pdf)) }
    LaunchedEffect(pdf) {
        launch {
            // Once it has been laid out: asked for before then, the request is dropped.
            withFrameNanos {}
            card.bringIntoView()
        }
        launch { rise.animateTo(1f, tween(240, easing = Out)) }
        // Counted from when the file was picked, as the web does; the note changes at 12 s and 30 s.
        val started = SystemClock.elapsedRealtime()
        while (true) {
            delay(1000)
            note = readingNote(((SystemClock.elapsedRealtime() - started) / 1000).toInt(), pdf)
        }
    }
    // Read in the draw phase only, so the station moves without recomposing the card.
    val travel: State<Float> = if (reduced) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        rememberInfiniteTransition(label = "reading").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = Out), RepeatMode.Restart), label = "travel")
    }
    Column(
        modifier
            .fillMaxWidth()
            .bringIntoViewRequester(card)
            .graphicsLayer {
                alpha = rise.value
                translationY = 10.dp.toPx() * (1f - rise.value)
            }
            .clip(CardShape)
            .background(Ink.dock)
            .border(1.dp, Ink.ruleLift, CardShape)
            // A Strength edge down the left, over the hairline, as the web's 3 px left border.
            .drawBehind { drawRect(Ink.strength, size = Size(3.dp.toPx(), size.height)) }
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(start = 19.dp, end = 17.dp, top = 17.dp, bottom = 17.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Spacer(Modifier.padding(top = 4.dp, bottom = 8.dp).fillMaxWidth().height(10.dp).drawBehind { readingTrack(travel.value) })
        BasicText(if (where) "Reading your plan in the cloud" else "Reading your plan", style = ReadingTitle)
        BasicText(name ?: if (pdf) "Your PDF" else "Your photo", style = Type.small)
        BasicText(note, style = ReadingNote)
    }
}

/**
 * The line of the wait at [p] (0 to 1): a 10 dp track filled in Strength from the left, and a 16 dp porcelain
 * station, ringed in the card's colour, travelling from just off its left end to just past its right.
 */
private fun DrawScope.readingTrack(p: Float) {
    val track = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2))) }
    drawPath(track, Ink.ruleLift)
    clipPath(track) { drawRect(Ink.strength, size = Size(size.width * p, size.height)) }
    val d = 16.dp.toPx()
    val at = Offset(-d / 2 + p * (size.width + d), size.height / 2)
    // Kept within the ends of the track, and whole above and below it.
    clipRect(0f, -d, size.width, size.height + d) {
        drawCircle(Ink.dock, d / 2, at)
        drawCircle(Ink.porcelain, d / 2 - 2.5.dp.toPx(), at)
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
/** Setting a plan day as the next session: what the button says, what it says on the day already set, and that day. */
class PlanPick(val label: String, val setLabel: String, val set: Int, val onPick: (Int) -> Unit)

@Composable
private fun Days(plan: Plan, all: Boolean = false, open: Int = -1, pick: PlanPick? = null) {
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
                        if (pick != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                            if (pick.set == i) Box(Modifier.height(44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { Label(pick.setLabel, color = Ink.strength) }
                            else TextAction(pick.label, bright = true) { pick.onPick(i) }
                        }
                    }
                }
            }
        }
    }
}
