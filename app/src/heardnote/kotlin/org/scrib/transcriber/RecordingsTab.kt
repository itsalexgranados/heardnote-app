package org.scrib.transcriber

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The app's front page, after Google Recorder: every recording by day, a search over names and
// texts, and one button to record.
@Composable
internal fun RecordingsTab(
    history: List<TranscriptHistory.Entry>,
    // Favorites are a view of their own, over the same recordings.
    folderOpen: Boolean,
    onFolder: (Boolean) -> Unit,
    // A file being transcribed, and the recording whose text is still being completed.
    run: TranscribeUi?,
    finishing: RecordingUi?,
    onRecord: () -> Unit,
    onOpen: (TranscriptHistory.Entry, Boolean) -> Unit,
    onOpenRun: () -> Unit,
    onCancelRun: () -> Unit,
    onCancelFinishing: () -> Unit,
    // The recordings picked with a long press; while there are any, a tap picks instead of opening.
    selection: List<String>,
    onSelection: (List<String>) -> Unit,
    header: (@Composable () -> Unit)?
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val favorites = remember(history) { history.filter { it.favorite } }
    // Taking the last star away leaves nothing to look at in there.
    val inFolder = folderOpen && favorites.isNotEmpty()
    LaunchedEffect(inFolder) { onFolder(inFolder) }
    val search = remember(history, inFolder) { RecordingSearch(if (inFolder) favorites else history) }
    val shown = remember(search, query) { search.find(query) }
    val months = remember(shown) { shown.groupBy { YearMonth.from(dayOf(it.savedAtMs)) } }
    val focus = LocalFocusManager.current
    // A recording being transcribed has to stay where its text will be written.
    val isBusy = { id: String -> run?.historyId == id || finishing?.historyId == id }
    val picked = remember(history, selection, run?.historyId, finishing?.historyId) {
        history.filter { it.id in selection && !isBusy(it.id) }
    }
    val selecting = picked.isNotEmpty()
    LaunchedEffect(picked.size) { if (picked.size != selection.size) onSelection(picked.map { it.id }) }
    fun toggle(id: String) = onSelection(if (id in selection) selection - id else selection + id)
    BackHandler(query.isNotEmpty() || inFolder || selecting) {
        if (selecting) onSelection(emptyList()) else if (query.isNotEmpty()) query = "" else onFolder(false)
        focus.clearFocus()
    }
    Column(Modifier.fillMaxSize()) {
        if (selecting) SelectionBar(
            picked,
            onSelectAll = { onSelection((selection + shown.map { it.id }.filterNot(isBusy)).distinct()) },
            onDone = { onSelection(emptyList()) }
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("heardnote/recordings"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp)
            ) {
                if (header != null && !inFolder) item(key = "header") { header() }
                if (history.isNotEmpty() && !inFolder) item(key = "search") { SearchField(query) { query = it } }
                if (inFolder) {
                    if (!selecting) item(key = "folder") { FolderHeader { onFolder(false) } }
                } else if (favorites.isNotEmpty() && query.isBlank()) {
                    item(key = "folder") { FavoritesFolder(favorites.size, enabled = !selecting) { focus.clearFocus(); onFolder(true) } }
                }
                if (run != null && !inFolder && query.isBlank() && history.none { it.id == run.historyId }) {
                    item(key = "run") { RunRow(run, onOpenRun, onCancelRun) }
                }
                if (shown.isEmpty() && run == null) {
                    item(key = "empty") {
                        Text(
                            if (query.isBlank()) stringResource(R.string.heardnote_empty)
                            else stringResource(R.string.heardnote_no_matches, query.trim()),
                            fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 72.dp, bottom = 16.dp)
                        )
                        // After installing again the folder has to be pointed at once more.
                        if (query.isBlank() && !inFolder) RecordingFolderPicker { _, choose ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TactileTextButton(onClick = choose) { Text(stringResource(R.string.heardnote_folder_existing)) }
                            }
                        }
                    }
                }
                months.forEach { (month, entries) ->
                    item(key = "month:$month") {
                        Text(
                            monthLabel(month), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface,
                            modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 12.dp)
                        )
                    }
                    items(entries, key = { it.id }) { entry ->
                        val running = run?.takeIf { it.historyId == entry.id }
                        val completing = finishing?.historyId == entry.id
                        RecordingRow(
                            context, entry, query,
                            busy = running != null || completing,
                            percent = running?.percent ?: -1,
                            selected = if (selecting) entry.id in selection else null,
                            onOpen = {
                                focus.clearFocus()
                                if (!selecting) onOpen(entry, false) else if (!isBusy(entry.id)) toggle(entry.id)
                            },
                            onPlay = { focus.clearFocus(); onOpen(entry, true) },
                            onCancel = if (running != null) onCancelRun else onCancelFinishing,
                            onSelect = { focus.clearFocus(); toggle(entry.id) }
                        )
                    }
                }
            }
            val recordLabel = stringResource(R.string.nav_record)
            if (!inFolder && !selecting) Surface(
                onClick = withTapFeedback { focus.clearFocus(); onRecord() }, enabled = finishing == null,
                shape = CircleShape, color = if (finishing == null) cs.primary else cs.surfaceContainer,
                contentColor = if (finishing == null) cs.onPrimary else cs.onSurfaceVariant, shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp).size(76.dp)
                    .testTag("heardnote/record").semantics { contentDescription = recordLabel }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_tab_mic), null, Modifier.size(34.dp))
                }
            }
        }
    }
}

