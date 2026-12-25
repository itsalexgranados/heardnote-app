package org.scrib.transcriber

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// After installing the app again Android hides what the previous installation saved. Reading the audio
// takes a permission; the texts are not audio, so for them the folder has to be opened too.
@Composable
internal fun EarlierRecordings() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val waiting by RecordingFolder.earlier.collectAsState()
    var texts by rememberSaveable { mutableStateOf(false) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val picked = tree?.let { RecordingFolder.accept(context, it) } ?: return@rememberLauncherForActivityResult
        RecordingFolder.use(context, picked)
        RecordingLibrary.refresh(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            RecordingFolder.earlierDone(context)
            RecordingLibrary.refresh(context)
            texts = RecordingFolder.hasNotes(context)
        } else {
            Toast.makeText(context, R.string.heardnote_earlier_denied, Toast.LENGTH_LONG).show()
        }
    }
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
                stringResource(R.string.heardnote_earlier_message, RecordingFolder.label(context).orEmpty()),
                fontSize = 14.sp, lineHeight = 20.sp, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, end = 8.dp)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TactileTextButton(onClick = { RecordingFolder.earlierDone(context) }) {
                    Text(stringResource(R.string.heardnote_not_now))
                }
                TactileTextButton(onClick = { permission.launch(RecordingFolder.readPermission()) }) {
                    Text(stringResource(R.string.heardnote_earlier_show))
                }
            }
        }
    }
    if (texts) PermissionReason(
        R.string.heardnote_earlier_texts_title, R.string.heardnote_earlier_texts_message,
        onContinue = { texts = false; runCatching { folder.launch(RecordingFolder.start(context)) } },
        onDismiss = { texts = false }
    )
}
