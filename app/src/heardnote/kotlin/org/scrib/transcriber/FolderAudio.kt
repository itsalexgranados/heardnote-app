package org.scrib.transcriber

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

// Android hides the audio of the folder that this installation didn't record, so when the folder was
// already there the app offers to show it, once. The texts next to it are not audio, so for them the
// folder has to be opened too.
@Composable
internal fun FolderAudioOffer() {
    val context = LocalContext.current
    val waiting by RecordingFolder.earlier.collectAsState()
    var texts by rememberSaveable { mutableStateOf(false) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null && RecordingFolder.accept(context, tree) != null) {
            RecordingFolder.forget()
            RecordingLibrary.refresh(context)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            RecordingFolder.forget()
            RecordingLibrary.refresh(context)
            texts = RecordingFolder.hasNotes(context)
        } else Toast.makeText(context, R.string.heardnote_earlier_denied, Toast.LENGTH_LONG).show()
    }
    if (waiting) PermissionReason(
        R.string.heardnote_existing_title, R.string.heardnote_existing_message,
        about = RecordingFolder.label(context).orEmpty(),
        onContinue = { RecordingFolder.earlierDone(context); permission.launch(RecordingFolder.readPermission()) },
        onDismiss = { RecordingFolder.earlierDone(context) }
    )
    if (texts) PermissionReason(
        R.string.heardnote_earlier_texts_title, R.string.heardnote_earlier_texts_message,
        onContinue = { texts = false; runCatching { folder.launch(RecordingFolder.start(context)) } },
        onDismiss = { texts = false }
    )
}
