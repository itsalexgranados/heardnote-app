package org.scrib.transcriber

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// After installing the app again Android hides what the previous installation saved, so this says so.
@Composable
internal fun EarlierRecordings() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val waiting by RecordingFolder.earlier.collectAsState()
    AudioSearch { search ->
        if (waiting) Surface(
            color = cs.surfaceContainer, shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("heardnote/earlier")
        ) {
            Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 6.dp)) {
                Text(
                    stringResource(R.string.heardnote_earlier_title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface
                )
                Text(
                    stringResource(R.string.heardnote_earlier_message), fontSize = 14.sp, lineHeight = 20.sp,
                    color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, end = 8.dp)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TactileTextButton(onClick = { RecordingFolder.earlierDone(context) }) {
                        Text(stringResource(R.string.heardnote_not_now))
                    }
                    TactileTextButton(onClick = search) { Text(stringResource(R.string.heardnote_find_button)) }
                }
            }
        }
    }
}

// Looks for audio all over the phone and lets the user pick the folders to list. Reading the audio
// takes a permission; the texts next to it are not audio, so for them the folder has to be opened too.
@Composable
internal fun AudioSearch(content: @Composable (search: () -> Unit) -> Unit) {
    val context = LocalContext.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var texts by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null && RecordingFolder.accept(context, tree) != null) {
            RecordingFolder.forget()
            RecordingLibrary.refresh(context)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) searching = true
        else Toast.makeText(context, R.string.heardnote_earlier_denied, Toast.LENGTH_LONG).show()
    }
    content {
        if (RecordingFolder.canReadAll(context)) searching = true else permission.launch(RecordingFolder.readPermission())
    }
    if (searching) FoundFolders(onDismiss = { searching = false }) { picked ->
        searching = false
        RecordingFolder.add(context, picked.filterNot { it.listed }.map { it.path })
        RecordingFolder.earlierDone(context)
        RecordingLibrary.refresh(context)
        texts = picked.firstOrNull { it.texts }?.path
    }
    texts?.let { path ->
        PermissionReason(
            R.string.heardnote_earlier_texts_title, R.string.heardnote_earlier_texts_message,
            onContinue = { texts = null; runCatching { folder.launch(RecordingFolder.start(File(path))) } },
            onDismiss = { texts = null }
        )
    }
}

@Composable
private fun FoundFolders(onDismiss: () -> Unit, onDone: (List<RecordingFolder.AudioFolder>) -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var found by remember { mutableStateOf<List<RecordingFolder.AudioFolder>?>(null) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(Unit) {
        val folders = withContext(Dispatchers.IO) { RecordingFolder.search(context) }
        picked = folders.filter { it.likely }.mapTo(HashSet()) { it.path }
        found = folders
    }
    val folders = found
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (folders == null) R.string.heardnote_find_searching
                    else if (folders.isEmpty()) R.string.heardnote_find_none else R.string.heardnote_find_title
                )
            )
        },
        text = {
            if (folders == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (folders.isEmpty()) Text(stringResource(R.string.heardnote_find_none_message))
            else LazyColumn(Modifier.heightIn(max = 360.dp).testTag("heardnote/found")) {
                items(folders, key = { it.path }) { folder ->
                    val on = folder.path in picked
                    Row(
                        Modifier.fillMaxWidth().toggleable(on || folder.listed, enabled = !folder.listed, role = Role.Checkbox) {
                            picked = if (on) picked - folder.path else picked + folder.path
                        }.heightIn(min = 56.dp).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(folder.label, fontSize = 16.sp, color = cs.onSurface)
                            Text(
                                pluralStringResource(R.plurals.heardnote_find_count, folder.count, folder.count) +
                                    if (folder.listed) ", " + stringResource(R.string.heardnote_find_listed) else "",
                                fontSize = 13.sp, color = cs.onSurfaceVariant
                            )
                        }
                        Checkbox(on || folder.listed, onCheckedChange = null, enabled = !folder.listed, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {
            if (folders != null) TactileTextButton(onClick = { onDone(folders.filter { it.listed || it.path in picked }) }) {
                Text(stringResource(if (picked.isEmpty()) R.string.action_close else R.string.heardnote_find_add))
            }
        },
        dismissButton = {
            if (folders == null || picked.isNotEmpty()) TactileTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
