package org.scrib.transcriber

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

object ModelManager {

    private const val MIN_VALID_SIZE = 1_000_000L
    private const val PREFS = "models"
    private const val KEY_ACTIVE = "activeModelFile"
    private const val KEY_EXTERNAL_PATH = "externalModelPath"
    private const val KEY_EXTERNAL_NAME = "externalModelName"
    private const val KEY_EXTERNAL_SIZE = "externalModelSize"
    private const val KEY_SKIP_SILENCE = "skipSilence"
    private const val KEY_TRANSCRIBE_AFTER_STOP = "transcribeAfterStop"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_PINNED = "pinnedModels"
    private const val LEGACY_MODEL = "ggml-tiny-q5_1.bin"

    const val EXTERNAL_PREFIX = "external:"

    // The VAD model is a fraction of the size of even the smallest speech one, so it cannot be
    // held to the same floor.
    private const val MIN_VALID_VAD_SIZE = 500_000L

    fun modelsDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "models")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        migrateLegacy(context, dir)
        return dir
    }

    private fun migrateLegacy(context: Context, dir: File) {
        val legacy = File(context.getExternalFilesDir(null), LEGACY_MODEL)
        val moved = File(dir, LEGACY_MODEL)
        if (valid(legacy) && !moved.exists()) {
            if (!legacy.renameTo(moved)) {
                legacy.copyTo(moved, overwrite = true)
                legacy.delete()
            }
        }
    }

    private fun valid(file: File, minSize: Long = MIN_VALID_SIZE): Boolean =
        file.exists() && file.length() > minSize

    fun fileFor(context: Context, fileName: String): File =
        if (TinyAsrAssets.isSelectedName(fileName)) TinyAsrAssets.file(context, TinyAsrAssets.weights)
        else File(modelsDir(context), fileName)

    private fun isInstalledName(context: Context, fileName: String): Boolean = when (fileName) {
        TinyAsrAssets.MODEL_NAME -> TinyAsrAssets.ready(context)
        else -> valid(fileFor(context, fileName))
    }

    // The VAD model sits in the same directory but transcribes nothing, so it is kept out of every
    // list: left in, it would be offered as a model to switch to and, on a fresh install, would be
    // picked as the active one.
    fun installedFileNames(context: Context): List<String> =
        (modelsDir(context).listFiles()
            ?.filter {
                it.isFile && (it.name.endsWith(".bin") || it.name.endsWith(".gguf")) &&
                    it.name != ModelCatalog.VAD_FILE && valid(it)
            }
            ?.map { it.name }
            ?: emptyList()).let {
                if (TinyAsrAssets.ready(context)) it + TinyAsrAssets.MODEL_NAME else it
            }.sorted()

    fun installedCustomFileNames(context: Context): List<String> =
        installedFileNames(context).filter { ModelCatalog.byFileName(it) == null }

    fun activeFileName(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_ACTIVE, null)
        if (stored != null) {
            if (stored.startsWith(EXTERNAL_PREFIX)) {
                if (externalModel(context) != null) {
                    return stored
                }
            } else if (isInstalledName(context, stored)) {
                return stored
            }
        }
        val installed = installedFileNames(context)
        return installed.firstOrNull { it == LEGACY_MODEL } ?: installed.firstOrNull()
    }

    fun activeModelFile(context: Context): File? {
        val name = activeFileName(context) ?: return null
        if (name.startsWith(EXTERNAL_PREFIX)) {
            return null
        }
        return fileFor(context, name)
    }

    fun activeDisplayName(context: Context): String? {
        val name = activeFileName(context) ?: return null
        if (name.startsWith(EXTERNAL_PREFIX)) {
            return name.removePrefix(EXTERNAL_PREFIX)
        }
        return ModelCatalog.byFileName(name)?.displayName
            ?: name.removePrefix("ggml-").removeSuffix(".bin").removeSuffix(".gguf")
    }

    class ActiveModel internal constructor(val key: String, val path: String)

    data class SharedModelUse(val name: String, val inPlace: Boolean)

    fun externalModel(context: Context): Pair<String, String>? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val path = prefs.getString(KEY_EXTERNAL_PATH, null) ?: return null
        val name = prefs.getString(KEY_EXTERNAL_NAME, null) ?: return null
        return name to path
    }

    fun externalModelSize(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_EXTERNAL_SIZE, 0L)

    fun useSharedModel(context: Context, uri: Uri, suggestedName: String?): SharedModelUse {
        val path = sharedModelPath(context, uri)
        if (path != null) {
            val file = File(path)
            if (file.isFile && file.canRead() && file.length() > MIN_VALID_SIZE) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_EXTERNAL_PATH, path)
                    .putString(KEY_EXTERNAL_NAME, file.name)
                    .putLong(KEY_EXTERNAL_SIZE, file.length())
                    .apply()
                setActive(context, EXTERNAL_PREFIX + file.name)
                return SharedModelUse(file.name, true)
            }
        }
        return SharedModelUse(importFromUri(context, uri, suggestedName), false)
    }

    private fun sharedModelPath(context: Context, uri: Uri): String? {
        if (uri.authority == "com.android.externalstorage.documents") {
            val parts = DocumentsContract.getDocumentId(uri).split(":", limit = 2)
            if (parts.size == 2 && parts[0] == "primary") {
                return File(Environment.getExternalStorageDirectory(), parts[1]).absolutePath
            }
        }
        return try {
            context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { cursor ->
                val column = cursor.getColumnIndex("_data")
                if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
            }
        } catch (ignore: Throwable) {
            null
        }
    }

    private fun clearExternalModel(context: Context) {
        val name = externalModel(context)?.first ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_EXTERNAL_PATH).remove(KEY_EXTERNAL_NAME).remove(KEY_EXTERNAL_SIZE).apply()
        clearActiveSelection(context, EXTERNAL_PREFIX + name)
    }

    fun activeModelKey(context: Context): String? {
        val name = activeFileName(context) ?: return null
        return if (name.startsWith(EXTERNAL_PREFIX)) name else fileFor(context, name).absolutePath
    }

    fun openActiveModel(context: Context): ActiveModel? {
        val name = activeFileName(context) ?: return null
        if (name.startsWith(EXTERNAL_PREFIX)) {
            val external = externalModel(context) ?: return null
            val file = File(external.second)
            if (!file.isFile || !file.canRead()) {
                return null
            }
            return ActiveModel(name, external.second)
        }
        val path = fileFor(context, name).absolutePath
        return ActiveModel(path, path)
    }

    internal fun clearActiveSelection(context: Context, fileName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_ACTIVE, null) == fileName) {
            prefs.edit().remove(KEY_ACTIVE).apply()
        }
    }

    fun hasActiveModel(context: Context): Boolean {
        if (activeFileName(context)?.startsWith(EXTERNAL_PREFIX) == true) {
            return true
        }
        return activeModelFile(context) != null
    }

    fun setActive(context: Context, fileName: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE, fileName).apply()
        if (skipSilence(context) && !TinyAsrAssets.isSelectedName(fileName) && !isVadInstalled(context)) {
            setSkipSilence(context, false)
        }
    }

    fun delete(context: Context, fileName: String) {
        if (fileName.startsWith(EXTERNAL_PREFIX)) {
            clearExternalModel(context)
            return
        }
        if (TinyAsrAssets.isSelectedName(fileName)) TinyAsrAssets.delete(context)
        else fileFor(context, fileName).delete()
        clearActiveSelection(context, fileName)
    }

    @Synchronized
    fun download(
        context: Context,
        model: WhisperModel,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ): File {
        if (TinyAsrAssets.isSelectedName(model.fileName)) {
            val hadActiveModel = activeFileName(context) != null
            val downloaded = TinyAsrAssets.download(context, onProgress, isCancelled)
            if (!hadActiveModel && !isCancelled()) setActive(context, model.fileName)
            return downloaded
        }
        val dest = fileFor(context, model.fileName)
        if (valid(dest)) return dest
        ResumableModelDownload.download(
            model.url, dest, MIN_VALID_SIZE, onProgress, isCancelled,
            expectedSize = model.approxBytes.takeIf { model.sha256 != null && it > 0 },
            expectedSha256 = model.sha256
        )
        if (activeFileName(context) == null) setActive(context, model.fileName)
        return dest
    }

    fun isVadInstalled(context: Context): Boolean =
        valid(fileFor(context, ModelCatalog.VAD_FILE), MIN_VALID_VAD_SIZE)

    fun skipSilence(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SKIP_SILENCE, false)

    fun setSkipSilence(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SKIP_SILENCE, enabled).apply()
    }

    fun transcribeAfterStop(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_TRANSCRIBE_AFTER_STOP, false)

    fun setTranscribeAfterStop(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_TRANSCRIBE_AFTER_STOP, enabled).apply()
    }

    fun language(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null)

    fun setLanguage(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LANGUAGE, code).apply()
    }

    fun clearLanguage(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_LANGUAGE).apply()
    }

    fun pinnedModels(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_PINNED, emptySet()).orEmpty()

    fun togglePinned(context: Context, fileName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pinned = prefs.getStringSet(KEY_PINNED, emptySet()).orEmpty().toMutableSet()
        if (!pinned.add(fileName)) {
            pinned.remove(fileName)
        }
        prefs.edit().putStringSet(KEY_PINNED, pinned).apply()
    }

    // The path to hand the engine, or null when silence is to be decoded along with everything else.
    // The model can go missing after the setting was turned on — a cleared app storage, a restore
    // onto another phone — so the file is checked, not just the preference.
    fun vadModelPath(context: Context): String? {
        if (!skipSilence(context) || !isVadInstalled(context)) {
            return null
        }
        return fileFor(context, ModelCatalog.VAD_FILE).absolutePath
    }

    fun activeModelUsesVad(context: Context): Boolean {
        val active = openActiveModel(context) ?: return true
        return try {
            LocalModelsPlugins.plugin?.usesVadModel(active.path) ?: true
        } catch (ignore: Throwable) {
            true
        }
    }

    @Synchronized
    fun downloadVad(
        context: Context,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ): File {
        val dest = fileFor(context, ModelCatalog.VAD_FILE)
        if (valid(dest, MIN_VALID_VAD_SIZE)) {
            return dest
        }
        downloadUrl(ModelCatalog.VAD_URL, dest, onProgress, isCancelled, MIN_VALID_VAD_SIZE)
        return dest
    }

    internal fun downloadUrl(
        url: String,
        dest: File,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean,
        minSize: Long = MIN_VALID_SIZE
    ) {
        ResumableModelDownload.download(url, dest, minSize, onProgress, isCancelled)
    }

    fun customModelFromUrl(url: String): WhisperModel {
        val trimmed = url.trim().replace("/blob/", "/resolve/")
        require(trimmed.startsWith("https://")) { "Enter a full https:// link to a model file" }
        val fileName = trimmed.substringBefore('?').substringAfterLast('/')
        require(isModelFile(fileName)) { "Link must point to a .bin or .gguf model" }
        return ModelCatalog.customModel(fileName, trimmed)
    }

    fun isModelFile(fileName: String): Boolean =
        fileName.endsWith(".bin") || fileName.endsWith(".gguf")

    fun importFromUri(context: Context, uri: Uri, suggestedName: String?): String {
        val name = (suggestedName ?: "imported-model.gguf").let {
            if (isModelFile(it)) it else "$it.gguf"
        }
        val dest = fileFor(context, name)
        val temp = File(dest.absolutePath + ".part")
        temp.delete()
        val input = context.contentResolver.openInputStream(uri) ?: throw RuntimeException("Cannot open file")
        input.use { source ->
            temp.outputStream().use { output -> source.copyTo(output) }
        }
        if (temp.length() <= MIN_VALID_SIZE) {
            temp.delete()
            throw RuntimeException("File is too small to be a model")
        }
        if (dest.exists()) {
            dest.delete()
        }
        if (!temp.renameTo(dest)) {
            temp.copyTo(dest, overwrite = true)
            temp.delete()
        }
        if (activeFileName(context) == null) {
            setActive(context, name)
        }
        return name
    }

    class CancelledDownloadException : RuntimeException()
}
