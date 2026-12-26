package org.scrib.transcriber

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Crop to a stretch of the recording or take one out, as many times as needed, listening to the
// result. The edited audio is always saved as another recording, and this one stays as it was.
@Composable
internal fun EditScreen(
    entry: TranscriptHistory.Entry,
    original: Result<PlainWave>?,
    onClose: () -> Unit,
    onSaved: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = cs.surface) {
        val ready = original?.getOrNull()
        if (ready != null) {
            Editor(entry, ready, onClose, onSaved)
        } else {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                EditBar(onClose) {}
                Box(Modifier.weight(1f)) { WaveOrWait(original) {} }
            }
        }
    }
}

@Composable
private fun EditBar(onClose: () -> Unit, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TactileIconButton(onClick = onClose) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close), Modifier.size(24.dp))
        }
        Text(
            stringResource(R.string.heardnote_editor_title), fontSize = 20.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp)
        )
        actions()
    }
}

@Composable
private fun Editor(
    entry: TranscriptHistory.Entry,
    original: PlainWave,
    onClose: () -> Unit,
    onSaved: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    // The kept stretches after each step, flattened so that they survive a rotation.
    var steps by rememberSaveable { mutableStateOf(ArrayList<LongArray>()) }
    val kept = remember(steps, original) {
        steps.lastOrNull()?.toList()?.chunked(2) { AudioRange(it[0], it[1]) }
            ?: listOf(AudioRange(0, WavSpool.durationMs(original.file)))
    }
    val total = kept.sumOf { it.endMs - it.startMs }
    var shown by remember { mutableStateOf<PlainWave?>(original.takeIf { steps.isEmpty() }) }
    var from by rememberSaveable(steps.size) { mutableLongStateOf(0L) }
    var to by rememberSaveable(steps.size) { mutableLongStateOf(total) }
    var textView by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var askLeave by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(steps) {
        if (steps.isEmpty()) {
            shown = original
            return@LaunchedEffect
        }
        shown = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val file = AudioEdit.preview(context, original.file, kept)
                AudioEdit.clearPreviews(context, except = file)
                PlainWave(file, WavSpool.levels(file))
            }
        }
        shown = result.getOrNull()
        failed = result.isFailure
    }
    DisposableEffect(Unit) { onDispose { AudioEdit.clearPreviews(context) } }
    val leave = { if (saving) Unit else if (steps.isEmpty()) onClose() else askLeave = true }
    BackHandler(onBack = leave)
    val current = shown
    val whole = from <= 0L && to >= total
    val canCut = current != null && !saving && !whole && to - from >= MIN_CUT_MS
    fun cut(remove: Boolean) {
        val next = editSpans(kept, from, to, remove)
        if (next.isEmpty()) return
        steps = ArrayList(steps).apply { add(next.flatMap { listOf(it.startMs, it.endMs) }.toLongArray()) }
    }
    fun save() {
        saving = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { AudioEdit.save(context, entry, original.file, kept) }.getOrNull()
            }
            saving = false
            if (saved == null) {
                Toast.makeText(context, R.string.heardnote_audio_save_failed, Toast.LENGTH_LONG).show()
            } else {
                val message = if (saved.exact) R.string.heardnote_edit_saved else R.string.heardnote_edit_inexact
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                onSaved(saved.id)
            }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        EditBar(leave) {
            if (entry.segments.isNotEmpty()) TactileIconButton(
                onClick = { textView = !textView }, modifier = Modifier.testTag("heardnote/edit/view")
            ) {
                Icon(
                    painterResource(if (textView) R.drawable.ic_tab_graphic_eq else R.drawable.ic_heardnote_text),
                    stringResource(if (textView) R.string.heardnote_tab_audio else R.string.heardnote_tab_transcript),
                    Modifier.size(24.dp)
                )
            }
            TactileIconButton(
                onClick = { steps = ArrayList(steps.dropLast(1)) }, enabled = steps.isNotEmpty() && !saving
            ) {
                Icon(painterResource(R.drawable.ic_heardnote_undo), stringResource(R.string.heardnote_undo), Modifier.size(24.dp))
            }
        }
        if (current == null || saving) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (failed) Text(stringResource(R.string.heardnote_audio_save_failed), color = cs.error)
                else CircularProgressIndicator()
            }
            return@Column
        }
        val player = remember(current) { RecordingPlayer(context, current.file) }
        var scrubbing by remember(current) { mutableStateOf<Int?>(null) }
        val position = scrubbing ?: player.position
        DisposableEffect(player, lifecycle) {
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                player.close()
            }
        }
        LaunchedEffect(player, player.playing) {
            while (player.playing) {
                player.tick()
                delay(TICK_MS)
            }
        }
        val scrub: (Int) -> Unit = { player.pause(); scrubbing = it }
        val scrubbed = {
            scrubbing?.let(player::seek)
            scrubbing = null
        }
        // Its border is the color of the selection, which is what the buttons below act on.
        Surface(
            color = cs.surfaceContainer, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.5.dp, cs.primary),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            if (textView) {
                val sentences = remember(entry.segments, kept) { editText(entry.segments, kept).segments }
                SentencePicker(sentences, from, to, whole) { start, end ->
                    from = start.coerceIn(0L, total)
                    to = end.coerceIn(from, total)
                    player.pause()
                    player.seek(from.toInt())
                }
            } else {
                RunningWave(remember(current) { HeardWave(current.levels) }, position, player.duration, scrub, scrubbed, from..to, fill = 0.68f)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
        ) {
            EdgeButton(R.string.heardnote_start_here, from, position < to) { from = position.toLong() }
            Surface(
                onClick = withTapFeedback {
                    if (player.playing) player.pause()
                    else player.playFrom(if (position in from until to - 100) position else from.toInt(), until = to.toInt())
                },
                color = cs.inverseSurface, contentColor = cs.inverseOnSurface, shape = CircleShape,
                modifier = Modifier.size(56.dp).testTag("heardnote/edit/play")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(if (player.playing) R.drawable.ic_heardnote_pause else R.drawable.ic_heardnote_play),
                        stringResource(if (player.playing) R.string.heardnote_pause else R.string.heardnote_play),
                        Modifier.size(26.dp)
                    )
                }
            }
            EdgeButton(R.string.heardnote_end_here, to, position > from) { to = position.toLong() }
        }
        Text(
            stringResource(
                if (whole) R.string.heardnote_edit_hint else R.string.heardnote_selected,
                tenths(to - from), tenths(total)
            ),
            fontSize = 14.sp, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)
        )
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(start = 16.dp, end = 16.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CutButton(R.drawable.ic_heardnote_cut, R.string.heardnote_crop, canCut, Modifier.weight(1f), "crop") { cut(false) }
            CutButton(R.drawable.ic_heardnote_delete, R.string.heardnote_remove, canCut, Modifier.weight(1f), "remove") { cut(true) }
        }
        Text(
            stringResource(R.string.heardnote_edit_overview), fontSize = 14.sp, fontWeight = FontWeight.Medium,
            color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp)
        )
        Overview(
            current.levels, total, position, from, to,
            onFrom = { from = it.coerceIn(0L, to - MIN_CUT_MS.coerceAtMost(to)); scrub(from.toInt()) },
            onTo = { to = it.coerceIn(minOf(from + MIN_CUT_MS, total), total); scrub(to.toInt()) },
            onSeek = { scrub(it.toInt()) }, onDone = scrubbed
        )
        val canSave = steps.isNotEmpty()
        Surface(
            onClick = withTapFeedback { player.pause(); save() }, enabled = canSave, shape = CircleShape,
            color = if (canSave) cs.primary else cs.surfaceContainer,
            contentColor = if (canSave) cs.onPrimary else cs.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(56.dp).testTag("heardnote/edit/save")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.heardnote_save_copy), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        title = { Text(stringResource(R.string.heardnote_edit_leave_title)) },
        text = { Text(stringResource(R.string.heardnote_edit_leave_message)) },
        confirmButton = {
            TactileTextButton(onClick = { askLeave = false; onClose() }) {
                Text(stringResource(R.string.heardnote_discard), color = cs.error)
            }
        },
        dismissButton = {
            TactileTextButton(onClick = { askLeave = false }) { Text(stringResource(R.string.heardnote_keep_editing)) }
        }
    )
}

