package org.scrib.transcriber

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The app's front page, after Google Recorder: every recording by day, a search over names and
// texts, and one button to record.
@Composable
internal fun RecordingsTab(
    history: List<TranscriptHistory.Entry>,
    // A file being transcribed, and the recording whose text is still being completed.
    run: TranscribeUi?,
    finishing: RecordingUi?,
    onRecord: () -> Unit,
    onOpen: (TranscriptHistory.Entry, Boolean) -> Unit,
    onOpenRun: () -> Unit,
    onCancelRun: () -> Unit,
    onCancelFinishing: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    header: (@Composable () -> Unit)?
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val search = remember(history) { RecordingSearch(history) }
    val shown = remember(search, query) { search.find(query) }
    val days = remember(shown) { shown.groupBy { dayOf(it.savedAtMs) } }
    val focus = LocalFocusManager.current
    BackHandler(query.isNotEmpty()) { query = ""; focus.clearFocus() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().testTag("grabadora/recordings"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp)
        ) {
            if (header != null) item(key = "header") { header() }
            if (history.isNotEmpty()) item(key = "search") { SearchField(query) { query = it } }
            if (run != null && query.isBlank() && history.none { it.id == run.historyId }) {
                item(key = "run") { RunRow(run, onOpenRun, onCancelRun) }
            }
            if (shown.isEmpty() && run == null) {
                item(key = "empty") {
                    Text(
                        if (query.isBlank()) stringResource(R.string.grabadora_empty)
                        else stringResource(R.string.grabadora_no_matches, query.trim()),
                        fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 72.dp)
                    )
                }
            }
            days.forEach { (day, entries) ->
                item(key = "day:$day") {
                    Text(
                        dayLabel(day), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = cs.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 4.dp)
                    )
                }
                items(entries, key = { it.id }) { entry ->
                    val running = run?.takeIf { it.historyId == entry.id }
                    val completing = finishing?.historyId == entry.id
                    RecordingRow(
                        context, entry, query,
                        busy = running != null || completing,
                        percent = running?.percent ?: -1,
                        onOpen = { focus.clearFocus(); onOpen(entry, false) },
                        onPlay = { focus.clearFocus(); onOpen(entry, true) },
                        onCancel = if (running != null) onCancelRun else onCancelFinishing,
                        onRename = { renameId = entry.id },
                        onDelete = { deleteId = entry.id }
                    )
                }
            }
        }
        val recordLabel = stringResource(R.string.nav_record)
        Surface(
            onClick = withTapFeedback { focus.clearFocus(); onRecord() }, enabled = finishing == null,
            shape = CircleShape, color = if (finishing == null) cs.error else cs.surfaceContainer,
            contentColor = if (finishing == null) cs.onError else cs.onSurfaceVariant, shadowElevation = 4.dp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp).size(76.dp)
                .testTag("grabadora/record").semantics { contentDescription = recordLabel }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_tab_mic), null, Modifier.size(34.dp))
            }
        }
    }
    renameId?.let { id ->
        history.firstOrNull { it.id == id }?.let { entry ->
            RenameDialog(
                entry.title ?: entry.fileName,
                onDismiss = { renameId = null }, onRename = { renameId = null; onRename(id, it) }
            )
        }
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.grabadora_delete_title)) },
            text = { Text(stringResource(R.string.grabadora_delete_message)) },
            confirmButton = {
                TactileTextButton(onClick = { deleteId = null; onDelete(id) }) {
                    Text(stringResource(R.string.action_delete), color = cs.error)
                }
            },
            dismissButton = {
                TactileTextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(R.string.grabadora_search)
    Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_grabadora_search), null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(label, fontSize = 15.sp, color = cs.onSurfaceVariant)
                BasicTextField(
                    query, onQuery, singleLine = true, cursorBrush = SolidColor(cs.primary),
                    textStyle = TextStyle(fontSize = 15.sp, color = cs.onSurface),
                    modifier = Modifier.fillMaxWidth().testTag("grabadora/search")
                        .semantics { contentDescription = label }
                )
            }
            if (query.isNotEmpty()) TactileIconButton(onClick = { onQuery("") }) {
                Icon(
                    painterResource(R.drawable.ic_close), stringResource(R.string.grabadora_search_clear),
                    Modifier.size(20.dp), tint = cs.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordingRow(
    context: Context,
    entry: TranscriptHistory.Entry,
    query: String,
    busy: Boolean,
    percent: Int,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val length by produceState(AudioLengths.known(entry.audio), entry.audio) {
        value = withContext(Dispatchers.IO) { AudioLengths.of(context, entry.audio) }
    }
    val excerpt = remember(entry.text, query) { if (query.isBlank()) null else searchExcerpt(entry.text, query) }
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(entry.savedAtMs))
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(
                onClick = onOpen,
                // A recording being transcribed has to stay where its text will be written.
                onLongClick = if (busy) null else ({ menu = true }),
                onLongClickLabel = stringResource(R.string.grabadora_more)
            ).padding(start = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title ?: entry.fileName, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                    color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(
                        time,
                        if (entry.audio == null) stringResource(R.string.grabadora_text_only) else length?.let(::lengthText)
                    ).joinToString(", "),
                    fontSize = 13.sp, color = cs.onSurfaceVariant
                )
                when {
                    busy -> Progress(percent)
                    excerpt != null -> Text(
                        excerpt, fontSize = 13.sp, lineHeight = 18.sp, color = cs.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                    )
                    entry.text.isBlank() -> Text(
                        stringResource(R.string.grabadora_no_text), fontSize = 13.sp, color = cs.primary
                    )
                }
            }
            if (busy) {
                TactileTextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            } else if (entry.audio != null) {
                TactileIconButton(onClick = onPlay) {
                    Icon(
                        painterResource(R.drawable.ic_grabadora_play), stringResource(R.string.grabadora_play),
                        Modifier.size(26.dp), tint = cs.onSurface
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.history_rename)) }, onClick = { menu = false; onRename() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete), color = cs.error) },
                onClick = { menu = false; onDelete() }
            )
        }
    }
    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun RunRow(run: TranscribeUi, onOpen: () -> Unit, onCancel: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = withTapFeedback(onOpen), color = cs.surfaceContainer, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("grabadora/run")
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    run.fileName, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = cs.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (run.batchTotal > 1) Text(
                    stringResource(R.string.transcribe_batch_position, run.batchIndex + 1, run.batchTotal),
                    fontSize = 13.sp, color = cs.onSurfaceVariant
                )
                Progress(run.percent)
            }
            TactileTextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun Progress(percent: Int) {
    val cs = MaterialTheme.colorScheme
    Text(
        if (percent < 0) stringResource(R.string.grabadora_in_progress)
        else stringResource(R.string.transcribing_pct, percent),
        fontSize = 13.sp, color = cs.primary
    )
    Spacer(Modifier.height(6.dp))
    if (percent < 0) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(
            progress = { percent.coerceIn(0, 100) / 100f }, drawStopIndicator = {}, modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.grabadora_today)
        today.minusDays(1) -> stringResource(R.string.grabadora_yesterday)
        else -> DateFormat.getDateInstance(DateFormat.LONG)
            .format(Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()))
    }
}

// Kept files never change, so each one is opened only once to learn how long it is.
private object AudioLengths {
    private val lengths = ConcurrentHashMap<String, Long>()

    fun known(audio: String?): Long? = audio?.let(lengths::get)

    fun of(context: Context, audio: String?): Long? {
        known(audio)?.let { return it }
        val file = RecordingLibrary.file(context, audio) ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?.also { lengths[file.name] = it }
        } catch (e: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
