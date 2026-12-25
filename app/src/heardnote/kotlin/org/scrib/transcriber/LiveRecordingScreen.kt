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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var textView by rememberSaveable { mutableStateOf(recording.transcribing) }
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
                playbackClock(recording.elapsedMs), fontSize = 56.sp, fontWeight = FontWeight.Light,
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
                    LiveWave(recording.levels, recording.paused, Modifier.align(Alignment.Center))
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

// One bar per sampled level, newest on the right; the square root lets ordinary speech move them.
@Composable
private fun LiveWave(levels: List<Float>, paused: Boolean, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val color = if (paused) cs.outlineVariant else cs.primary
    Canvas(modifier.fillMaxWidth().padding(horizontal = 16.dp).height(220.dp)) {
        val step = size.width / LIVE_LEVELS
        for (i in 0 until LIVE_LEVELS) {
            val level = levels.getOrElse(levels.size - LIVE_LEVELS + i) { 0f }
            val half = (size.height / 2f * sqrt(level.coerceIn(0f, 1f)) - step).coerceAtLeast(1f)
            val x = step * (i + 0.5f)
            drawLine(
                color, Offset(x, center.y - half), Offset(x, center.y + half),
                strokeWidth = step * 0.55f, cap = StrokeCap.Round
            )
        }
    }
}

internal const val LIVE_LEVELS = 48
private const val LIVE_TEXT_CHARS = 4000