@Composable
private fun FavoritesFolder(count: Int, enabled: Boolean, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = withTapFeedback(onOpen), enabled = enabled, color = cs.secondaryContainer, contentColor = cs.onSecondaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("heardnote/favorites")
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_star_filled), null, Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(
                stringResource(R.string.heardnote_favorites), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Surface(color = cs.surface, contentColor = cs.onSurface, shape = CircleShape) {
                Text(
                    count.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 26.dp).padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun FolderHeader(onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TactileIconButton(onClick = onBack) {
            Icon(
                painterResource(R.drawable.ic_heardnote_back), stringResource(R.string.heardnote_back_label),
                Modifier.size(24.dp), tint = cs.onSurface
            )
        }
        Text(
            stringResource(R.string.heardnote_favorites), fontSize = 20.sp, fontWeight = FontWeight.Medium,
            color = cs.onSurface, modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(R.string.heardnote_search)
    Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_heardnote_search), null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(label, fontSize = 15.sp, color = cs.onSurfaceVariant)
                BasicTextField(
                    query, onQuery, singleLine = true, cursorBrush = SolidColor(cs.primary),
                    textStyle = TextStyle(fontSize = 15.sp, color = cs.onSurface),
                    modifier = Modifier.fillMaxWidth().testTag("heardnote/search")
                        .semantics { contentDescription = label }
                )
            }
            if (query.isNotEmpty()) TactileIconButton(onClick = { onQuery("") }) {
                Icon(
                    painterResource(R.drawable.ic_close), stringResource(R.string.heardnote_search_clear),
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
    // Null while nothing is being picked.
    selected: Boolean?,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onSelect: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val length by produceState(AudioLengths.known(entry.audio), entry.audio) {
        value = withContext(Dispatchers.IO) { AudioLengths.of(context, entry.audio) }
    }
    val excerpt = remember(entry.text, query) { if (query.isBlank()) null else searchExcerpt(entry.text, query) }
    val locale = LocalConfiguration.current.locales[0]
    val time = remember(entry.savedAtMs, locale) {
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMMjmm"), locale)
            .format(Date(entry.savedAtMs))
    }
    Surface(
        color = if (selected == true) cs.secondaryContainer else cs.surfaceContainer, shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            .semantics { if (selected != null) this.selected = selected }
    ) {
        Column(
            Modifier.combinedClickable(
                onClick = onOpen,
                onLongClick = if (busy) null else onSelect,
                onLongClickLabel = stringResource(R.string.heardnote_select)
            ).padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 18.dp)
        ) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (entry.favorite) Icon(
                    painterResource(R.drawable.ic_star_filled), stringResource(R.string.heardnote_favorites),
                    Modifier.padding(end = 6.dp).size(20.dp), tint = cs.primary
                )
                Text(
                    entry.title ?: entry.fileName, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                    color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                if (busy) {
                    TactileTextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                } else if (selected != null) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape, modifier = Modifier.size(26.dp),
                            color = if (selected) cs.primary else Color.Transparent, contentColor = cs.onPrimary,
                            border = if (selected) null else BorderStroke(2.dp, cs.outline)
                        ) {
                            if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.padding(4.dp))
                        }
                    }
                } else if (entry.audio != null) {
                    TactileIconButton(onClick = onPlay) {
                        Icon(
                            painterResource(R.drawable.ic_heardnote_play), stringResource(R.string.heardnote_play),
                            Modifier.size(26.dp), tint = cs.primary
                        )
                    }
                }
            }
            Column(Modifier.padding(end = 8.dp)) {
                Row {
                    Text(time, fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(
                        if (entry.audio == null) stringResource(R.string.heardnote_text_only)
                        else length?.let(::playbackClock).orEmpty(),
                        fontSize = 13.sp, color = cs.onSurfaceVariant
                    )
                }
                if (excerpt != null) Text(
                    excerpt, fontSize = 13.sp, lineHeight = 18.sp, color = cs.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                )
                if (busy) {
                    Progress(percent)
                } else if (entry.audio != null) {
                    if (entry.text.isBlank()) Text(
                        stringResource(R.string.heardnote_no_text), fontSize = 13.sp, color = cs.primary
                    )
                    SoundLine(entry, length ?: 0L)
                }
            }
        }
    }
}

@Composable
private fun RunRow(run: TranscribeUi, onOpen: () -> Unit, onCancel: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = withTapFeedback(onOpen), color = cs.surfaceContainer, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("heardnote/run")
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
        if (percent < 0) stringResource(R.string.heardnote_in_progress)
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
private fun monthLabel(month: YearMonth): String {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = if (month.year == YearMonth.now().year) "LLLL" else "LLLL yyyy"
    return DateTimeFormatter.ofPattern(pattern, locale).format(month).replaceFirstChar { it.titlecase(locale) }
}

// Kept files never change, so each one is opened only once to learn how long it is.
internal object AudioLengths {
    private val lengths = ConcurrentHashMap<String, Long>()

    fun known(audio: String?): Long? = audio?.let(lengths::get)

    fun of(context: Context, audio: String?): Long? {
        known(audio)?.let { return it }
        val file = RecordingLibrary.file(context, audio) ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?.also { lengths[audio.orEmpty()] = it }
        } catch (e: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
