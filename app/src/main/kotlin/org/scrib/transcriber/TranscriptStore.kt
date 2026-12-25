package org.scrib.transcriber

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object TranscriptStore {

    private const val LOG_TAG = "TranscriptStore"
    private const val FILE_NAME = "last-transcript.json"

    fun save(context: Context, transcript: TranscribeUi) {
        try {
            val segments = JSONArray()
            transcript.segments.forEach {
                val segment = JSONObject()
                    .put(START, it.startMs)
                    .put(END, it.endMs)
                    .put(TEXT, it.text)
                    .put(PARAGRAPH, it.startsParagraph)
                if (it.words.isNotEmpty()) {
                    val words = JSONArray()
                    it.words.forEach { word ->
                        words.put(
                            JSONArray()
                                .put(word.startMs)
                                .put(word.endMs)
                                .put(word.text)
                        )
                    }
                    segment.put(WORDS, words)
                }
                segments.put(segment)
            }
            val json = JSONObject()
                .put(NAME, transcript.fileName)
                .put(MODEL, transcript.modelName)
                .put(TEXT, transcript.text)
                .put(SEGMENTS, segments)
            file(context).writeText(json.toString())
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't keep the transcript", e)
        }
    }

    fun load(context: Context): TranscribeUi? = try {
        val file = file(context)
        if (file.exists()) read(file) else null
    } catch (e: Throwable) {
        Log.w(LOG_TAG, "Couldn't read the kept transcript", e)
        null
    }

    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "Couldn't drop the kept transcript", e)
        }
    }

    private fun read(file: File): TranscribeUi? {
        val json = JSONObject(file.readText())
        val text = json.optString(TEXT)
        if (text.isBlank()) {
            return null
        }
        val array = json.optJSONArray(SEGMENTS) ?: JSONArray()
        val segments = ArrayList<TranscriptSegment>(array.length())
        for (i in 0 until array.length()) {
            val segment = array.getJSONObject(i)
            val wordsJson = segment.optJSONArray(WORDS)
            val words = ArrayList<TranscriptWord>(wordsJson?.length() ?: 0)
            for (j in 0 until (wordsJson?.length() ?: 0)) {
                val word = wordsJson?.optJSONArray(j) ?: continue
                if (word.length() >= 3) {
                    words.add(TranscriptWord(word.optLong(0), word.optLong(1), word.optString(2)))
                }
            }
            segments.add(
                TranscriptSegment(
                    segment.optLong(START),
                    segment.optLong(END),
                    segment.optString(TEXT),
                    segment.optBoolean(PARAGRAPH),
                    words
                )
            )
        }
        return TranscribeUi(
            fileName = json.optString(NAME),
            text = text,
            running = false,
            error = null,
            modelName = json.optString(MODEL).takeIf { it.isNotBlank() },
            segments = segments,
            percent = 100
        )
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private const val NAME = "name"
    private const val MODEL = "model"
    private const val TEXT = "text"
    private const val SEGMENTS = "segments"
    private const val START = "start"
    private const val END = "end"
    private const val PARAGRAPH = "paragraph"
    private const val WORDS = "words"
}
