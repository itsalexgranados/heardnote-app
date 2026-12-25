package org.scrib.transcriber

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// What the app remembers about its own first steps.
internal object FirstSteps {
    private const val PREFS = "first_steps"
    private const val WELCOMED = "welcomed"
    private const val NOTICES_ASKED = "notices_asked"

    enum class Connection { None, Metered, Free }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun welcomePending(context: Context): Boolean =
        BuildConfig.LOCAL_MODELS && !prefs(context).getBoolean(WELCOMED, false)

    fun welcomed(context: Context) = prefs(context).edit().putBoolean(WELCOMED, true).apply()

    fun canRecord(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // Asked only once: the app works the same without them.
    fun shouldAskNotices(context: Context): Boolean = Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
        !prefs(context).getBoolean(NOTICES_ASKED, false)

    fun noticesAsked(context: Context) = prefs(context).edit().putBoolean(NOTICES_ASKED, true).apply()

    // Recording and showing it are one decision for the user, so both are requested together.
    fun recordPermissions(context: Context): Array<String> =
        if (shouldAskNotices(context)) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.RECORD_AUDIO)

    fun connection(context: Context): Connection {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return when {
            manager?.activeNetwork == null -> Connection.None
            manager.isActiveNetworkMetered -> Connection.Metered
            else -> Connection.Free
        }
    }
}

// Two short steps: what the app does, and the model that will turn speech into text.
@Composable
internal fun WelcomeScreen(modelOnly: Boolean, onDownload: (String) -> Unit, onClose: () -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(modelOnly) }
    BackHandler(choosing) { if (modelOnly) onClose() else choosing = false }
    Surface(Modifier.fillMaxSize().testTag("heardnote/welcome"), color = MaterialTheme.colorScheme.background) {
        if (choosing) ModelStep(modelOnly, onDownload, onClose) else HelloStep { choosing = true }
    }
}

@Composable
private fun Step(content: @Composable () -> Unit, buttons: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 40.dp, bottom = 16.dp)) { content() }
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { buttons() }
    }
}

@Composable
private fun MainButton(text: String, tag: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = withTapFeedback(onClick), color = cs.primary, contentColor = cs.onPrimary, shape = CircleShape,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(tag)
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun HelloStep(onNext: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Step(content = {
        HeardnoteMark(64.dp)
        Text(
            stringResource(R.string.heardnote_welcome_title), fontSize = 32.sp, lineHeight = 38.sp,
            fontWeight = FontWeight.Bold, color = cs.onBackground, modifier = Modifier.padding(top = 28.dp, bottom = 12.dp)
        )
        Promise(R.drawable.ic_tab_mic, R.string.heardnote_welcome_record, R.string.heardnote_welcome_record_sub)
        Promise(R.drawable.ic_heardnote_text, R.string.heardnote_welcome_text, R.string.heardnote_welcome_text_sub)
        Promise(R.drawable.ic_heardnote_phone, R.string.heardnote_welcome_private, R.string.heardnote_welcome_private_sub)
    }) {
        MainButton(stringResource(R.string.heardnote_continue), "heardnote/welcome/next", onNext)
    }
}

@Composable
private fun Promise(icon: Int, title: Int, detail: Int) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = CircleShape) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, Modifier.size(22.dp))
            }
        }
        Column(Modifier.padding(start = 16.dp)) {
            Text(stringResource(title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            Text(
                stringResource(detail), fontSize = 15.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun ModelStep(modelOnly: Boolean, onDownload: (String) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val roomy = remember { FirstModel.parakeetFits(context) }
    // An empty code stands for several languages, or for letting the model find out.
    var language by rememberSaveable { mutableStateOf(locale.language) }
    var chosen by rememberSaveable(language) { mutableStateOf(FirstModel.recommend(language, roomy)) }
    var ask by rememberSaveable { mutableStateOf<FirstSteps.Connection?>(null) }
    val model = ModelCatalog.byFileName(chosen) ?: return
    val size = model.approxBytes / 1_000_000
    val download = {
        // Parakeet hears the language by itself; Whisper does better when it is told.
        if (language.isNotEmpty() && FirstModel.usesLanguage(chosen)) ModelManager.setLanguage(context, language)
        else ModelManager.clearLanguage(context)
        onDownload(chosen)
    }
    Step(content = {
        Text(
            stringResource(R.string.heardnote_model_title), fontSize = 28.sp, lineHeight = 34.sp,
            fontWeight = FontWeight.Bold, color = cs.onBackground
        )
        Text(
            stringResource(R.string.heardnote_model_intro), fontSize = 16.sp, lineHeight = 23.sp,
            color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
        )
        FieldLabel(R.string.heardnote_model_language)
        LanguageField(language, locale) { language = it }
        FieldLabel(R.string.heardnote_model_model)
        ModelField(FirstModel.choices(language, roomy), chosen, FirstModel.recommend(language, roomy)) { chosen = it }
        Text(
            stringResource(R.string.heardnote_model_later), fontSize = 14.sp, lineHeight = 20.sp,
            color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp)
        )
    }) {
        MainButton(stringResource(R.string.heardnote_model_download, size), "heardnote/welcome/download") {
            val connection = FirstSteps.connection(context)
            if (connection == FirstSteps.Connection.Free) download() else ask = connection
        }
        TactileTextButton(onClick = onClose, modifier = Modifier.padding(top = 4.dp)) {
            Text(stringResource(if (modelOnly) R.string.action_cancel else R.string.heardnote_model_skip), fontSize = 15.sp)
        }
    }
    ask?.let { connection ->
        val offline = connection == FirstSteps.Connection.None
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(stringResource(if (offline) R.string.heardnote_offline_title else R.string.heardnote_metered_title)) },
            text = {
                Text(
                    if (offline) stringResource(R.string.heardnote_offline_message)
                    else stringResource(R.string.heardnote_metered_message, size)
                )
            },
            confirmButton = {
                TactileTextButton(onClick = { ask = null; if (!offline) download() }) {
                    Text(stringResource(if (offline) R.string.action_close else R.string.action_download))
                }
            },
            dismissButton = {
                if (!offline) TactileTextButton(onClick = { ask = null }) { Text(stringResource(R.string.heardnote_metered_wait)) }
            }
        )
    }
}

@Composable
private fun FieldLabel(text: Int) {
    Text(
        stringResource(text), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 28.dp, bottom = 8.dp)
    )
}

