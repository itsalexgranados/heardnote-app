package org.scrib.transcriber

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

// The audio behind the history: every recording and a light copy of every file transcribed. It is
// written inside the app and moved to the folder of recordings once it is complete, so an entry
// refers to it by its name or, in the folder, by its whole path. TranscriptHistory deletes both
// together.
object RecordingLibrary {

    private const val LOG_TAG = "RecordingLibrary"
    private const val DIR = "recordings"
    private const val TEMPORARY = ".tmp"

    // Shorter than this there is nothing worth recovering.
    private const val MIN_RECOVERED_MS = 500L

    // How many times larger than our own format a file has to be for a lighter copy.
    private const val WORTH_IT = 1.5

    // Recordings on their way to the folder, which nobody else should touch meanwhile.
    private val saving = AtomicInteger()

    private val worker = Executors.newSingleThreadExecutor()

    fun newPart(context: Context): File =
        File(dir(context), UUID.randomUUID().toString() + ".wav" + WavSpool.PART_SUFFIX)

    // A compressed recording has this suffix until it is known to be complete.
    fun newEncoded(context: Context): File = File(dir(context), UUID.randomUUID().toString() + ".m4a" + TEMPORARY)

    fun file(context: Context, name: String?): File? =
        name?.let { if (it.startsWith("/")) File(it) else File(dir(context), it) }?.takeIf { it.isFile }

    // Whether there is nothing left of it.
    fun delete(context: Context, name: String?): Boolean {
        val file = file(context, name) ?: return true
        return if (inFolder(name)) RecordingFolder.delete(context, file) else file.delete()
    }

    private fun inFolder(name: String?) = name != null && name.startsWith("/")

    // Hands a finished file over to the folder of recordings.
    fun keep(
        context: Context, file: File, title: String?, atMs: Long = System.currentTimeMillis(), transcribed: Boolean = false
    ): String = RecordingFolder.keep(context, file, title, atMs, transcribed)

    // Hands over one of our own recordings, compressed. Only one file is left: the original goes once
    // the compressed one is complete, and stays only if that was not possible.
    internal fun keepRecording(
        context: Context, wav: File, encoding: LiveEncoding?, title: String?, atMs: Long = System.currentTimeMillis(),
        transcribed: Boolean = false
    ): String {
        saving.incrementAndGet()
        try {
            val levels = runCatching { WavSpool.levels(wav) }.getOrNull()
            val small = compressed(context, wav, encoding)
            val audio = keep(context, small ?: wav, title, atMs, transcribed)
            if (small != null) wav.delete()
            val kept = file(context, audio)
            if (levels != null && kept != null) SoundLines.remember(context, kept, levels)
            return audio
        } finally {
            saving.decrementAndGet()
        }
    }

    private fun compressed(context: Context, wav: File, encoding: LiveEncoding? = null): File? {
        return finished(encoding?.finish(wav) ?: VoiceEncoder.compress(wav, newEncoded(context)))
    }

    private fun finished(done: File?): File? {
        if (done == null) return null
        val target = File(done.path.removeSuffix(TEMPORARY))
        if (done.renameTo(target)) return target
        done.delete()
        return null
    }

