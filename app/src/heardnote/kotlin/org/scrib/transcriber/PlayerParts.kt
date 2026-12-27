package org.scrib.transcriber

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// What the player, the editor and the recorder share, after Google Recorder: one large panel that
// shows either the sound or the text, and a switch between the two under it.

@Composable
internal fun ContentPanel(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp)
    ) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}

@Composable
internal fun ViewToggle(text: Boolean, onText: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.clip(CircleShape).background(cs.surfaceContainerHighest).selectableGroup()) {
        listOf(false, true).forEach { option ->
            val chosen = option == text
            val label = stringResource(if (option) R.string.heardnote_tab_transcript else R.string.heardnote_tab_audio)
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(if (chosen) cs.onPrimaryContainer else Color.Transparent)
                    .selectable(chosen, role = Role.Tab) { onText(option) }
                    .testTag(if (option) "heardnote/view/text" else "heardnote/view/audio"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(if (option) R.drawable.ic_heardnote_text else R.drawable.ic_tab_graphic_eq),
                    label, Modifier.size(24.dp), tint = if (chosen) cs.primaryContainer else cs.onSurfaceVariant
                )
            }
        }
    }
}

internal class PlainWave(val file: File, val levels: FloatArray)

// Editing needs the audio uncompressed; drawing it only needs its levels.
@Composable
internal fun rememberWave(audio: File): Result<PlainWave>? {
    val context = LocalContext.current
    val cancellation = remember(audio) { CancellationToken() }
    var wave by remember(audio) { mutableStateOf<Result<PlainWave>?>(null) }
    DisposableEffect(cancellation) { onDispose { cancellation.cancel() } }
    LaunchedEffect(audio) {
        if (wave == null) wave = withContext(Dispatchers.IO) {
            runCatching {
                val plain = AudioEdit.plain(context, audio, cancellation)
                PlainWave(plain, WavSpool.levels(plain))
            }
        }
    }
    return wave
}

// The wave can be drawn from the start, and fills in from the position on.
@Composable
internal fun rememberLevels(audio: File, length: Int, position: Int, wanted: Boolean): Result<HeardWave>? {
    val context = LocalContext.current
    val now by rememberUpdatedState(position)
    val cancellation = remember(audio) { CancellationToken() }
    var asked by remember(audio) { mutableStateOf(false) }
    var wave by remember(audio) { mutableStateOf<Result<HeardWave>?>(null) }
    DisposableEffect(cancellation) { onDispose { cancellation.cancel() } }
    LaunchedEffect(audio, wanted) { if (wanted) asked = true }
    LaunchedEffect(audio, asked) {
        if (asked && wave == null) withContext(Dispatchers.IO) {
            val begun = runCatching { SoundLines.begin(context, audio, length.toLong()) }
            wave = begun
            val heard = begun.getOrNull() ?: return@withContext
            runCatching { SoundLines.complete(context, audio, heard, cancellation) { now } }.onFailure {
                if (!cancellation.isCancelled && heard.levels.all { level -> level < 0f }) wave = Result.failure(it)
            }
        }
    }
    return wave
}

