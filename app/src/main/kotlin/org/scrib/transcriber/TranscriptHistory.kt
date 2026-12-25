package org.scrib.transcriber

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
        val favorite: Boolean = false
    )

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
        runCatching { read(file(context, id)) }.getOrNull()

    fun save(context: Context, transcript: TranscribeUi): Entry {
        transcript.historyId?.let { find(context, it) }?.let { recording ->
            val transcribed = recording.copy(
                modelName = transcript.modelName, text = transcript.text, segments = transcript.segments
            )
            write(context, transcribed)
            return transcribed
        }
        val entry = Entry(
            id = System.currentTimeMillis().toString(36) + "-" + (0..9999).random(),
            savedAtMs = System.currentTimeMillis(),
            fileName = transcript.fileName,
            modelName = transcript.modelName,
            text = transcript.text,
            segments = transcript.segments,
            audio = transcript.audio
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

    fun load(context: Context): List<Entry> =
        dir(context).listFiles()
            ?.mapNotNull { file -> runCatching { read(file) }.getOrNull() }
            ?.sortedByDescending { it.savedAtMs }
            ?: emptyList()

    fun delete(context: Context, id: String) {
        try {
            RecordingLibrary.delete(context, find(context, id)?.audio)
            file(context, id).delete()
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't drop the kept transcript", e)
        }
    }

    // A blank title drops the custom name, the row falls back to the file name.
    fun rename(context: Context, id: String, title: String) {
        val entry = runCatching { read(file(context, id)) }.getOrNull() ?: return
        write(context, entry.copy(title = title.trim().takeIf { it.isNotBlank() }))
    }

    fun setFavorite(context: Context, id: String, favorite: Boolean) {
        val entry = find(context, id) ?: return
        write(context, entry.copy(favorite = favorite))
    }

    fun clearAll(context: Context) {
        try {
            load(context).forEach { RecordingLibrary.delete(context, it.audio) }
            dir(context).listFiles()?.forEach { it.delete() }
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't clear the kept transcripts", e)
        }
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
            dir(context).mkdirs()
            file(context, entry.id).writeText(json.toString())
            true
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't keep the transcript", e)
            false
        }
    }

    private fun read(file: File): Entry? {
        val json = JSONObject(file.readText())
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
            id = json.optString(ID).ifBlank { file.nameWithoutExtension },
            savedAtMs = json.optLong(SAVED_AT),
            fileName = json.optString(NAME),
            modelName = json.optString(MODEL).takeIf { it.isNotBlank() },
            text = text,
            segments = segments,
            title = json.optString(TITLE).takeIf { it.isNotBlank() },
            audio = audio,
            favorite = json.optBoolean(FAVORITE)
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
}
