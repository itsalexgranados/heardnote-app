package org.scrib.transcriber

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private val MEDIA = setOf(
    "wav", "mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "amr", "3gp", "mka", "wma", "aiff",
    "mp4", "m4v", "mov", "mkv", "webm", "avi"
)

// A name as it is shown: what kind of file it is says nothing to whoever reads the list.
fun withoutExtension(name: String): String =
    if (name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in MEDIA) name.substringBeforeLast('.').ifBlank { name } else name

object TranscriptHistory {

    data class Entry(
        val id: String,
        val savedAtMs: Long,
        val fileName: String,
        val modelName: String?,
        val text: String,
        val segments: List<TranscriptSegment>,
        val title: String? = null,
        // The file in RecordingLibrary this text came from, when it was kept.
        val audio: String? = null,
        val favorite: Boolean = false,
        // Whether it came from a file that was picked, not from recording.
        val imported: Boolean = false,
        // Its text is ready and nobody has opened it since.
        val unread: Boolean = false,
        // Only what the list shows of it, while the rest is being read.
        val partial: Boolean = false
    ) {
        val shownTitle: String get() = withoutExtension(title ?: fileName)
    }

    // A recording is kept before it is transcribed; its text joins the same entry later.
    fun saveRecording(context: Context, name: String, audio: String, recordedAtMs: Long, title: String? = null): Entry {
        val entry = Entry(
            id = java.util.UUID.randomUUID().toString(),
            savedAtMs = recordedAtMs,
            fileName = name,
            modelName = null,
            text = "",
            segments = emptyList(),
            title = title,
            audio = audio
        )
        write(context, entry)
        return entry
    }

    private fun find(context: Context, id: String): Entry? =
        runCatching { read(file(context, id)) }.getOrNull() ?: RecordingFolder.find(id)

    // What was read from a file, for as long as the file stays the same.
    private class Known(val modified: Long, val length: Long, val entry: Entry)

    private val known = ConcurrentHashMap<String, Known>()

    private fun kept(context: Context): List<Entry> {
        val files = dir(context).listFiles()?.filter { it.extension == "json" }.orEmpty()
        known.keys.retainAll(files.mapTo(HashSet()) { it.name })
        return files.mapNotNull { file ->
            val modified = file.lastModified()
            val length = file.length()
            known[file.name]?.takeIf { it.modified == modified && it.length == length }?.entry
                ?: runCatching { read(file) }.getOrNull()?.also { known[file.name] = Known(modified, length, it) }
        }
    }

    internal fun audioInUse(context: Context): Set<String> = kept(context).mapNotNullTo(HashSet()) { it.audio }

    internal fun insideTheApp(context: Context): List<Entry> =
        kept(context).filter { it.audio != null && !it.audio.startsWith("/") }

    // Follows an audio file to its new place. False when the entry is gone or has other audio by now.
    @Synchronized
    internal fun relink(context: Context, id: String, from: String, to: String): Boolean {
        val entry = runCatching { read(file(context, id)) }.getOrNull()?.takeIf { it.audio == from } ?: return false
        return write(context, entry.copy(audio = to))
    }

    // What an earlier installation wrote next to the audio.
    internal fun fromNote(json: String, found: Entry): Entry? = runCatching {
        parse(JSONObject(json), found.id)?.copy(id = found.id, audio = found.audio, unread = false)
    }.getOrNull()

    @Synchronized
    fun save(context: Context, transcript: TranscribeUi): Entry {
        TranscriptionCount.add(context) { kept(context).count { it.modelName != null } }
        transcript.historyId?.let { find(context, it) }?.let { recording ->
            val transcribed = recording.copy(
                modelName = transcript.modelName, text = transcript.text, segments = transcript.segments,
                imported = recording.imported || transcript.sourceUri != null, unread = true
            )
            write(context, transcribed)
            return transcribed
        }
        val entry = Entry(
            id = RecordingFolder.foundId(transcript.audio)
                ?: (System.currentTimeMillis().toString(36) + "-" + (0..9999).random()),
            savedAtMs = System.currentTimeMillis(),
            fileName = transcript.fileName,
            modelName = transcript.modelName,
            text = transcript.text,
            segments = transcript.segments,
            audio = transcript.audio,
            imported = transcript.sourceUri != null,
            unread = true
        )
        write(context, entry)
        return entry
    }

    internal fun saveReviewedCopy(
        context: Context, source: TranscriptReviewSource, text: String
    ): Boolean {
        val copy = source.newEntry(
            text = text,
            id = java.util.UUID.randomUUID().toString(),
            savedAtMs = System.currentTimeMillis(),
            title = context.getString(R.string.transcript_reviewed_copy_title, source.title)
        ) ?: return false
        val saved = write(context, copy)
        if (!saved) delete(context, copy.id)
        return saved
    }

    fun load(context: Context): List<Entry> {
        val kept = withoutTwins(kept(context))
        return (kept + RecordingFolder.others(kept.mapNotNullTo(HashSet()) { it.audio })).sortedByDescending { it.savedAtMs }
    }

