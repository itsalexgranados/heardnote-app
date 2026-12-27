package org.scrib.transcriber

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class RecordingFilter(val label: Int, val empty: Int, val matches: (TranscriptHistory.Entry) -> Boolean) {
    All(R.string.heardnote_filter_all, R.string.heardnote_empty, { true }),
    Favorites(R.string.heardnote_favorites, R.string.heardnote_favorites_empty, { it.favorite }),
    NoText(R.string.heardnote_filter_no_text, R.string.heardnote_no_text_empty, { it.audio != null && it.text.isBlank() })
}

// The app's front page: every recording by day, a search over names and texts, and one button to
// record. The files that were transcribed have a page just like it.
@Composable
internal fun RecordingsTab(
    history: List<TranscriptHistory.Entry>,
    // Whether the history is known yet; until then an empty list means nothing.
    ready: Boolean,
    transcribed: Boolean,
    canAdd: Boolean,
    searching: Boolean,
    onSearching: (Boolean) -> Unit,
    // A file being transcribed, and the recording whose text is still being completed.
    run: TranscribeUi?,
    finishing: RecordingUi?,
    onAdd: () -> Unit,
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
    var filter by rememberSaveable { mutableStateOf(RecordingFilter.All) }
    val search = remember(history, filter) { RecordingSearch(history.filter(filter.matches)) }
    val shown = remember(search, query) { search.find(query) }
    val months = remember(shown) { shown.groupBy { YearMonth.from(dayOf(it.savedAtMs)) } }
    val focus = LocalFocusManager.current
    val earlier by RecordingFolder.earlier.collectAsState()
    // A recording being transcribed has to stay where its text will be written.
    val isBusy = { id: String -> run?.historyId == id || finishing?.historyId == id }
    val picked = remember(history, selection, run?.historyId, finishing?.historyId) {
        history.filter { it.id in selection && !isBusy(it.id) }
    }
    val selecting = picked.isNotEmpty()
    LaunchedEffect(picked.size) { if (picked.size != selection.size) onSelection(picked.map { it.id }) }
    fun toggle(id: String) = onSelection(if (id in selection) selection - id else selection + id)
    fun closeSearch() {
        query = ""
        focus.clearFocus()
        onSearching(false)
    }
    BackHandler(searching || filter != RecordingFilter.All || selecting) {
        if (selecting) onSelection(emptyList()) else if (searching) closeSearch() else filter = RecordingFilter.All
    }
    Column(Modifier.fillMaxSize()) {
        if (selecting) SelectionBar(
            picked,
            onSelectAll = { onSelection((selection + shown.map { it.id }.filterNot(isBusy)).distinct()) },
            onDone = { onSelection(emptyList()) }
        )
        if (history.isNotEmpty()) {
            if (searching && !selecting) SearchField(query, stringResource(R.string.heardnote_search), onClose = ::closeSearch) { query = it }
            FilterChips(filter) { focus.clearFocus(); filter = it }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("heardnote/recordings"),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                if (!searching && !selecting && !transcribed) item(key = "earlier") { EarlierRecordings() }
                if (header != null) item(key = "header") { Box(Modifier.padding(horizontal = 16.dp)) { header() } }
                if (run != null && query.isBlank() && run.historyId == null) {
                    item(key = "run") { RunRow(run, onOpenRun, onCancelRun) }
                }
                if (ready && shown.isEmpty() && run == null) {
                    item(key = "empty") {
                        Text(
                            if (query.isBlank()) stringResource(
                                if (history.isNotEmpty()) filter.empty
                                else if (transcribed) R.string.heardnote_transcribed_empty else R.string.heardnote_empty
                            )
                            else stringResource(R.string.heardnote_no_matches, query.trim()),
                            fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 72.dp, bottom = 16.dp)
                        )
                        if (query.isBlank() && history.isEmpty() && !earlier && !transcribed) AudioSearch { search ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TactileTextButton(onClick = search) { Text(stringResource(R.string.heardnote_folder_existing)) }
                            }
                        }
                    }
                }
                months.forEach { (month, entries) ->
                    item(key = "month:$month") {
                        Text(
                            monthLabel(month), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp)
                        )
                    }
                    itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = cs.outlineVariant)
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
            if (!selecting) AddButton(
                if (transcribed) R.string.heardnote_transcribe_files else R.string.nav_record,
                if (transcribed) R.drawable.ic_tab_graphic_eq else R.drawable.ic_tab_mic,
                if (transcribed) "heardnote/transcribe" else "heardnote/record",
                canAdd, Modifier.align(Alignment.BottomCenter)
            ) { focus.clearFocus(); onAdd() }
        }
    }
}