    fun deleteEntries(context: Context, ids: List<String>) {
        val app = context.applicationContext
        worker.execute {
            val left = ids.count { !TranscriptHistory.delete(app, it) }
            TranscriptionRun.historyChanged()
            if (left > 0) app.mainExecutor.execute {
                Toast.makeText(app, R.string.heardnote_delete_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun rename(context: Context, id: String, title: String) {
        val app = context.applicationContext
        worker.execute {
            TranscriptHistory.rename(app, id, title)
            TranscriptionRun.historyChanged()
        }
    }

    fun markRead(context: Context, id: String) {
        val app = context.applicationContext
        worker.execute {
            TranscriptHistory.markRead(app, id)
            TranscriptionRun.historyChanged()
        }
    }

    fun setFavorite(context: Context, ids: List<String>, favorite: Boolean) {
        val app = context.applicationContext
        worker.execute {
            ids.forEach { TranscriptHistory.setFavorite(app, it, favorite) }
            TranscriptionRun.historyChanged()
        }
    }

    // Keeps what is known about a recording next to it.
    fun describe(context: Context, audio: String?, json: String) {
        if (audio == null || !inFolder(audio)) return
        val app = context.applicationContext
        worker.execute { if (File(audio).isFile) RecordingFolder.saveNote(app, audio, json) }
    }

    // Moves out what is still inside the app and looks for audio that has appeared in the folder.
    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute {
            try {
                RecordingFolder.lookForEarlier(app)
                for (entry in TranscriptHistory.insideTheApp(app)) {
                    if (RecordingForegroundService.state.value != null || TranscriptionRun.state.value?.running == true) break
                    var inside = entry.audio ?: continue
                    var source = file(app, inside) ?: continue
                    // One of ours that was never compressed, because the app was closed while recording.
                    if (WavSpool.isPlain(source)) compressed(app, source)?.let { small ->
                        if (TranscriptHistory.relink(app, entry.id, inside, small.name)) {
                            source.delete()
                            source = small
                            inside = small.name
                        } else small.delete()
                    }
                    val moved = RecordingFolder.copy(
                        app, source, entry.shownTitle, entry.savedAtMs,
                        entry.isTranscribed
                    ) ?: break
                    if (TranscriptHistory.relink(app, entry.id, inside, moved.path)) source.delete()
                    else RecordingFolder.delete(app, moved)
                }
                RecordingFolder.scan(app)
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Couldn't look at the folder", e)
            }
            TranscriptionRun.historyChanged()
        }
    }

    // The permission to read a shared file ends with the visit, so playing it later needs a copy: a
    // light one, since the original stays where it was. Of a video only its sound is kept.
    fun import(context: Context, uri: Uri): String? {
        var target: File? = null
        return try {
            val type = context.contentResolver.getType(uri) ?: return null
            val video = type.startsWith("video/")
            if (!video && !type.startsWith("audio/") && type != "application/ogg") return null
            // Something already in the folder is played from there, with no second copy.
            val (name, size) = describe(context, uri)
            RecordingFolder.others(emptySet()).firstOrNull {
                it.fileName == name && size != null && File(it.audio.orEmpty()).length() == size
            }?.let { return it.audio }
            if (!RecordingFolder.keepsTranscribed(context)) return null
            val copy = lighter(context, uri, video, size) ?: if (video) return null else {
                val extension = RecordingFolder.audioExtension(name) ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "audio"
                val input = context.contentResolver.openInputStream(uri) ?: return null
                File(dir(context), "${UUID.randomUUID()}.$extension").also { whole ->
                    target = whole
                    input.use { source -> whole.outputStream().use { source.copyTo(it) } }
                }
            }
            target = copy
            keep(context, copy, name?.substringBeforeLast('.'), transcribed = true)
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Couldn't keep the imported audio", e)
            target?.delete()
            null
        }
    }

    // Null when it would hardly take less space, or could not be done.
    private fun lighter(context: Context, uri: Uri, video: Boolean, size: Long?): File? {
        val open = { context.contentResolver.openFileDescriptor(uri, "r") }
        if (!video) {
            val ms = open()?.use { AudioDecoder.probeDurationMs(it) } ?: return null
            if (size == null || size < ms * VoiceEncoder.BYTES_PER_MS * WORTH_IT) return null
        }
        val target = newEncoded(context)
        return try {
            open()!!.use { AudioDecoder.decodeToPcm16kMono(it, scratchDir = context.cacheDir) }.use { audio ->
                finished(VoiceEncoder.compress(audio, target))
            }
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Couldn't make a lighter copy", e)
            target.delete()
            null
        }
    }

    private fun describe(context: Context, uri: Uri): Pair<String?, Long?> = runCatching {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        context.contentResolver.query(uri, columns, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) to (if (it.isNull(1)) null else it.getLong(1)) else null
        }
    }.getOrNull() ?: (null to null)

    // Only call this while nothing is being recorded. What has been written since then is left alone,
    // because a new recording may have started by the time it gets here.
    fun recover(context: Context, sinceMs: Long) {
        if (saving.get() > 0) return
        AudioEdit.clearPlain(context)
        val app = context.applicationContext
        worker.execute {
            runCatching { recoverBefore(app, sinceMs) }.onFailure { Log.w(LOG_TAG, "Couldn't look for lost recordings", it) }
        }
    }

    private fun recoverBefore(context: Context, sinceMs: Long) {
        if (saving.get() > 0) return
        val files = dir(context).listFiles().orEmpty().filter { it.lastModified() < sinceMs }
        files.filter { it.name.endsWith(TEMPORARY) }.forEach { it.delete() }
        // A finished recording without an entry was left halfway to the folder.
        val known = TranscriptHistory.audioInUse(context)
        val left = files.filter { it.name.endsWith(WavSpool.PART_SUFFIX) || (it.extension == "wav" && it.name !in known) }
        left.forEach { part ->
            try {
                if (WavSpool.durationMs(part) < MIN_RECOVERED_MS) {
                    part.delete()
                } else {
                    val recordedAt = part.lastModified()
                    val audio = WavSpool.repair(part)
                    TranscriptHistory.saveRecording(
                        context, context.getString(R.string.heardnote_recovered), audio.name, recordedAt
                    )
                }
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Couldn't recover ${part.name}", e)
            }
        }
        if (left.isNotEmpty()) refresh(context)
    }

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }
}