    @Synchronized
    fun delete(context: Context, id: String): Boolean {
        return try {
            // An entry whose audio can't be deleted stays, instead of coming back later without its text.
            val audio = find(context, id)?.audio
            if (!RecordingLibrary.delete(context, audio)) return false
            // The same file under another way of writing its path went with it.
            if (audio != null) kept(context).filter {
                it.id != id && it.audio != null && it.audio != audio && placeOf(it.audio) == placeOf(audio)
            }.forEach { file(context, it.id).delete() }
            file(context, id).delete() || !file(context, id).exists()
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't delete the kept transcript", e)
            false
        }
    }

    // A blank title drops the custom name, the row falls back to the file name.
    @Synchronized
    fun rename(context: Context, id: String, title: String) {
        val entry = find(context, id) ?: return
        write(context, entry.copy(title = title.trim().takeIf { it.isNotBlank() }))
    }

    @Synchronized
    fun setFavorite(context: Context, id: String, favorite: Boolean) {
        val entry = find(context, id) ?: return
        write(context, entry.copy(favorite = favorite))
    }

    @Synchronized
    fun markRead(context: Context, id: String) {
        val entry = find(context, id)?.takeIf { it.unread } ?: return
        write(context, entry.copy(unread = false))
    }

    internal fun write(context: Context, entry: Entry): Boolean {
        return try {
            val segments = JSONArray()
            entry.segments.forEach {
                val segment = JSONObject()
                    .put(START, it.startMs)
                    .put(END, it.endMs)
                    .put(TEXT, it.text)
                    .put(PARAGRAPH, it.startsParagraph)
                // Cutting a recording needs to know which words go with the audio.
                if (it.words.isNotEmpty()) {
                    val words = JSONArray()
                    it.words.forEach { word ->
                        words.put(JSONArray().put(word.startMs).put(word.endMs).put(word.text))
                    }
                    segment.put(WORDS, words)
                }
                segments.put(segment)
            }
            val json = JSONObject()
                .put(ID, entry.id)
                .put(SAVED_AT, entry.savedAtMs)
                .put(NAME, entry.fileName)
                .put(TITLE, entry.title.orEmpty())
                .put(MODEL, entry.modelName.orEmpty())
                .put(TEXT, entry.text)
                .put(SEGMENTS, segments)
                .put(AUDIO, entry.audio.orEmpty())
                .put(FAVORITE, entry.favorite)
                .put(IMPORTED, entry.imported)
                .put(UNREAD, entry.unread)
            dir(context).mkdirs()
            // Whole or not at all: the list may be reading it at this moment.
            val target = file(context, entry.id)
            val draft = File(target.path + ".tmp")
            draft.writeText(json.toString())
            if (!draft.renameTo(target)) throw IOException("Couldn't replace $target")
            known.remove(target.name)
            RecordingLibrary.describe(context, entry.audio, json.toString())
            true
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't keep the transcript", e)
            false
        }
    }

    private fun read(file: File): Entry? = parse(JSONObject(file.readText()), file.nameWithoutExtension)

    private fun parse(json: JSONObject, name: String): Entry? {
        val text = json.optString(TEXT)
        val audio = json.optString(AUDIO).takeIf { it.isNotBlank() }
        if (text.isBlank() && audio == null) {
            return null
        }
        val array = json.optJSONArray(SEGMENTS) ?: JSONArray()
        val segments = ArrayList<TranscriptSegment>(array.length())
        for (i in 0 until array.length()) {
            val segment = array.getJSONObject(i)
            val timed = segment.optJSONArray(WORDS)
            val words = (0 until (timed?.length() ?: 0)).mapNotNull { index ->
                timed?.optJSONArray(index)?.let { TranscriptWord(it.optLong(0), it.optLong(1), it.optString(2)) }
            }
            segments.add(
                TranscriptSegment(
                    segment.optLong(START, -1L),
                    segment.optLong(END, -1L),
                    segment.optString(TEXT),
                    segment.optBoolean(PARAGRAPH),
                    words
                )
            )
        }
        return Entry(
            id = json.optString(ID).ifBlank { name },
            savedAtMs = json.optLong(SAVED_AT),
            fileName = json.optString(NAME),
            modelName = json.optString(MODEL).takeIf { it.isNotBlank() },
            text = text,
            segments = segments,
            title = json.optString(TITLE).takeIf { it.isNotBlank() },
            audio = audio,
            favorite = json.optBoolean(FAVORITE),
            imported = json.optBoolean(IMPORTED),
            unread = json.optBoolean(UNREAD)
        )
    }

    private fun dir(context: Context) = File(context.filesDir, DIR)

    private fun file(context: Context, id: String) = File(dir(context), "$id.json")

    private const val LOG_TAG = "TranscriptHistory"
    private const val DIR = "history"
    private const val ID = "id"
    private const val SAVED_AT = "savedAt"
    private const val NAME = "name"
    private const val TITLE = "title"
    private const val MODEL = "model"
    private const val TEXT = "text"
    private const val SEGMENTS = "segments"
    private const val START = "start"
    private const val END = "end"
    private const val PARAGRAPH = "paragraph"
    private const val AUDIO = "audio"
    private const val WORDS = "words"
    private const val FAVORITE = "favorite"
    private const val IMPORTED = "imported"
    private const val UNREAD = "unread"
}
