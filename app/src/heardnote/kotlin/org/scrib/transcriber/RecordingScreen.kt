package org.scrib.transcriber

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

private tailrec fun Context.isTurning(): Boolean = when (this) {
    is Activity -> isChangingConfigurations
    is ContextWrapper -> baseContext.isTurning()
    else -> false
}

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

// A recording and its text, laid out after Google Recorder: the sound or the transcript over one
// set of controls. Tapping a sentence plays it from there.
@Composable
internal fun RecordingScreen(
    entry: TranscriptHistory.Entry,
    audio: File,
    playOnOpen: Boolean,
    canTranscribe: Boolean,
    // False while its text is being written.
    canChange: Boolean,
    onTranscribe: () -> Unit,
    onOpenText: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onOpenOther: (String) -> Unit,
    onClose: () -> Unit
) {
    var editing by rememberSaveable(entry.id) { mutableStateOf(false) }
    var textView by rememberSaveable(entry.id) { mutableStateOf(false) }
    val context = LocalContext.current
    if (editing) {
        val leave = {
            editing = false
            AudioEdit.clearPlain(context)
        }
        EditScreen(entry, rememberWave(audio), onClose = leave, onSaved = { id -> leave(); onOpenOther(id) })
        return
    }
    val cs = MaterialTheme.colorScheme
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(audio) { RecordingPlayer.of(context, audio) }
    var scrubbing by remember(audio) { mutableStateOf<Int?>(null) }
    var menu by rememberSaveable(entry.id) { mutableStateOf(false) }
    var query by rememberSaveable(entry.id) { mutableStateOf<String?>(null) }
    var match by rememberSaveable(entry.id, query) { mutableIntStateOf(0) }
    DisposableEffect(player) {
        onDispose { if (context.isTurning()) RecordingPlayer.keep(player) else player.close() }
    }
    // Once per visit, not again after a rotation.
    var started by rememberSaveable(entry.id) { mutableStateOf(!playOnOpen) }
    LaunchedEffect(player) {
        if (!started) player.playFrom(0)
        started = true
    }
    LaunchedEffect(player, player.playing, lifecycle) {
        // With the screen off there is nothing to move.
        if (player.playing) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (player.playing) {
                player.tick()
                delay(40)
            }
        }
    }
    val lines = remember(entry) {
        if (entry.segments.isEmpty()) listOf(entry.text) else entry.segments.map { it.text.trim() }
    }
    val matches = remember(lines, query) { findInLines(lines, query.orEmpty()) }
    val position = scrubbing ?: player.position
    val wave = rememberLevels(audio, player.duration, position, wanted = !textView)
    val scrub: (Int) -> Unit = { scrubbing = it }
    val scrubbed = {
        scrubbing?.let(player::seek)
        scrubbing = null
    }
    BackHandler { if (query != null) query = null else onClose() }
    // Drawn over the rest of the app rather than in a Dialog, whose window gets the height wrong
    // when it covers the whole screen.
    Surface(Modifier.fillMaxSize(), color = cs.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            val searched = query
            if (searched != null) {
                SearchBar(
                    searched, match, matches.size, onQuery = { query = it },
                    onMatch = { match = it }, onClose = { query = null }
                )
            } else Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileIconButton(onClick = onClose) {
                    Icon(
                        painterResource(R.drawable.ic_heardnote_back), stringResource(R.string.heardnote_back_label),
                        Modifier.size(24.dp)
                    )
                }
                Text(
                    entry.shownTitle, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                    color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
                FavoriteButton(entry)
                TactileIconButton(onClick = { menu = true }, enabled = canChange, modifier = Modifier.testTag("heardnote/menu")) {
                    Icon(
                        painterResource(R.drawable.ic_heardnote_more), stringResource(R.string.heardnote_more),
                        Modifier.size(24.dp)
                    )
                }
            }
            ContentPanel(Modifier.weight(1f)) {
                if (textView) {
                    Transcript(
                        entry, lines, position.toLong(), player, matches, match, canTranscribe, onTranscribe
                    )
                } else {
                    WaveOrWait(wave) {
                        RunningWave(it, position, player.duration, scrub, scrubbed)
                    }
                }
            }
            ViewToggle(
                textView, { textView = it; if (!it) query = null },
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp)
            )
            if (player.failed) {
                Text(
                    stringResource(R.string.heardnote_playback_failed), color = cs.error,
                    modifier = Modifier.padding(20.dp)
                )
            } else {
                PlayerControls(player, position, scrub, scrubbed)
            }
        }
    }
    if (menu) RecordingMenu(
        entry, onClose = { menu = false }, onRename = onRename, onDelete = onDelete, onOpenText = onOpenText,
        onEdit = { player.pause(); editing = true },
        onTranscribe = onTranscribe.takeIf { canTranscribe },
        onSearch = { textView = true; query = "" },
        speed = player.speed, onSpeed = player::changeSpeed
    )
}

