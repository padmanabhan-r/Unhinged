package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import site.hammerlimbo.unhinged.core.BodyNote
import site.hammerlimbo.unhinged.core.CoachTurn
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.Proposal
import site.hammerlimbo.unhinged.core.Speaker
import site.hammerlimbo.unhinged.core.activeNiggles
import site.hammerlimbo.unhinged.core.limitsFrom
import java.time.Instant

/** Four ways in, for a conversation not yet started. The same as STARTERS in web/src/screens/Coach.tsx. */
private val STARTERS = listOf("Why these exercises on these days?", "I want my legs day to be harder", "I play cricket four afternoons a week", "Should I rest today?")

private val Pill = RoundedCornerShape(percent = 50)
private val Mine = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 6.dp, bottomStart = 16.dp)
private val Theirs = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 6.dp)
private val ChipText = Type.small.copy(fontSize = 15.sp, lineHeight = 20.sp, color = Ink.porcelain)
private val Reply = Type.body.copy(color = Ink.porcelain)
private val Change = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 22.sp, color = Ink.porcelain)

/**
 * A conversation about the plan, in place of Plan. The coach answers, and when the person asks for a change or agrees
 * to one, a card shows exactly what changes, worked out in code; nothing changes until the person applies it. The
 * conversation is kept on this phone. What is said here goes to the cloud; notes about the body do not, only the
 * limits the person chooses to share, which name a part of the body and nothing else.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachScreen(
    coach: CoachState,
    /** The plan in use, if there is one. */
    plan: Plan?,
    /** Notes about the body, kept on this phone: only the limits made from them are offered, never their words. */
    notes: List<BodyNote>,
    /** Whether there is a cloud model to talk to. */
    configured: Boolean,
    onSend: (String) -> Unit,
    /** Uses the plan proposed in a turn, by its place in the conversation. */
    onApply: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    now: Instant = Instant.now(),
) {
    val showWhere = LocalShowWhere.current
    val turns = coach.turns
    val offered = remember(notes) { limitsFrom(activeNiggles(notes, now)) }
    val scroll = rememberScrollState()
    // The newest turn is kept in view: at once when the coach opens, smoothly as the conversation goes on.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(turns.size, coach.thinking) {
        if (opened) scroll.animateScrollTo(scroll.maxValue) else scroll.scrollTo(scroll.maxValue)
        opened = true
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Coach", Modifier.weight(1f).semantics { heading() }, style = Type.heading)
            if (turns.isNotEmpty()) TextAction("Start over", Modifier.heightIn(min = 48.dp), onClick = coach::startOver)
            TextAction("Done", Modifier.heightIn(min = 48.dp), bright = true, onClick = onClose)
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!configured) {
                BasicText("The coach needs a Firebase project with AI Logic. Your log and plan work without it.", style = Type.body)
                return@Column
            }
            if (turns.isEmpty()) {
                BasicText(
                    "Ask about your plan, or what to do today. The coach sees your plan and what you logged over the last four weeks, and suggests changes you can apply." +
                        if (showWhere) " It runs in the cloud." else "",
                    style = Type.body,
                )
            }

            if (offered.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText("Your notes about your body stay on this device. Share a limit, and the coach plans around it without seeing your words:", style = Type.body)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (l in offered) {
                            val on = l.id in coach.shared
                            Chip((if (on) "Shared: " else "Share: ") + l.text, on = on, state = if (on) "Shared with the coach" else "Not shared") { coach.share(l.id) }
                        }
                    }
                }
            }

            turns.forEachIndexed { i, t ->
                key(i) { Turn(t, newPlan = plan == null, onApply = { onApply(i) }) }
            }
            if (coach.thinking) {
                Breathing {
                    Label(
                        if (showWhere) "Thinking, in the cloud…" else "Thinking…",
                        Modifier.padding(horizontal = 2.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        bright = true,
                    )
                }
            }

            if (turns.isEmpty()) {
                // Set apart from the limits above, so the questions do not read as more of them.
                FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in STARTERS) Chip(s) { onSend(s) }
                }
            }
        }

        if (configured) {
            // The dock: what went wrong, and the question. It sits on the keyboard when the keyboard is up.
            Column(
                Modifier.fillMaxWidth().background(Ink.dock).topRule().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                coach.problem?.let { BasicText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body.copy(color = Ink.strength)) }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val send = { onSend(coach.words) }
                    BasicTextField(
                        coach.words, { coach.words = it },
                        Modifier.weight(1f).heightIn(min = 48.dp, max = 160.dp).clip(CardShape).background(Ink.well).border(1.dp, Ink.ruleLift, CardShape)
                            .semantics { contentDescription = "Ask your coach" },
                        textStyle = Type.field, cursorBrush = SolidColor(Ink.strength),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        decorationBox = { inner ->
                            Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                                if (coach.words.isEmpty()) BasicText("Ask your coach", style = Type.field.copy(color = Ink.porcelain2))
                                inner()
                            }
                        },
                    )
                    Btn("Send", filled = true, enabled = coach.words.isNotBlank() && !coach.thinking, onClick = send)
                }
            }
        }
    }
}

