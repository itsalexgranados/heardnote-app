package org.scrib.transcriber

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// The models that understand a language, the most suitable first. An empty language stands for the
// ones that are not listed by name, which only the models for nearly every language understand.
internal fun modelsFor(language: String, roomy: Boolean): List<String> {
    val suitable = ModelCatalog.MODELS.filter { model ->
        ModelCatalog.languages(model.fileName).let { it == null || language in it }
    }
    val first = FirstModel.choices(language, roomy)
    return suitable.sortedWith(
        compareBy<WhisperModel> { first.indexOf(it.fileName).let { at -> if (at < 0) first.size else at } }
            .thenByDescending { it.tier }
    ).map { it.fileName }
}

internal class ModelsPageState(
    val locale: Locale,
    val roomy: Boolean,
    val codes: List<String>,
    typed: MutableState<String>,
    opened: MutableState<String?>
) {
    var query by typed
    // One language at a time, so that the list stays short.
    var open by opened
}

@Composable
internal fun rememberModelsPage(): ModelsPageState {
    val context = LocalContext.current
    val locales = LocalConfiguration.current.locales
    // The language chosen in the welcome, or else the phone's own.
    val spoken = remember { ModelManager.language(context).orEmpty() }
    val codes = remember(locales) { (listOf(spoken).filter { it.isNotEmpty() } + languageCodes(locales)).distinct() }
    val typed = rememberSaveable { mutableStateOf("") }
    val opened = rememberSaveable { mutableStateOf<String?>(codes.first()) }
    return remember(codes) { ModelsPageState(locales[0], FirstModel.parakeetFits(context), codes, typed, opened) }
}

// What the phone already has, and below it everything there is to download, by language.
internal fun LazyListScope.modelsPage(
    page: ModelsPageState, state: ScribUiState, actions: Actions, onRequestDelete: (String) -> Unit, status: @Composable () -> Unit
) {
    val all = state.standard + state.custom
    val own = all.filter { it.state != RowState.NotDownloaded }
    val rows = state.standard.associateBy { it.id }
    if (own.isNotEmpty()) {
        item(key = "own") { SettingsSection(R.string.heardnote_models_own) }
        items(own, key = { "own:" + it.id }) { CompactModelRow(it, actions, onRequestDelete) }
    }
    item(key = "status") { status() }
    item(key = "download") {
        SettingsSection(R.string.heardnote_models_by_language)
        SearchField(page.query, stringResource(R.string.heardnote_models_search), onClose = null, Modifier.padding(top = 4.dp, bottom = 8.dp)) {
            page.query = it
        }
    }
    val query = page.query.trim()
    val named = if (query.isEmpty()) emptyList() else foldForSearch(query).let { wanted ->
        state.standard.filter { wanted in foldForSearch(it.name) }
    }
    items(named, key = { "named:" + it.id }) { CompactModelRow(it, actions, onRequestDelete) }
    val found = findLanguages(page.codes, query, page.locale)
    // The rest of the languages of the world go last, and only without a search.
    for (code in if (query.isEmpty()) found + "" else found) {
        val models = modelsFor(code, page.roomy).mapNotNull(rows::get)
        val open = page.open == code || (query.isNotEmpty() && found.size == 1)
        item(key = "language:$code") {
            LanguageHeader(
                if (code.isEmpty()) stringResource(R.string.heardnote_models_other_languages) else languageName(code, page.locale),
                models.size, open
            ) { page.open = if (open) null else code }
        }
        if (open) items(models, key = { "language:$code:" + it.id }) {
            CompactModelRow(it, actions, onRequestDelete, recommended = it.id == models.first().id)
        }
    }
    if (named.isEmpty() && found.isEmpty()) item(key = "none") {
        Text(
            stringResource(R.string.heardnote_no_matches, query), fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp)
        )
    }
}

@Composable
private fun LanguageHeader(name: String, count: Int, open: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val state = stringResource(if (open) R.string.heardnote_group_open else R.string.heardnote_group_closed)
    Row(
        Modifier.fillMaxWidth().testTag("heardnote/models/language").semantics { stateDescription = state }
            .clickable(onClick = withTapFeedback(onToggle)).heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 17.sp, fontWeight = if (open) FontWeight.SemiBold else FontWeight.Normal, color = cs.onSurface)
            Text(pluralStringResource(R.plurals.heardnote_models_count, count, count), fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        Icon(
            painterResource(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down), null,
            Modifier.padding(horizontal = 12.dp).size(24.dp), tint = cs.onSurfaceVariant
        )
    }
}
