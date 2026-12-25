package org.scrib.transcriber

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.sqrt

// A take in progress, over the whole app: the clock, the voice and the text as it comes. Only a
// recording kept on the phone can pause; one sent to a remote service just stops.
@Composable
internal fun LiveRecordingScreen(
    recording: RecordingUi,
    remoteHost: String?,
    onPause: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var textView by rememberSaveable { mutableStateOf(false) }
    val name = recording.title ?: stringResource(R.string.heardnote_new_recording)
    // Back must not drop or end a take by accident: the buttons are the way out.
    BackHandler {}
    Surface(Modifier.fillMaxSize(), color = cs.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = cs.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                if (recording.live) TactileIconButton(onClick = { renaming = true }) {
                    Icon(
                        painterResource(R.drawable.ic_edit), stringResource(R.string.history_rename),
                        Modifier.size(22.dp), tint = cs.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                tenths(recording.elapsedMs), fontSize = 56.sp, fontWeight = FontWeight.Light,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = cs.onSurface, modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Text(
                stringResource(if (recording.paused) R.string.heardnote_paused else R.string.recording),
                fontSize = 14.sp, color = if (recording.paused) cs.onSurfaceVariant else cs.primary,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(16.dp))
            ContentPanel(Modifier.weight(1f)) {
                if (!textView) {
                    LiveWave(recording.levels, recording.elapsedMs, recording.paused)
                    return@ContentPanel
                }
                val scroll = rememberScrollState()
                LaunchedEffect(recording.text, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(18.dp)) {
                    if (recording.text.isNotBlank()) {
                        Text(recording.text.takeLast(LIVE_TEXT_CHARS), fontSize = 17.sp, lineHeight = 26.sp, color = cs.onSurface)
                    } else {
                        Text(
                            when {
                                remoteHost != null -> stringResource(R.string.record_hint_remote, remoteHost)
                                recording.transcribing -> stringResource(R.string.heardnote_live_hint)
                                else -> stringResource(R.string.heardnote_later_hint)
                            },
                            fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant
                        )
                    }
                }
            }
            ViewToggle(
                textView, { textView = it }, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    TactileTextButton(onClick = { confirmDiscard = true }) {
                        Text(stringResource(R.string.heardnote_discard), fontSize = 16.sp, color = cs.onSurfaceVariant)
                    }
                }
                val action = stringResource(
                    when {
                        !recording.live -> R.string.action_stop
                        recording.paused -> R.string.heardnote_resume
                        else -> R.string.heardnote_pause
                    }
                )
                Surface(
                    onClick = withTapFeedback { if (recording.live) onPause(!recording.paused) else onSave() },
                    shape = CircleShape, color = cs.primary, contentColor = cs.onPrimary,
                    modifier = Modifier.size(76.dp).testTag("heardnote/pause").semantics { contentDescription = action }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(
                                when {
                                    !recording.live -> R.drawable.ic_heardnote_stop
                                    recording.paused -> R.drawable.ic_tab_mic
                                    else -> R.drawable.ic_heardnote_pause
                                }
                            ), null, Modifier.size(34.dp)
                        )
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    TactileTextButton(onClick = onSave, modifier = Modifier.testTag("heardnote/save")) {
                        Text(
                            stringResource(R.string.action_save), fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, color = cs.primary
                        )
                    }
                }
            }
        }
    }
    if (renaming) {
        RenameDialog(
            recording.title.orEmpty(), onDismiss = { renaming = false },
            onRename = { renaming = false; onRename(it) }
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.heardnote_discard_title)) },
            text = { Text(stringResource(R.string.heardnote_discard_message)) },
            confirmButton = {
                TactileTextButton(onClick = { confirmDiscard = false; onDiscard() }) {
                    Text(stringResource(R.string.heardnote_discard), color = cs.error)
                }
            },
            dismissButton = {
                TactileTextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.heardnote_keep_recording))
                }
            }
        )
    }
}

// One bar for every tenth of a second, running from edge to edge at the pace of the clock. Silence
// is a row of grey dots that keeps moving, so a quiet take is still seen to be recording.
@Composable
private fun LiveWave(levels: List<Float>, elapsedMs: Long, paused: Boolean) {
    val cs = MaterialTheme.colorScheme
    val target by rememberUpdatedState((elapsedMs - LIVE_DELAY_MS).toDouble())
    var shown by remember { mutableDoubleStateOf(target) }
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { frame ->
            shown = glide(shown, target, (frame - last) / 1_000_000.0)
            last = frame
        }
    }
    Canvas(Modifier.fillMaxSize().clipToBounds().testTag("heardnote/live-wave")) {
        val pitch = 12.dp.toPx()
        val tallest = minOf(size.height * 0.4f, 110.dp.toPx())
        val shortest = 2.dp.toPx()
        val newest = (elapsedMs / LIVE_LEVEL_MS).toInt() - 1
        val right = Math.floorDiv(shown.toLong(), LIVE_LEVEL_MS.toLong()).toInt() + 1
        for (slot in right downTo right - (size.width / pitch).toInt() - 2) {
            val level = levels.getOrElse(levels.size - 1 - (newest - slot)) { 0f }
            val half = sqrt(level.coerceIn(0f, 1f)) * tallest
            val quiet = half < 5.dp.toPx()
            val x = size.width - ((shown / LIVE_LEVEL_MS - slot - 0.5) * pitch).toFloat()
            val reach = if (quiet) shortest else half
            drawLine(
                if (paused) cs.outlineVariant else if (quiet) cs.onSurfaceVariant else cs.primary,
                Offset(x, center.y - reach), Offset(x, center.y + reach), pitch * 0.5f, StrokeCap.Round
            )
        }
    }
}

// The recorded time comes in steps, as the microphone hands over its buffers. This advances with the
// screen instead and only drifts towards the real figure, so that the wave never stutters.
internal fun glide(shown: Double, target: Double, frameMs: Double): Double {
    val next = shown + frameMs
    val off = target - next
    return if (abs(off) > LIVE_CATCH_UP_MS) target else next + off * (frameMs / LIVE_CATCH_UP_MS).coerceAtMost(1.0)
}

// A level for each tenth of a second recorded since the last look, none while paused.
internal fun liveLevels(levels: List<Float>, beforeMs: Long, nowMs: Long, level: Float): List<Float> {
    val fresh = (nowMs / LIVE_LEVEL_MS - beforeMs / LIVE_LEVEL_MS).toInt().coerceIn(0, LIVE_LEVELS + 4)
    return if (fresh == 0) levels else (levels + List(fresh) { level }).takeLast(LIVE_LEVELS + 4)
}

private const val LIVE_LEVEL_MS = 100

// Bars enter once their level is known.
private const val LIVE_DELAY_MS = 250
private const val LIVE_CATCH_UP_MS = 1000.0
// Enough for a tablet on its side.
internal const val LIVE_LEVELS = 128
private const val LIVE_TEXT_CHARS = 4000
