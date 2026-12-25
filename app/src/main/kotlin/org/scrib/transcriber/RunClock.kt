package org.scrib.transcriber

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import java.util.Locale
import kotlinx.coroutines.delay

internal enum class RunStage(@StringRes val label: Int) {
    Preparing(R.string.run_stats_preparing),
    Transcribing(R.string.run_stats_transcribing)
}

internal fun TranscribeUi.runStage(): RunStage =
    if (audioPrepared || percent >= 0 || text.isNotBlank()) RunStage.Transcribing else RunStage.Preparing

internal fun formatRunClock(ms: Long, locale: Locale): String {
    val seconds = ms.coerceAtLeast(0) / 1_000
    return if (seconds < 3_600) {
        String.format(locale, "%02d:%02d", seconds / 60, seconds % 60)
    } else {
        String.format(locale, "%d:%02d:%02d", seconds / 3_600, seconds / 60 % 60, seconds % 60)
    }
}

// What a run is doing and for how long it has been at it.
@Composable
internal fun RunClock(t: TranscribeUi) {
    val start = t.startedAtElapsedMs
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    var now by remember(start) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(start) {
        if (start == null) return@LaunchedEffect
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1_000L - (now - start).coerceAtLeast(0L) % 1_000L)
        }
    }
    val stage = stringResource(t.runStage().label)
    Text(
        if (start == null) stage
        else stringResource(R.string.run_stats_elapsed, stage, formatRunClock(now - start, locale)),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
