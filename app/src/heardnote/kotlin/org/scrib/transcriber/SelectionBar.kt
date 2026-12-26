package org.scrib.transcriber

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Takes the place of the title while recordings are being picked: how many there are and what can be
// done with all of them at once.
@Composable
internal fun SelectionBar(selected: List<TranscriptHistory.Entry>, onSelectAll: () -> Unit, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    val starred = selected.all { it.favorite }
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TactileIconButton(onClick = onDone) {
            Icon(
                painterResource(R.drawable.ic_close), stringResource(R.string.action_cancel),
                Modifier.size(24.dp), tint = cs.onBackground
            )
        }
        Text(
            pluralStringResource(R.plurals.heardnote_selected, selected.size, selected.size),
            fontSize = 20.sp, fontWeight = FontWeight.Medium, color = cs.onBackground,
            modifier = Modifier.weight(1f).padding(start = 8.dp)
        )
        Box {
            TactileIconButton(onClick = { menu = true }, modifier = Modifier.testTag("heardnote/selection/menu")) {
                Icon(
                    painterResource(R.drawable.ic_heardnote_more), stringResource(R.string.heardnote_more),
                    Modifier.size(24.dp), tint = cs.onBackground
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun Item(icon: Int, label: Int, onClick: () -> Unit) = DropdownMenuItem(
                    text = { Text(stringResource(label), fontSize = 16.sp) },
                    leadingIcon = { Icon(painterResource(icon), null, Modifier.size(22.dp)) },
                    onClick = withTapFeedback { menu = false; onClick() }
                )
                if (selected.size == 1) Item(R.drawable.ic_edit, R.string.heardnote_rename) { renaming = true }
                Item(R.drawable.ic_heardnote_delete, R.string.action_delete) { confirm = true }
                Item(R.drawable.ic_check, R.string.heardnote_select_all, onSelectAll)
                Item(R.drawable.ic_action_share, R.string.action_share) {
                    shareRecordings(context, selected)
                    onDone()
                }
                Item(
                    if (starred) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                    if (starred) R.string.heardnote_unfavorite else R.string.heardnote_favorite
                ) {
                    RecordingLibrary.setFavorite(context, selected.map { it.id }, !starred)
                    onDone()
                }
            }
        }
    }
    val single = selected.singleOrNull()
    if (renaming && single != null) RenameDialog(single.shownTitle, onDismiss = { renaming = false }) {
        renaming = false
        RecordingLibrary.rename(context, single.id, it)
        onDone()
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(pluralStringResource(R.plurals.heardnote_delete_selected, selected.size, selected.size)) },
        text = { Text(pluralStringResource(R.plurals.heardnote_delete_selected_message, selected.size)) },
        confirmButton = {
            TactileTextButton(onClick = {
                confirm = false
                RecordingLibrary.deleteEntries(context, selected.map { it.id })
                onDone()
            }) { Text(stringResource(R.string.action_delete), color = cs.error) }
        },
        dismissButton = {
            TactileTextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
