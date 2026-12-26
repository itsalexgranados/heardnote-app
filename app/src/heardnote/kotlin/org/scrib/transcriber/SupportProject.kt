package org.scrib.transcriber

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val AUTHOR = "Alex Granados"
private const val AUTHOR_PAGE = "https://alexgranados.com"
private const val DONATE_PAGE = "https://heardnote.alexgranados.com/#donate"

// Red, so supporting the project stands out among the settings.
private val HeartRed = Color(0xFFE5484D)

// How many transcriptions were made on this phone, also those deleted since. It never leaves the phone.
internal object TranscriptionCount {
    private const val PREFS = "transcription_count"
    private const val TOTAL = "total"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // The first time, the ones made before there was a count are added too.
    fun add(context: Context, earlier: () -> Int) {
        val prefs = prefs(context)
        val before = if (prefs.contains(TOTAL)) prefs.getInt(TOTAL, 0) else earlier()
        prefs.edit().putInt(TOTAL, before + 1).apply()
    }

    fun get(context: Context): Int = prefs(context).getInt(TOTAL, 0)
}

internal fun Context.openPage(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: RuntimeException) {
        Toast.makeText(this, getString(R.string.heardnote_no_browser, url), Toast.LENGTH_LONG).show()
    }
}

// [text] with [part] in its "%1$s", drawn in [style].
internal fun withStyledPart(text: String, part: String, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text.substringBefore("%1\$s"))
    withStyle(style) { append(part) }
    append(text.substringAfter("%1\$s", ""))
}

// [listed] is how many texts are in the lists now: after reinstalling, more than were counted.
@Composable
internal fun SupportProject(listed: Int) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val total = maxOf(listed, remember(listed) { TranscriptionCount.get(context) })
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp).testTag("heardnote/settings/support")) {
        Icon(painterResource(R.drawable.ic_heardnote_heart), null, Modifier.size(24.dp), tint = HeartRed)
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.heardnote_support), fontSize = 16.sp, color = cs.onSurface)
            if (total > 0) Paragraph(
                withStyledPart(
                    stringResource(R.string.heardnote_support_used),
                    pluralStringResource(R.plurals.heardnote_support_count, total, total),
                    SpanStyle(fontWeight = FontWeight.Bold, color = cs.onSurface)
                )
            )
            Paragraph(AnnotatedString(stringResource(R.string.heardnote_support_open)))
            Paragraph(AnnotatedString(stringResource(R.string.heardnote_support_few)))
            val tap = tapFeedback()
            FilledTonalButton(onClick = { tap(); context.openPage(DONATE_PAGE) }) {
                Icon(painterResource(R.drawable.ic_heardnote_open), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.heardnote_donate))
            }
        }
    }
}

@Composable
private fun Paragraph(text: AnnotatedString) =
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun MadeBy() {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().testTag("heardnote/settings/author")
            .clickableRow(RectangleShape) { context.openPage(AUTHOR_PAGE) }
            .heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            withStyledPart(
                stringResource(R.string.heardnote_made_by), AUTHOR,
                SpanStyle(color = cs.primary, textDecoration = TextDecoration.Underline)
            ),
            fontSize = 16.sp, color = cs.onSurface
        )
    }
}
