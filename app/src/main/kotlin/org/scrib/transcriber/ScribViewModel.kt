package org.scrib.transcriber

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RowState { NotDownloaded, Downloading, Installed, Active, Failed }

data class ModelRow(
    val id: String,
    val name: String,
    val badge: String,
    val multilingual: Boolean,
    val sizeMb: Int,
    val tier: Int,
    val recommended: Boolean,
    val custom: Boolean,
    val state: RowState,
    val progress: Int,
    val pinned: Boolean = false
)

data class ScribUiState(
    val firstRun: Boolean,
    val activeName: String?,
    val standard: List<ModelRow>,
    val custom: List<ModelRow>,
    val statusMsg: String,
    val statusError: Boolean,
    val skipSilence: Boolean,
    val vadSupported: Boolean,
    val transcribeAfterStop: Boolean,
    // Progress of the one-off VAD model download, or -1 when nothing is being fetched.
    val vadProgress: Int,
    val dictionaryEnabled: Boolean,
    val history: List<TranscriptHistory.Entry>,
    val pinnedIds: Set<String>
)

// A take in progress: how long it has been running and the recent microphone levels the meter
// draws, newest last.
data class RecordingUi(
    val elapsedMs: Long,
    val levels: List<Float>,
    val text: String = "",
    val finishing: Boolean = false,
    val live: Boolean = false,
    val paused: Boolean = false,
    // Whether the text is being written during the take or has to wait until it ends.
    val transcribing: Boolean = false,
    val title: String? = null,
    // The history entry, once the audio is safely there.
    val historyId: String? = null
)

data class TranscribeUi(
    val fileName: String,
    val text: String,
    val running: Boolean,
    val error: String?,
    val sourceUri: Uri? = null,
    val modelName: String? = null,
    val segments: List<TranscriptSegment> = emptyList(),
    val format: TranscriptFormat = TranscriptFormat.TXT,
    // How far whisper is through the audio, or -1 while the file is still being decoded.
    val percent: Int = -1,
    val etaMs: Long? = null,
    val batchIndex: Int = 0,
    val batchTotal: Int = 0,
    // The stretch of the file this run covers, or null for the whole recording.
    val range: AudioRange? = null,
    val startedAtElapsedMs: Long? = null,
    val audioPrepared: Boolean = false,
    // The history entry this run fills in, when the audio was already kept there.
    val historyId: String? = null,
    val audio: String? = null
) {
    // The completed plain text is authoritative: timed recording callbacks trim segments,
    // so rejoining them can lose spaces. Only timed exports need segment formatting.
    val formatted: String get() =
        if (format == TranscriptFormat.TXT || segments.isEmpty()) text else segments.format(format)
}

class ScribViewModel(app: Application) : AndroidViewModel(app) {

    private val downloads get() = ModelDownloads.state.value.active
    private val failed get() = ModelDownloads.state.value.failed
    private val vadPct get() = ModelDownloads.state.value.vadPercent

    @Volatile private var statusMsg = ""
    @Volatile private var statusError = false

    private val ctx get() = getApplication<Application>()
    private fun str(id: Int, vararg args: Any): String = ctx.getString(id, *args)

    private val _state = MutableStateFlow(build())
    val state: StateFlow<ScribUiState> = _state

    init {
        viewModelScope.launch {
            var status: ModelDownloads.Status? = null
            ModelDownloads.state.collect { snapshot ->
                if (snapshot.status !== status) {
                    status = snapshot.status
                    snapshot.status?.let {
                        statusMsg = it.message
                        statusError = it.error
                    }
                }
                push()
            }
        }
    }

    private fun push() { _state.value = build() }

