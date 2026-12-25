package org.scrib.transcriber

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.Collator
import java.util.Locale

internal fun languageName(code: String, locale: Locale): String =
    Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }

// Found by its name in the language of the app, in its own language or in English.
internal fun findLanguages(codes: List<String>, query: String, locale: Locale): List<String> {
    val wanted = foldForSearch(query.trim())
    if (wanted.isEmpty()) return codes
    return codes.filter { code ->
        listOf(locale, Locale.forLanguageTag(code), Locale.ENGLISH)
            .any { wanted in foldForSearch(languageName(code, it)) }
    }
}

// An empty code stands for several languages, or for letting the model find out.
@Composable
internal fun LanguagePicker(chosen: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val locales = LocalConfiguration.current.locales
    val locale = locales[0]
    var query by rememberSaveable { mutableStateOf("") }
    val codes = remember(locale) {
        val collator = Collator.getInstance(locale)
        (LanguageCatalog.LANGUAGES.map { it.code } + ModelCatalog.PARAKEET_LANGUAGES + locale.language)
            .distinct().sortedWith { a, b -> collator.compare(languageName(a, locale), languageName(b, locale)) }
    }
    // The phone's own languages come first; the search goes over all of them alike.
    val likely = remember(locales) { List(locales.size()) { locales[it].language }.distinct() }
    val found = remember(codes, likely, query) {
        if (query.isBlank()) likely + (codes - likely.toSet()) else findLanguages(codes, query, locale)
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag("heardnote/languages"), color = cs.background) {
            Column(Modifier.safeDrawingPadding()) {
                Text(
                    stringResource(R.string.heardnote_model_language), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    color = cs.onBackground, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)
                )
                SearchField(query, stringResource(R.string.heardnote_language_search), onClose = onDismiss) { query = it }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                    if (query.isBlank()) item(key = "any") {
                        LanguageRow(stringResource(R.string.heardnote_language_any), chosen?.isEmpty() == true) { onPick("") }
                    }
                    items(found, key = { it }) { code ->
                        LanguageRow(languageName(code, locale), code == chosen) { onPick(code) }
                    }
                    if (found.isEmpty()) item(key = "none") {
                        Text(
                            stringResource(R.string.heardnote_no_matches, query.trim()), fontSize = 15.sp,
                            color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(name: String, chosen: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = withTapFeedback(onClick)).heightIn(min = 52.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name, fontSize = 17.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            color = if (chosen) cs.primary else cs.onBackground, modifier = Modifier.weight(1f)
        )
        if (chosen) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = cs.primary)
    }
}