@Composable
private fun LanguageField(code: String, locale: Locale, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val detect = stringResource(R.string.heardnote_language_any)
    fun name(of: String) = if (of.isEmpty()) detect else Locale.forLanguageTag(of).getDisplayLanguage(locale)
        .replaceFirstChar { it.titlecase(locale) }
    var open by remember { mutableStateOf(false) }
    val codes = remember(locale) {
        val collator = java.text.Collator.getInstance(locale)
        (LanguageCatalog.LANGUAGES.map { it.code } + ModelCatalog.PARAKEET_LANGUAGES + locale.language)
            .distinct().sortedWith { a, b -> collator.compare(name(a), name(b)) }
    }
    Box {
        Surface(
            onClick = withTapFeedback { open = true }, color = cs.surfaceContainer, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("heardnote/welcome/language")
        ) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name(code), fontSize = 17.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
            (listOf("") + codes).forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(name(option), fontSize = 16.sp, fontWeight = if (option == code) FontWeight.Bold else FontWeight.Normal)
                    },
                    onClick = { open = false; onPick(option) }
                )
            }
        }
    }
}

// Closed it shows the model in use; open, every model that suits the language and the phone.
@Composable
private fun ModelField(options: List<String>, chosen: String, recommended: String, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    Surface(
        color = cs.surfaceContainer, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.5.dp, cs.primary),
        modifier = Modifier.fillMaxWidth().animateContentSize().testTag("heardnote/welcome/model")
    ) {
        Column(if (open) Modifier.selectableGroup() else Modifier) {
            if (!open) {
                Surface(onClick = withTapFeedback { open = true }, color = Color.Transparent) {
                    ModelLine(chosen, chosen == recommended) {
                        Icon(
                            painterResource(R.drawable.ic_chevron_down), stringResource(R.string.heardnote_model_others),
                            Modifier.size(22.dp), tint = cs.onSurfaceVariant
                        )
                    }
                }
            } else options.forEach { option ->
                Box(Modifier.selectable(option == chosen, role = Role.RadioButton) { onPick(option); open = false }) {
                    ModelLine(option, option == recommended) { RadioButton(option == chosen, onClick = null) }
                }
            }
        }
    }
}

@Composable
private fun ModelLine(fileName: String, recommended: Boolean, end: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val model = ModelCatalog.byFileName(fileName) ?: return
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    model.displayName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (recommended) Surface(
                    color = cs.primary, contentColor = cs.onPrimary, shape = CircleShape, modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(
                        stringResource(R.string.heardnote_recommended), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                stringResource(FirstModel.reason(fileName)), fontSize = 14.sp, lineHeight = 20.sp,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                stringResource(R.string.heardnote_model_size, model.approxBytes / 1_000_000), fontSize = 14.sp,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        end()
    }
}

// Says what a permission is for before Android asks for it.
@Composable
internal fun PermissionReason(title: Int, message: Int, onContinue: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(message)) },
        confirmButton = { TactileTextButton(onClick = onContinue) { Text(stringResource(R.string.heardnote_continue)) } },
        dismissButton = { TactileTextButton(onClick = onDismiss) { Text(stringResource(R.string.heardnote_not_now)) } }
    )
}

// The app's icon without its background: two bars of sound that become three lines of text.
@Composable
internal fun HeardnoteMark(height: Dp, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Canvas(modifier.height(height).width(height * (61f / 58f))) {
        val unit = size.height / 58f
        fun line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
            color, Offset((x1 - 24f) * unit, (y1 - 25f) * unit), Offset((x2 - 24f) * unit, (y2 - 25f) * unit),
            10f * unit, StrokeCap.Round
        )
        line(cs.primary, 29f, 43f, 29f, 65f)
        line(cs.primary, 46f, 30f, 46f, 78f)
        line(cs.onBackground, 64f, 34f, 80f, 34f)
        line(cs.onBackground, 64f, 54f, 80f, 54f)
        line(cs.onBackground, 64f, 74f, 70f, 74f)
    }
}