    private fun build(): ScribUiState {
        val installed = ModelManager.installedFileNames(ctx).toHashSet()
        val active = ModelManager.activeFileName(ctx)
        val pinnedIds = ModelManager.pinnedModels(ctx)
        fun stateOf(f: String): RowState = when {
            downloads.containsKey(f) -> RowState.Downloading
            failed.contains(f) -> RowState.Failed
            installed.contains(f) -> if (f == active) RowState.Active else RowState.Installed
            else -> RowState.NotDownloaded
        }
        val standard = ModelCatalog.MODELS.map { m ->
            ModelRow(
                id = m.fileName, name = m.displayName,
                badge = listOfNotNull(
                    str(if (m.multilingual) R.string.badge_multilingual else R.string.badge_english_only),
                    m.license
                ).joinToString(" · "),
                multilingual = m.multilingual,
                sizeMb = (m.approxBytes / 1_000_000).toInt(), tier = m.tier,
                recommended = m.recommended, custom = false,
                state = stateOf(m.fileName), progress = downloads[m.fileName]?.percent ?: 0,
                pinned = m.fileName in pinnedIds
            )
        }
        val customFiles = LinkedHashSet<String>()
        customFiles.addAll(ModelManager.installedCustomFileNames(ctx))
        downloads.forEach { (f, p) -> if (p.model?.custom == true) customFiles.add(f) }
        val custom = customFiles.map { f ->
            val multi = !ModelCatalog.isEnglishOnly(f)
            ModelRow(
                id = f, name = f.removePrefix("ggml-").removeSuffix(".bin").removeSuffix(".gguf"),
                badge = str(if (multi) R.string.badge_multilingual else R.string.badge_english_only),
                multilingual = multi, sizeMb = 0,
                tier = downloads[f]?.model?.tier ?: 3, recommended = false, custom = true,
                state = stateOf(f), progress = downloads[f]?.percent ?: 0,
                pinned = f in pinnedIds
            )
        }.toMutableList()
        ModelManager.externalModel(ctx)?.let { (name, _) ->
            val id = ModelManager.EXTERNAL_PREFIX + name
            custom.add(
                0,
                ModelRow(
                    id = id, name = name, badge = str(R.string.badge_external),
                    multilingual = !ModelCatalog.isEnglishOnly(name),
                    sizeMb = (ModelManager.externalModelSize(ctx) / 1_000_000).toInt(),
                    tier = 3, recommended = false, custom = false,
                    state = if (id == active) RowState.Active else RowState.Installed, progress = 0,
                    pinned = id in pinnedIds
                )
            )
        }
        val activeFriendly = ModelManager.activeDisplayName(ctx)
        return ScribUiState(
            firstRun = installed.isEmpty() && downloads.isEmpty() && ModelManager.externalModel(ctx) == null,
            activeName = activeFriendly, standard = standard, custom = custom,
            statusMsg = statusMsg, statusError = statusError,
            skipSilence = ModelManager.skipSilence(ctx), vadProgress = vadPct,
            vadSupported = ModelManager.activeModelUsesVad(ctx),
            transcribeAfterStop = ModelManager.transcribeAfterStop(ctx),
            dictionaryEnabled = Dictionary.isEnabled(ctx),
            history = history(),
            pinnedIds = pinnedIds
        )
    }

    fun download(fileName: String) {
        val model = ModelCatalog.byFileName(fileName) ?: downloads[fileName]?.model ?: return
        startDownload(model)
    }

    private fun startDownload(model: WhisperModel, activateOnComplete: Boolean = false, statusLabel: String? = null) {
        ModelDownloads.model(ctx, model, activateOnComplete, statusLabel)
    }

    fun cancel(fileName: String) = ModelDownloads.cancel(fileName)

    // The setting only goes on once its detector is present, and can cancel a pending download.
    fun setSkipSilence(enabled: Boolean) {
        if (enabled && !ModelManager.activeModelUsesVad(ctx)) return
        if (!enabled) {
            ModelDownloads.cancelVad()
            ModelManager.setSkipSilence(ctx, false)
            push()
            return
        }
        if (ModelManager.isVadInstalled(ctx)) {
            ModelManager.setSkipSilence(ctx, true)
            push()
        } else {
            ModelDownloads.vad(ctx)
        }
    }

    fun setTranscribeAfterStop(enabled: Boolean) {
        ModelManager.setTranscribeAfterStop(ctx, enabled)
        push()
    }

    fun activate(fileName: String) {
        ModelManager.setActive(ctx, fileName)
        releaseSwitchedAwayModel()
        statusMsg = ""; statusError = false
        push()
        StateLog.log("model active: $fileName")
    }

    fun togglePinned(fileName: String) {
        ModelManager.togglePinned(ctx, fileName)
        push()
    }

    // Releasing blocks behind a running transcription, so it cannot happen on the main thread.
    private fun releaseSwitchedAwayModel() {
        viewModelScope.launch(Dispatchers.IO) { TranscriptionEngine.releaseAll() }
    }

    fun setupForLanguage(language: LanguageOption?) {
        if (language == null) {
            ModelManager.clearLanguage(ctx)
            statusMsg = str(R.string.status_lang_auto)
            statusError = false
            push()
            return
        }
        val f = language.recommendedFileName
        val model = ModelCatalog.byFileName(f) ?: return
        ModelManager.setLanguage(ctx, language.code)
        val langName = str(language.nameRes)
        if (ModelManager.installedFileNames(ctx).contains(f)) {
            ModelManager.setActive(ctx, f)
            releaseSwitchedAwayModel()
            statusMsg = str(R.string.status_lang_ready_active, langName, model.displayName)
            statusError = false
            push()
        } else {
            startDownload(
                model, activateOnComplete = true,
                statusLabel = str(R.string.status_lang_downloading, langName, model.displayName)
            )
        }
    }

    fun delete(fileName: String) {
        ModelManager.delete(ctx, fileName)
        ModelDownloads.clearFailure(fileName)
        push()
    }

    fun refresh() = push()

    fun addCustom(url: String) {
        val model = try {
            ModelManager.customModelFromUrl(url)
        } catch (e: Exception) {
            statusMsg = str(R.string.status_invalid_link); statusError = true; push(); return
        }
        statusMsg = str(R.string.status_fetching_from, hostOf(model.url))
        statusError = false
        startDownload(model)
    }

    fun importModel(uri: Uri, suggestedName: String?) {
        statusMsg = str(R.string.status_importing); statusError = false; push()
        viewModelScope.launch {
            try {
                val name = withContext(Dispatchers.IO) { ModelManager.importFromUri(ctx, uri, suggestedName) }
                statusMsg = str(R.string.status_imported, name); statusError = false
            } catch (e: Throwable) {
                statusMsg = str(R.string.status_import_failed, e.message ?: ""); statusError = true
            }
            push()
        }
    }

