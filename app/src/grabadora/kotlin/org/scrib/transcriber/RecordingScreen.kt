package org.scrib.transcriber

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The segment being spoken at a position: the last one that has already started.
internal fun segmentAt(segments: List<TranscriptSegment>, positionMs: Long): Int =
    segments.indexOfLast { it.startMs in 0..positionMs }

internal fun playbackClock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return if (seconds >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }
}

// A recording and its text, laid out after Google Recorder: an audio and a transcript tab over one
// set of controls. Tapping a sentence plays it from there.
@Composable
internal fun RecordingScreen(
    entry: TranscriptHistory.Entry,
    audio: File,
    playOnOpen: Boolean,
    canTranscribe: Boolean,
    onTranscribe: () -> Unit,
    onOpenText: () -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val player = remember(audio) { RecordingPlayer(context, audio) }
    var scrubbing by remember(audio) { mutableStateOf<Int?>(null) }
    var transcriptTab by rememberSaveable(entry.id) { mutableStateOf(true) }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.close()
        }
    }
    // Once per visit, not again after a rotation.
    var started by rememberSaveable(entry.id) { mutableStateOf(!playOnOpen) }
    LaunchedEffect(player) {
        if (!started) player.playFrom(0)
        started = true
    }
    LaunchedEffect(player, player.playing) {
        while (player.playing) {
            player.tick()
            delay(100)
        }
    }
    val saveAudio = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(if (audio.extension == "wav") "audio/x-wav" else "audio/*")
    ) { uri: Uri? ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")!!.use { out ->
                        audio.inputStream().use { it.copyTo(out) }
                    }
                }.isSuccess
            }
            Toast.makeText(
                context, if (saved) R.string.grabadora_audio_saved else R.string.grabadora_audio_save_failed,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val title = entry.title ?: entry.fileName
    val position = scrubbing ?: player.position
    BackHandler(onBack = onClose)
    // Drawn over the rest of the app rather than in a Dialog, whose window gets the height wrong
    // when it covers the whole screen.
    Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = cs.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = cs.onSurface,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
                }
                Row(Modifier.padding(horizontal = 8.dp)) {
                    if (entry.text.isNotBlank()) {
                        TextButton(onClick = onOpenText) { Text(stringResource(R.string.grabadora_text_options)) }
                    }
                    TextButton(onClick = {
                        saveAudio.launch("${title.removeSuffix(".${audio.extension}")}.${audio.extension}")
                    }) { Text(stringResource(R.string.grabadora_save_audio)) }
                }
                TabRow(selectedTabIndex = if (transcriptTab) 1 else 0) {
                    Tab(
                        selected = !transcriptTab, onClick = { transcriptTab = false },
                        text = { Text(stringResource(R.string.grabadora_tab_audio)) }
                    )
                    Tab(
                        selected = transcriptTab, onClick = { transcriptTab = true },
                        text = { Text(stringResource(R.string.grabadora_tab_transcript)) }
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (transcriptTab) {
                        Transcript(entry, position.toLong(), player, canTranscribe, onTranscribe)
                    } else {
                        Waveform(audio, position, player.duration, player::seek)
                    }
                }
                if (player.failed) {
                    Text(
                        stringResource(R.string.grabadora_playback_failed), color = cs.error,
                        modifier = Modifier.padding(20.dp)
                    )
                } else {
                    Controls(
                        player, position,
                        onScrub = { scrubbing = it },
                        onScrubbed = {
                            scrubbing?.let(player::seek)
                            scrubbing = null
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun Controls(player: RecordingPlayer, position: Int, onScrub: (Int) -> Unit, onScrubbed: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val seekLabel = stringResource(R.string.grabadora_seek)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Slider(
            value = position.toFloat(),
            valueRange = 0f..player.duration.coerceAtLeast(1).toFloat(),
            onValueChange = { onScrub(it.toInt()) },
            onValueChangeFinished = onScrubbed,
            modifier = Modifier.semantics { contentDescription = seekLabel }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(playbackClock(position.toLong()), fontSize = 12.sp, color = cs.onSurfaceVariant)
            Text(playbackClock(player.duration.toLong()), fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)
        ) {
            TextButton(onClick = { player.seek(player.position - 5_000) }) {
                Text(stringResource(R.string.grabadora_back), fontSize = 16.sp)
            }
            FilledIconButton(
                onClick = player::toggle, shape = CircleShape,
                modifier = Modifier.size(72.dp).testTag("grabadora/play")
            ) {
                Icon(
                    painterResource(if (player.playing) R.drawable.ic_grabadora_pause else R.drawable.ic_grabadora_play),
                    stringResource(if (player.playing) R.string.grabadora_pause else R.string.grabadora_play),
                    Modifier.size(36.dp)
                )
            }
            TextButton(onClick = { player.seek(player.position + 10_000) }) {
                Text(stringResource(R.string.grabadora_forward), fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun Transcript(
    entry: TranscriptHistory.Entry,
    position: Long,
    player: RecordingPlayer,
    canTranscribe: Boolean,
    onTranscribe: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val current = segmentAt(entry.segments, position)
    val list = rememberLazyListState()
    LaunchedEffect(current, player.playing) {
        // Follow the voice, but only once the sentence is no longer fully on screen.
        val shown = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }
        val visible = shown != null && shown.offset >= 0 &&
            shown.offset + shown.size <= list.layoutInfo.viewportEndOffset
        if (player.playing && current >= 0 && !visible) list.animateScrollToItem(current)
    }
    if (entry.text.isBlank()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            Text(stringResource(R.string.grabadora_no_text), color = cs.onSurfaceVariant)
            Button(onClick = onTranscribe, enabled = canTranscribe) {
                Text(stringResource(R.string.grabadora_transcribe))
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("grabadora/transcript"), state = list) {
        if (entry.segments.isEmpty()) {
            item {
                Text(
                    entry.text, fontSize = 17.sp, lineHeight = 26.sp, color = cs.onSurface,
                    modifier = Modifier.padding(20.dp)
                )
            }
        }
        itemsIndexed(entry.segments) { index, segment ->
            val active = index == current
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (active) cs.primaryContainer else cs.surface)
                    .clickable { if (segment.startMs >= 0) player.playFrom(segment.startMs.toInt()) }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Text(
                    playbackClock(segment.startMs), fontSize = 12.sp, lineHeight = 26.sp,
                    fontFamily = FontFamily.Monospace, modifier = Modifier.width(60.dp),
                    color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant
                )
                Text(
                    segment.text.trim(), fontSize = 17.sp, lineHeight = 26.sp,
                    color = if (active) cs.onPrimaryContainer else cs.onSurface
                )
            }
        }
    }
}

// Only plain 16-bit WAV files have levels to draw without decoding them, our recordings among them.
@Composable
private fun Waveform(audio: File, position: Int, duration: Int, onSeek: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val levels by produceState<FloatArray?>(null, audio) {
        value = if (audio.extension == "wav") {
            withContext(Dispatchers.IO) { runCatching { WavSpool.levels(audio, WAVE_BARS) }.getOrNull() }
        } else null
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(
            playbackClock(position.toLong()), fontSize = 48.sp, fontWeight = FontWeight.Light, color = cs.onSurface
        )
        Spacer(Modifier.height(32.dp))
        levels?.let { bars ->
            Canvas(
                Modifier.fillMaxWidth().height(160.dp).pointerInput(duration) {
                    detectTapGestures { onSeek((it.x / size.width * duration).toInt()) }
                }
            ) {
                val step = size.width / bars.size
                val played = if (duration > 0) size.width * position / duration else 0f
                bars.forEachIndexed { index, level ->
                    val x = step * (index + 0.5f)
                    val half = (size.height * level / 2f).coerceAtLeast(2.dp.toPx())
                    drawLine(
                        if (x <= played) cs.primary else cs.outlineVariant,
                        Offset(x, center.y - half), Offset(x, center.y + half),
                        strokeWidth = step * 0.6f, cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

private const val WAVE_BARS = 72
