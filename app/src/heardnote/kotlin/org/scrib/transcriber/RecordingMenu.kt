package org.scrib.transcriber

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MenuPage { Options, Share, Rename, Delete }

// Everything that can be done with a recording, in the order Google Recorder has it. The actions
// left null don't apply where the menu was opened.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordingMenu(
    entry: TranscriptHistory.Entry,
    onClose: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onOpenText: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onTranscribe: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    speed: Float = 1f,
    onSpeed: ((Float) -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio = remember(entry.audio) { RecordingLibrary.file(context, entry.audio) }
    val title = entry.title ?: entry.fileName
    var page by rememberSaveable(entry.id) { mutableStateOf(MenuPage.Options) }
    val saveAudio = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(audioType(audio))
    ) { uri: Uri? ->
        if (uri == null || audio == null) onClose() else scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")!!.use { out ->
                        audio.inputStream().use { it.copyTo(out) }
                    }
                }.isSuccess
            }
            Toast.makeText(
                context, if (saved) R.string.heardnote_audio_saved else R.string.heardnote_audio_save_failed,
                Toast.LENGTH_SHORT
            ).show()
            onClose()
        }
    }
    when (page) {
        MenuPage.Rename -> RenameDialog(title, onDismiss = onClose, onRename = { onClose(); onRename(it) })
        MenuPage.Delete -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.heardnote_delete_title)) },
            text = { Text(stringResource(R.string.heardnote_delete_message)) },
            confirmButton = {
                TactileTextButton(onClick = { onClose(); onDelete() }) {
                    Text(stringResource(R.string.action_delete), color = cs.error)
                }
            },
            dismissButton = {
                TactileTextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) }
            }
        )
        else -> ModalBottomSheet(
            onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = cs.surfaceContainerLow
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
            ) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = cs.onSurface,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    TactileIconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close), Modifier.size(22.dp))
                    }
                }
                if (page == MenuPage.Options) {
                    val length by produceState(AudioLengths.known(entry.audio), entry.audio) {
                        value = withContext(Dispatchers.IO) { AudioLengths.of(context, entry.audio) }
                    }
                    Fact(
                        R.drawable.ic_heardnote_clock,
                        DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date(entry.savedAtMs))
                    )
                    val size = audio?.let { Formatter.formatShortFileSize(context, it.length()) }
                    Fact(
                        R.drawable.ic_heardnote_phone,
                        listOfNotNull(stringResource(R.string.heardnote_on_device), length?.let(::lengthText), size)
                            .joinToString(", ")
                    )
                    Spacer(Modifier.height(16.dp))
                    Group(
                        listOfNotNull(
                            Option(R.drawable.ic_edit, R.string.heardnote_edit_title) { page = MenuPage.Rename },
                            Option(R.drawable.ic_action_share, R.string.action_share) { page = MenuPage.Share },
                            onEdit?.takeIf { audio != null }?.let {
                                Option(R.drawable.ic_heardnote_cut, R.string.heardnote_edit_audio) { onClose(); it() }
                            },
                            Option(R.drawable.ic_heardnote_delete, R.string.action_delete) { page = MenuPage.Delete }
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Group(
                        listOfNotNull(
                            onSearch?.takeIf { entry.text.isNotBlank() }?.let {
                                Option(R.drawable.ic_heardnote_search, R.string.heardnote_search_text) { onClose(); it() }
                            },
                            onTranscribe?.takeIf { audio != null }?.let {
                                Option(
                                    R.drawable.ic_heardnote_retranscribe,
                                    if (entry.text.isBlank()) R.string.heardnote_transcribe
                                    else R.string.heardnote_transcribe_again
                                ) { onClose(); it() }
                            },
                            onSpeed?.let {
                                val next = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
                                Option(
                                    R.drawable.ic_heardnote_speed, R.string.heardnote_speed, speedText(speed)
                                ) { it(next) }
                            }
                        )
                    )
                } else {
                    Spacer(Modifier.height(16.dp))
                    Group(
                        listOfNotNull(
                            audio?.let {
                                Option(R.drawable.ic_action_share, R.string.heardnote_share_audio) {
                                    onClose()
                                    shareAudio(context, it, title)
                                }
                            },
                            Option(R.drawable.ic_heardnote_text, R.string.heardnote_share_text) {
                                onClose()
                                shareText(context, entry.text, title)
                            }.takeIf { entry.text.isNotBlank() },
                            audio?.let {
                                Option(R.drawable.ic_action_save, R.string.heardnote_save_audio) {
                                    saveAudio.launch("${title.removeSuffix(".${it.extension}")}.${it.extension}")
                                }
                            },
                            Option(R.drawable.ic_action_copy, R.string.heardnote_text_options) {
                                onClose()
                                onOpenText()
                            }.takeIf { entry.text.isNotBlank() }
                        )
                    )
                }
            }
        }
    }
}