@Composable
private fun AddButton(label: Int, icon: Int, tag: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = withTapFeedback(onClick), enabled = enabled, shape = CircleShape,
        color = if (enabled) cs.primary else cs.surfaceContainer,
        contentColor = if (enabled) cs.onPrimary else cs.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().background(cs.background).padding(horizontal = 16.dp, vertical = 12.dp).height(60.dp)
            .testTag(tag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        ) {
            Icon(painterResource(icon), null, Modifier.size(24.dp))
            Text(stringResource(label), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FilterChips(chosen: RecordingFilter, onPick: (RecordingFilter) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RecordingFilter.entries.forEach { filter ->
            val on = filter == chosen
            Box(
                Modifier.heightIn(min = 48.dp).selectable(
                    on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab,
                    onClick = withTapFeedback { onPick(filter) }
                ).testTag("heardnote/filter/${filter.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(filter.label), fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    color = if (on) cs.inverseOnSurface else cs.onSurface,
                    modifier = Modifier.clip(CircleShape).background(if (on) cs.inverseSurface else cs.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
internal fun SearchField(
    query: String,
    label: String,
    // Null for a field that is always there and waits to be tapped.
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp),
    onQuery: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (onClose != null) focus.requestFocus() }
    Surface(color = cs.surfaceContainer, shape = CircleShape, modifier = modifier.fillMaxWidth()) {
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
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("heardnote/search")
                        .semantics { contentDescription = label }
                )
            }
            if (onClose != null || query.isNotEmpty()) TactileIconButton(onClick = { if (query.isEmpty()) onClose?.invoke() else onQuery("") }) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    stringResource(if (query.isEmpty()) R.string.action_close else R.string.heardnote_search_clear),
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
    // The start of the text, or the part that was searched for.
    val excerpt = remember(entry.text, query) {
        (if (query.isBlank()) null else searchExcerpt(entry.text, query))
            ?: entry.text.take(160).replace(Regex("\\s+"), " ").trim()
    }
    Column(
        Modifier.fillMaxWidth()
            .background(if (selected == true) cs.secondaryContainer else Color.Transparent)
            .semantics { if (selected != null) this.selected = selected }
            .combinedClickable(
                onClick = onOpen,
                onLongClick = if (busy || entry.partial) null else onSelect,
                onLongClickLabel = stringResource(R.string.heardnote_select)
            )
            // The play button brings its own margin.
            .padding(start = 20.dp, end = if (entry.audio == null) 20.dp else 8.dp, top = 22.dp, bottom = 16.dp)
    ) {
        Row(Modifier.padding(end = if (entry.audio == null) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val unread = stringResource(R.string.heardnote_unread)
            if (entry.unread && !busy) Box(
                Modifier.padding(end = 10.dp).size(10.dp).clip(CircleShape).background(cs.primary)
                    .semantics { contentDescription = unread }.testTag("heardnote/unread")
            )
            Text(
                entry.shownTitle, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (entry.favorite) Icon(
                painterResource(R.drawable.ic_star_filled), stringResource(R.string.heardnote_favorites),
                Modifier.padding(start = 8.dp).size(16.dp), tint = cs.primary
            )
            Text(
                if (entry.audio == null) stringResource(R.string.heardnote_text_only)
                else length?.let(::playbackClock).orEmpty(),
                fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp)
            )
            if (selected != null && !busy) Surface(
                shape = CircleShape, modifier = Modifier.padding(start = 12.dp).size(24.dp),
                color = if (selected) cs.primary else Color.Transparent, contentColor = cs.onPrimary,
                border = if (selected) null else BorderStroke(2.dp, cs.outline)
            ) {
                if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.padding(4.dp))
            }
        }
        if (busy) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Progress(percent) }
                TactileTextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            }
            return@Column
        }
        Row(Modifier.padding(top = 2.dp, end = if (entry.audio == null) 0.dp else 12.dp)) {
            Text(
                dayLabel(dayOf(entry.savedAtMs)), fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
                color = cs.onSurface, maxLines = 1, modifier = Modifier.padding(end = 10.dp)
            )
            Text(
                excerpt.ifEmpty { stringResource(R.string.heardnote_no_text) }, fontSize = 14.sp, lineHeight = 19.sp,
                color = if (excerpt.isEmpty()) cs.primary else cs.onSurfaceVariant,
                maxLines = if (query.isBlank()) 1 else 2, overflow = TextOverflow.Ellipsis
            )
        }
        if (entry.audio != null) Row(
            Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            SoundLine(entry, length ?: 0L, Modifier.weight(1f).padding(end = if (selected == null) 0.dp else 12.dp))
            if (selected == null) TactileIconButton(onClick = onPlay) {
                Icon(
                    painterResource(R.drawable.ic_heardnote_play), stringResource(R.string.heardnote_play),
                    Modifier.size(24.dp), tint = cs.onSurface
                )
            }
        }
    }
}

@Composable
private fun RunRow(run: TranscribeUi, onOpen: () -> Unit, onCancel: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = withTapFeedback(onOpen), color = cs.surfaceContainer, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).testTag("heardnote/run")
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    withoutExtension(run.fileName), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = cs.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (run.batchTotal > 1) Text(
                    stringResource(R.string.transcribe_batch_position, run.batchIndex + 1, run.batchTotal),
                    fontSize = 13.sp, color = cs.onSurfaceVariant
                )
                // The text shows up while it is being written.
                Text(
                    run.text.takeLast(160).replace(Regex("\\s+"), " ").trim()
                        .ifEmpty { stringResource(R.string.transcribe_background_hint) },
                    fontSize = 14.sp, lineHeight = 19.sp, color = cs.onSurfaceVariant, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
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
        WaitingBar()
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

// The month is already in the heading.
@Composable
private fun dayLabel(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    if (day == today) return stringResource(R.string.heardnote_today)
    if (day == today.minusDays(1)) return stringResource(R.string.heardnote_yesterday)
    return DateTimeFormatter.ofPattern("EEE d", locale).format(day).replaceFirstChar { it.titlecase(locale) }
}

// Kept files never change, so each one is opened only once to learn how long it is.
internal object AudioLengths {
    private val lengths = ConcurrentHashMap<String, Long>()

    fun known(audio: String?): Long? = audio?.let(lengths::get)

    fun restore(audio: String, length: Long) {
        lengths.putIfAbsent(audio, length)
    }

    fun forget(audio: String) {
        lengths.remove(audio)
    }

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