// Puts one end of the selection at the line in the middle of the sound, which is as exact as it gets.
@Composable
private fun EdgeButton(label: Int, at: Long, enabled: Boolean, onClick: () -> Unit) {
    TactileTextButton(onClick = onClick, enabled = enabled) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(label), fontSize = 14.sp)
            Text(tenths(at), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CutButton(icon: Int, label: Int, enabled: Boolean, modifier: Modifier, tag: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.38f)
    Surface(
        onClick = withTapFeedback(onClick), enabled = enabled, color = cs.surfaceContainerHigh, shape = CircleShape,
        modifier = modifier.fillMaxHeight().testTag("heardnote/edit/$tag")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = color)
            Text(stringResource(label), fontSize = 16.sp, color = color, maxLines = 1)
        }
    }
}

// The whole recording at once, with a handle at each end of the selection.
@Composable
private fun Overview(
    levels: FloatArray,
    total: Long,
    position: Int,
    from: Long,
    to: Long,
    onFrom: (Long) -> Unit,
    onTo: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onDone: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(R.string.heardnote_edit_overview)
    val bars = remember(levels) {
        val count = minOf(OVERVIEW_BARS, levels.size)
        FloatArray(count) { bar ->
            var peak = 0f
            for (i in levels.size * bar / count until levels.size * (bar + 1) / count) peak = maxOf(peak, levels[i])
            peak
        }
    }
    val start by rememberUpdatedState(from)
    val end by rememberUpdatedState(to)
    val moveStart by rememberUpdatedState(onFrom)
    val moveEnd by rememberUpdatedState(onTo)
    val seek by rememberUpdatedState(onSeek)
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(56.dp).testTag("heardnote/edit/overview")
            .semantics { contentDescription = label }
            // The handles start at the very edges, where a drag would otherwise mean going back.
            .systemGestureExclusion()
            .pointerInput(total) {
                val inset = HANDLE_INSET.toPx()
                fun msAt(x: Float) = ((x - inset) / (size.width - inset * 2) * total).toLong().coerceIn(0L, total)
                fun xOf(ms: Long) = inset + (size.width - inset * 2) * ms / total.coerceAtLeast(1L)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val toStart = abs(down.position.x - xOf(start))
                    val toEnd = abs(down.position.x - xOf(end))
                    val move: (Long) -> Unit = when {
                        minOf(toStart, toEnd) > HANDLE_REACH.toPx() -> { ms -> seek(ms) }
                        toStart < toEnd || (toStart == toEnd && down.position.x < xOf(start)) -> { ms -> moveStart(ms) }
                        else -> { ms -> moveEnd(ms) }
                    }
                    move(msAt(down.position.x))
                    down.consume()
                    drag(down.id) {
                        move(msAt(it.position.x))
                        it.consume()
                    }
                    done()
                }
            }
    ) {
        val inset = HANDLE_INSET.toPx()
        val width = size.width - inset * 2
        fun xOf(ms: Long) = inset + width * ms / total.coerceAtLeast(1L)
        val left = xOf(from)
        val right = xOf(to)
        drawRoundRect(
            cs.primary.copy(alpha = 0.18f), Offset(left, 0f), Size(right - left, size.height),
            CornerRadius(8.dp.toPx())
        )
        val step = width / bars.size.coerceAtLeast(1)
        bars.forEachIndexed { index, level ->
            val x = inset + step * (index + 0.5f)
            val half = (size.height * 0.42f * sqrt(level)).coerceAtLeast(1.dp.toPx())
            drawLine(
                if (x in left..right) cs.primary else cs.outline,
                Offset(x, center.y - half), Offset(x, center.y + half), step * 0.62f, StrokeCap.Round
            )
        }
        val cursor = xOf(position.toLong())
        drawLine(cs.onSurface, Offset(cursor, 0f), Offset(cursor, size.height), 2.dp.toPx())
        listOf(left, right).forEach { x ->
            drawLine(cs.primary, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx(), StrokeCap.Round)
            drawCircle(cs.primary, 9.dp.toPx(), Offset(x, center.y))
        }
    }
}

// Tapping a sentence selects it; tapping one outside the selection extends it that far.
@Composable
private fun SentencePicker(
    sentences: List<TranscriptSegment>, from: Long, to: Long, whole: Boolean, onSelect: (Long, Long) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp)) {
        items(sentences) { sentence ->
            val middle = (sentence.startMs + sentence.endMs) / 2
            val chosen = !whole && middle in from..to
            Text(
                sentence.text.trim(), fontSize = 17.sp, lineHeight = 26.sp,
                color = if (chosen) cs.onPrimaryContainer else cs.onSurface,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (chosen) cs.primaryContainer else Color.Transparent)
                    .selectable(chosen) {
                        if (whole || chosen) onSelect(sentence.startMs, sentence.endMs)
                        else onSelect(minOf(from, sentence.startMs), maxOf(to, sentence.endMs))
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}

internal fun tenths(ms: Long): String = playbackClock(ms) +
    java.text.DecimalFormatSymbols.getInstance().decimalSeparator + (ms.coerceAtLeast(0L) / 100 % 10)

private const val MIN_CUT_MS = 100L
private const val TICK_MS = 40L
private const val OVERVIEW_BARS = 48
private val HANDLE_INSET = 20.dp
private val HANDLE_REACH = 28.dp