/** A chip: a starter question, or a limit to share. 48dp tall at least, like every other tap target. */
@Composable
private fun Chip(text: String, on: Boolean = false, state: String? = null, onClick: () -> Unit) {
    Box(
        Modifier
            .press(sink = 0.96f, onClick = onClick)
            .then(if (state != null) Modifier.semantics { stateDescription = state } else Modifier)
            .heightIn(min = 48.dp)
            .clip(Pill)
            .background(Ink.card)
            // A shared limit carries Mobility's green, edge and all.
            .then(if (on) Modifier.drawBehind { drawRect(Ink.mobility, size = Size(3.dp.toPx(), size.height)) } else Modifier)
            .border(1.dp, if (on) Ink.mobility else Ink.ruleLift, Pill)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(text, style = ChipText)
    }
}

/** One turn: the person's words on the right, the coach's on the left with its card, if it proposed a change. */
@Composable
private fun Turn(t: CoachTurn, newPlan: Boolean, onApply: () -> Unit) {
    val mine = t.role == Speaker.USER
    Rise {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            Column(Modifier.fillMaxWidth(0.88f), horizontalAlignment = if (mine) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mine) {
                    // The person's own words: the only italic in the app.
                    BasicText(t.text, Modifier.clip(Mine).background(Ink.lift).padding(horizontal = 14.dp, vertical = 10.dp), style = Type.words)
                } else {
                    BasicText(
                        t.text,
                        Modifier.clip(Theirs).background(Ink.card).border(1.dp, Ink.rule, Theirs).padding(horizontal = 14.dp, vertical = 10.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = Reply,
                    )
                }
                t.proposal?.let { ProposalCard(it, t.applied, newPlan, onApply) }
            }
        }
    }
}

/** What applying the coach's plan changes, line by line, with a strength-red edge; nothing changes until Apply. */
@Composable
private fun ProposalCard(p: Proposal, applied: Boolean, newPlan: Boolean, onApply: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .drawWithContent {
                drawContent()
                drawRect(Ink.strength, size = Size(3.dp.toPx(), size.height))
            }
            .background(Ink.dock)
            .border(1.dp, Ink.ruleLift, CardShape)
            .padding(start = 17.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label(if (newPlan) "A plan for you" else "Change to your plan", Modifier.semantics { heading() })
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // "4 × 10" is kept on one line when a change wraps.
            for (c in p.changes) BasicText(c.replace(" × ", "\u00A0×\u00A0"), style = Change)
        }
        if (applied) {
            BasicText(
                "Applied. Each evening’s session follows it.",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = Type.body.copy(color = Ink.mobility, fontWeight = FontWeight.W700),
            )
        } else {
            Btn("Apply to my plan", Modifier.fillMaxWidth(), filled = true, onClick = onApply)
        }
    }
}

/** A turn rises a few dp into place as it arrives, as on the web (0.24 s). */
@Composable
private fun Rise(content: @Composable () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(240, easing = Out)) }
    Box(Modifier.graphicsLayer { alpha = t.value; translationY = 10.dp.toPx() * (1f - t.value) }) { content() }
}
