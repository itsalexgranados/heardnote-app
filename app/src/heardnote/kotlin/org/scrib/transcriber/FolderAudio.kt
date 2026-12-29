package org.scrib.transcriber

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

// Audio moved to the folder later on is hidden too, and the app can't tell that it is there.
@Composable
internal fun FolderAudioEntry() {
    val readable by RecordingFolder.readable.collectAsState()
    SettingsRow(
        stringResource(R.string.heardnote_other_audio),
        stringResource(if (readable) R.string.heardnote_other_audio_shown else R.string.heardnote_other_audio_hidden),
        tag = "heardnote/settings/other", onClick = if (readable) null else RecordingFolder::offerEarlier
    )
}

// Android hides what this installation didn't save in the folder, so when the folder was already there
// the app offers to bring it back, once. Audio takes a permission; the texts next to it are not audio,
// so for them the folder has to be opened too. Both are explained together and asked in a row.
@Composable
internal fun FolderAudioOffer() {
    val context = LocalContext.current
    val waiting by RecordingFolder.earlier.collectAsState()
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
            if (RecordingFolder.hasNotes(context)) runCatching { folder.launch(RecordingFolder.start(context)) }
        } else Toast.makeText(context, R.string.heardnote_earlier_denied, Toast.LENGTH_LONG).show()
    }
    if (waiting) {
        val texts = remember { RecordingFolder.hasNotes(context) }
        PermissionReason(
            if (texts) R.string.heardnote_earlier_title else R.string.heardnote_existing_title,
            if (texts) R.string.heardnote_earlier_message else R.string.heardnote_existing_message,
            about = RecordingFolder.label(context).orEmpty(),
            onContinue = { RecordingFolder.earlierDone(context); permission.launch(RecordingFolder.readPermission()) },
            onDismiss = { RecordingFolder.earlierDone(context) }
        )
    }
}
