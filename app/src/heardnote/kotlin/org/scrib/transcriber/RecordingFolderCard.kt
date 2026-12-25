package org.scrib.transcriber

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Picks the folder, asks to read what other apps left in it, and only then starts using it.
@Composable
internal fun RecordingFolderPicker(content: @Composable (folder: String, choose: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var label by remember { mutableStateOf(RecordingFolder.label(context)) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var explain by rememberSaveable { mutableStateOf(false) }
    fun apply() {
        val folder = picked?.let(::File) ?: return
        picked = null
        scope.launch {
            if (!withContext(Dispatchers.IO) { RecordingFolder.usable(context, folder) }) {
                Toast.makeText(context, R.string.heardnote_folder_denied, Toast.LENGTH_LONG).show()
                return@launch
            }
            RecordingFolder.use(context, folder)
            label = RecordingFolder.label(context)
            RecordingLibrary.refresh(context)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { apply() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree == null) return@rememberLauncherForActivityResult
        val folder = RecordingFolder.accept(context, tree)
        if (folder == null) {
            Toast.makeText(context, R.string.heardnote_folder_unsupported, Toast.LENGTH_LONG).show()
        } else {
            picked = folder.path
            if (RecordingFolder.canReadAll(context)) apply() else explain = true
        }
    }
    content(label ?: stringResource(R.string.heardnote_folder_private)) {
        try {
            picker.launch(RecordingFolder.start(context))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.heardnote_folder_unsupported, Toast.LENGTH_LONG).show()
        }
    }
    if (explain) PermissionReason(
        R.string.heardnote_folder_permission_title, R.string.heardnote_folder_permission_message,
        onContinue = { explain = false; permission.launch(RecordingFolder.readPermission()) },
        onDismiss = { explain = false; apply() }
    )
}