@Composable
internal fun FavoriteButton(entry: TranscriptHistory.Entry) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    TactileIconButton(onClick = {
        TranscriptHistory.setFavorite(context, entry.id, !entry.favorite)
        TranscriptionRun.historyChanged()
    }) {
        Icon(
            painterResource(if (entry.favorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline),
            stringResource(if (entry.favorite) R.string.heardnote_unfavorite else R.string.heardnote_favorite),
            Modifier.size(24.dp), tint = if (entry.favorite) cs.primary else cs.onSurfaceVariant
        )
    }
}

@Composable
private fun SearchBar(
    query: String, match: Int, found: Int, onQuery: (String) -> Unit, onMatch: (Int) -> Unit, onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(R.string.heardnote_search_text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TactileIconButton(onClick = onClose) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.heardnote_search_clear), Modifier.size(24.dp))
        }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(label, fontSize = 17.sp, color = cs.onSurfaceVariant)
            BasicTextField(
                query, onQuery, singleLine = true, cursorBrush = SolidColor(cs.primary),
                textStyle = TextStyle(fontSize = 17.sp, color = cs.onSurface),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("heardnote/search/text")
                    .semantics { contentDescription = label }
            )
        }
        if (query.isNotBlank()) {
            Text(if (found == 0) "0" else "${match + 1}/$found", fontSize = 14.sp, color = cs.onSurfaceVariant)
            TactileIconButton(onClick = { onMatch((match - 1 + found) % found) }, enabled = found > 1) {
                Icon(painterResource(R.drawable.ic_chevron_up), stringResource(R.string.heardnote_previous), Modifier.size(24.dp))
            }
            TactileIconButton(onClick = { onMatch((match + 1) % found) }, enabled = found > 1) {
                Icon(painterResource(R.drawable.ic_chevron_down), stringResource(R.string.heardnote_next), Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun Transcript(
    entry: TranscriptHistory.Entry,
    lines: List<String>,
    position: Long,
    player: RecordingPlayer,
    matches: List<TextMatch>,
    match: Int,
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
    val found = matches.getOrNull(match)
    LaunchedEffect(found) { if (found != null) list.animateScrollToItem(found.line) }
    if (entry.text.isBlank()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            Text(stringResource(R.string.heardnote_no_text), color = cs.onSurfaceVariant)
            Button(onClick = onTranscribe, enabled = canTranscribe) {
                Text(stringResource(R.string.heardnote_transcribe))
            }
        }
        return
    }
    val byLine = remember(matches) { matches.groupBy { it.line } }
    LazyColumn(
        Modifier.fillMaxSize().testTag("heardnote/transcript"), state = list,
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        itemsIndexed(lines) { index, line ->
            val segment = entry.segments.getOrNull(index)
            val active = segment != null && index == current
            val text = buildAnnotatedString {
                append(line)
                byLine[index]?.forEach {
                    val chosen = it == found
                    addStyle(
                        SpanStyle(
                            background = if (chosen) cs.tertiary else cs.tertiaryContainer,
                            color = if (chosen) cs.onTertiary else cs.onTertiaryContainer
                        ), it.start, it.end
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (active) cs.primaryContainer else Color.Transparent)
                    .clickable(enabled = segment != null && segment.startMs >= 0) {
                        segment?.let { player.playFrom(it.startMs.toInt()) }
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                if (segment != null) Text(
                    playbackClock(segment.startMs), fontSize = 12.sp, lineHeight = 26.sp,
                    fontFamily = FontFamily.Monospace, modifier = Modifier.width(60.dp),
                    color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant
                )
                Text(
                    text, fontSize = 17.sp, lineHeight = 26.sp,
                    color = if (active) cs.onPrimaryContainer else cs.onSurface
                )
            }
        }
    }
}