    fun importExternalModel(uri: Uri, suggestedName: String?) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { ModelManager.useSharedModel(ctx, uri, suggestedName) }
                releaseSwitchedAwayModel()
                statusMsg = if (result.inPlace) {
                    str(R.string.status_external_active, result.name)
                } else {
                    str(R.string.status_imported, result.name)
                }
                statusError = false
            } catch (e: Throwable) {
                statusMsg = str(R.string.status_import_failed, e.message ?: ""); statusError = true
            }
            push()
        }
    }

    private fun hostOf(url: String): String = try {
        Uri.parse(url).host ?: "huggingface.co"
    } catch (e: Exception) {
        "huggingface.co"
    }

    // The run itself lives outside the view model so that leaving the app cannot take it down.
    val transcription: StateFlow<TranscribeUi?> = TranscriptionRun.state

    init {
        TranscriptionRun.restore(ctx)
        if (RecordingForegroundService.state.value == null) RecordingLibrary.recover(ctx)
        viewModelScope.launch {
            TranscriptionRun.historyUpdates.collect {
                historyCache = null
                push()
            }
        }
    }

    fun transcribeFiles(items: List<Pair<Uri, String?>>, range: AudioRange? = null) {
        if (items.isEmpty()) return
        if (!TranscriptionRun.startFiles(ctx, items.map { (uri, name) -> uri to (name ?: "audio") }, range)) {
            toast(R.string.heardnote_busy)
        }
    }

    fun setTranscriptFormat(format: TranscriptFormat) {
        TranscriptionRun.setFormat(format)
    }

    fun saveTranscript(uri: Uri) {
        val text = transcription.value?.formatted ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = try {
                writeText(uri, text, "wt")
                true
            } catch (e: Throwable) {
                // Some providers reject the explicit truncate mode; retry with the default one.
                try {
                    writeText(uri, text, "w")
                    true
                } catch (e2: Throwable) {
                    false
                }
            }
            withContext(Dispatchers.Main) {
                val msg = if (ok) R.string.transcript_saved else R.string.transcript_save_failed
                Toast.makeText(ctx, str(msg), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun writeText(uri: Uri, text: String, mode: String) {
        val out = ctx.contentResolver.openOutputStream(uri, mode)
            ?: throw RuntimeException("Can't open $uri")
        out.bufferedWriter().use { it.write(text) }
    }

    fun cancelTranscription() {
        TranscriptionRun.cancel(ctx)
    }

    fun dismissTranscription() {
        TranscriptionRun.dismiss(ctx)
    }

    private var historyCache: List<TranscriptHistory.Entry>? = null

    private fun history(): List<TranscriptHistory.Entry> =
        historyCache ?: TranscriptHistory.load(ctx).also { historyCache = it }

    fun deleteHistoryEntry(id: String) = RecordingLibrary.deleteEntries(ctx, listOf(id))

    fun renameHistoryEntry(id: String, title: String) {
        TranscriptHistory.rename(ctx, id, title)
        historyCache = null
        push()
    }

    fun transcribeHistoryEntry(id: String) {
        history().firstOrNull { it.id == id }?.let { TranscriptionRun.startRecording(ctx, it) }
    }

    internal suspend fun saveReviewedCopy(source: TranscriptReviewSource, text: String): Boolean {
        val saved = withContext(Dispatchers.IO) {
            TranscriptHistory.saveReviewedCopy(ctx, source, text)
        }
        if (saved) {
            historyCache = null
            push()
        }
        return saved
    }

    fun saveHistoryEntryToFile(id: String, uri: Uri, format: TranscriptFormat) {
        val entry = history().firstOrNull { it.id == id } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val text = entry.formatForExport(format) ?: return@launch
            val ok = try {
                writeText(uri, text, "wt")
                true
            } catch (e: Throwable) {
                try {
                    writeText(uri, text, "w")
                    true
                } catch (e2: Throwable) {
                    false
                }
            }
            withContext(Dispatchers.Main) {
                val msg = if (ok) R.string.transcript_saved else R.string.transcript_save_failed
                Toast.makeText(ctx, str(msg), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val recording: StateFlow<RecordingUi?> = RecordingForegroundService.state

    // The service keeps the audio whether the text comes along with it or afterwards.
    fun startRecording() {
        if (RecordingForegroundService.state.value != null) return
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast(R.string.record_denied); return
        }
        RecordingForegroundService.start(ctx)
    }

    fun stopRecording() = RecordingForegroundService.stop()

    fun pauseRecording(paused: Boolean) = RecordingForegroundService.setPaused(paused)

    fun renameRecording(title: String) = RecordingForegroundService.rename(title)

    fun cancelRecording() = RecordingForegroundService.cancel()

    // The status box sits far below the record button; a take that never started has to say so
    // where the user is looking.
    private fun toast(id: Int) = Toast.makeText(ctx, str(id), Toast.LENGTH_SHORT).show()

}