// The sound runs under a line fixed in the middle, which is the moment being played. Dragging it
// moves through the recording.
@Composable
internal fun RunningWave(
    wave: HeardWave,
    position: Int,
    duration: Int,
    onScrub: (Int) -> Unit,
    onScrubbed: () -> Unit,
    selection: LongRange? = null,
    // How much of its space each bar takes.
    fill: Float = 0.5f
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val now by rememberUpdatedState(position)
    var dragged by remember { mutableFloatStateOf(0f) }
    val msPerPx = with(density) { WavSpool.LEVEL_MS / BAR_PITCH.toPx() }
    val drag = rememberDraggableState { delta ->
        dragged = (dragged - delta * msPerPx).coerceIn(0f, duration.toFloat())
        onScrub(dragged.toInt())
    }
    Canvas(
        Modifier.fillMaxSize().testTag("heardnote/wave").draggable(
            drag, Orientation.Horizontal,
            onDragStarted = { dragged = now.toFloat() }, onDragStopped = { onScrubbed() }
        )
    ) {
        // Read here so that what arrives is drawn.
        wave.heard
        val levels = wave.levels
        val pitch = BAR_PITCH.toPx()
        val tallest = minOf(size.height * 0.4f, 110.dp.toPx())
        fun xOf(ms: Float) = center.x + (ms - position) / WavSpool.LEVEL_MS * pitch
        if (selection != null) {
            val from = xOf(selection.first.toFloat()).coerceIn(0f, size.width)
            val to = xOf(selection.last.toFloat()).coerceIn(0f, size.width)
            if (to > from) drawRect(cs.primary.copy(alpha = 0.16f), Offset(from, 0f), Size(to - from, size.height))
        }
        val reach = (center.x / pitch).toInt() + 1
        val middle = (position / WavSpool.LEVEL_MS).toInt()
        for (i in maxOf(0, middle - reach)..minOf(levels.size - 1, middle + reach)) {
            // The square root lets ordinary speech fill the panel, not only the loudest moments.
            val known = levels[i] >= 0f
            val height = sqrt(if (known) levels[i] else wave.guess(i)) * tallest
            val quiet = height < 4.dp.toPx()
            val half = if (quiet) 2.dp.toPx() else height
            val x = xOf((i + 0.5f) * WavSpool.LEVEL_MS)
            val inside = selection == null || (i * WavSpool.LEVEL_MS) in selection
            drawLine(
                if (!known) cs.outline.copy(alpha = 0.5f) else if (quiet || !inside) cs.outline else cs.primary,
                Offset(x, center.y - half), Offset(x, center.y + half), pitch * fill, StrokeCap.Round
            )
        }
        drawLine(
            cs.onSurface, Offset(center.x, center.y - tallest * 1.1f), Offset(center.x, center.y + tallest * 1.1f),
            pitch * 0.5f, StrokeCap.Round
        )
    }
}

@Composable
internal fun <T : Any> WaveOrWait(wave: Result<T>?, content: @Composable (T) -> Unit) {
    val ready = wave?.getOrNull()
    if (ready != null) {
        content(ready)
        return
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        if (wave == null) CircularProgressIndicator()
        Text(
            stringResource(if (wave == null) R.string.heardnote_preparing else R.string.heardnote_no_wave),
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun PlayerControls(player: RecordingPlayer, position: Int, onScrub: (Int) -> Unit, onScrubbed: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val seekLabel = stringResource(R.string.heardnote_seek)
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
        Slider(
            value = position.toFloat(),
            valueRange = 0f..player.duration.coerceAtLeast(1).toFloat(),
            onValueChange = { onScrub(it.toInt()) },
            onValueChangeFinished = onScrubbed,
            modifier = Modifier.semantics { contentDescription = seekLabel }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(playbackClock(position.toLong()), fontSize = 14.sp, color = cs.onSurface)
            Text("-" + playbackClock(player.duration.toLong() - position), fontSize = 14.sp, color = cs.onSurface)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(88.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            JumpButton(5, forward = false, Modifier.weight(1f)) { player.seek(player.position - 5_000) }
            Surface(
                // The coral is for recording.
                onClick = withTapFeedback(player::toggle), color = cs.inverseSurface, contentColor = cs.inverseOnSurface,
                shape = CircleShape, modifier = Modifier.weight(2.4f).fillMaxHeight().testTag("heardnote/play")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        painterResource(if (player.playing) R.drawable.ic_heardnote_pause else R.drawable.ic_heardnote_play),
                        null, Modifier.size(26.dp)
                    )
                    Text(
                        stringResource(if (player.playing) R.string.heardnote_pause else R.string.heardnote_play),
                        fontSize = 19.sp, maxLines = 1
                    )
                }
            }
            JumpButton(10, forward = true, Modifier.weight(1f)) { player.seek(player.position + 10_000) }
        }
    }
}

@Composable
private fun JumpButton(seconds: Int, forward: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(if (forward) R.string.heardnote_forward else R.string.heardnote_back, seconds)
    Surface(
        onClick = withTapFeedback(onClick), color = cs.surfaceContainerHigh, shape = CircleShape,
        modifier = modifier.fillMaxHeight().semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_heardnote_replay), null,
                Modifier.size(32.dp).graphicsLayer { scaleX = if (forward) -1f else 1f }, tint = cs.onSurface
            )
            Text(
                seconds.toString(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = cs.onSurface,
                modifier = Modifier.padding(top = 3.dp).clearAndSetSemantics {}
            )
        }
    }
}

private val BAR_PITCH = 10.dp