private class Option(val icon: Int, val label: Int, val value: String? = null, val onClick: () -> Unit)

@Composable
private fun Fact(icon: Int, text: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.padding(start = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Text(text, fontSize = 14.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun Group(options: List<Option>) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            val top = if (index == 0) 24.dp else 4.dp
            val bottom = if (index == options.lastIndex) 24.dp else 4.dp
            Surface(
                onClick = withTapFeedback(option.onClick), color = cs.surfaceContainerHigh,
                shape = RoundedCornerShape(top, top, bottom, bottom), modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(option.icon), null, Modifier.size(24.dp), tint = cs.onSurface)
                    Spacer(Modifier.width(24.dp))
                    Text(stringResource(option.label), fontSize = 17.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                    if (option.value != null) Surface(color = cs.primary, shape = CircleShape) {
                        Text(
                            option.value, fontSize = 14.sp, color = cs.onPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.5f, 0.75f)

internal fun speedText(speed: Float): String =
    java.text.NumberFormat.getInstance().apply { maximumFractionDigits = 2 }.format(speed) + "×"

private fun sharedName(audio: File, title: String) =
    "${title.removeSuffix(".${audio.extension}").replace('/', '-')}.${audio.extension}"

private fun sharedUri(context: Context, audio: File, title: String): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", audio, sharedName(audio, title))

// Several at once: the audio of those that have it and the text of those that only have text.
internal fun shareRecordings(context: Context, entries: List<TranscriptHistory.Entry>) {
    val sounds = entries.mapNotNull { entry ->
        RecordingLibrary.file(context, entry.audio)?.let { it to (entry.title ?: entry.fileName) }
    }
    val texts = entries.filter { RecordingLibrary.file(context, it.audio) == null && it.text.isNotBlank() }
        .joinToString("\n\n") { "${it.title ?: it.fileName}\n${it.text}" }
    if (sounds.isEmpty()) {
        if (texts.isNotEmpty()) shareText(context, texts, entries.singleOrNull()?.title.orEmpty())
        return
    }
    if (sounds.size == 1 && texts.isEmpty()) return shareAudio(context, sounds[0].first, sounds[0].second)
    val uris = ArrayList(sounds.map { (audio, title) -> sharedUri(context, audio, title) })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (texts.isNotEmpty()) send.putExtra(Intent.EXTRA_TEXT, texts)
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    context.startActivity(Intent.createChooser(send, null))
}

private fun audioType(audio: File?): String = when (audio?.extension) {
    null -> "audio/*"
    "wav" -> "audio/x-wav"
    // Some phones would call it MP3.
    "m4a" -> "audio/mp4"
    else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(audio.extension) ?: "audio/*"
}

private fun shareAudio(context: Context, audio: File, title: String) {
    val name = sharedName(audio, title)
    val uri = sharedUri(context, audio, title)
    val send = Intent(Intent.ACTION_SEND).setType(audioType(audio))
        .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser passes the permission on only for what is in the clip.
    send.clipData = ClipData.newRawUri(name, uri)
    context.startActivity(Intent.createChooser(send, null))
}

private fun shareText(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, title)
    context.startActivity(Intent.createChooser(send, null))
}
