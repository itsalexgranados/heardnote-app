package org.scrib.transcriber

import java.text.Normalizer

// Lower case without accents, one character for each original one, so that a position found here is
// also a position in the text on screen.
internal fun foldForSearch(text: String): String {
    val folded = CharArray(text.length)
    for (i in text.indices) {
        val c = text[i]
        folded[i] = if (c.code < 128 || c.isSurrogate()) c.lowercaseChar()
        else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar()
    }
    return String(folded)
}

// The recordings with their searchable text prepared once, not on every key press.
internal class RecordingSearch(private val entries: List<TranscriptHistory.Entry>) {
    private val folded by lazy {
        entries.map { foldForSearch(it.title ?: it.fileName) to foldForSearch(it.text) }
    }

    // Every word has to appear, in the name or in the text, in any order.
    fun find(query: String): List<TranscriptHistory.Entry> {
        val words = searchWords(query)
        if (words.isEmpty()) return entries
        return entries.filterIndexed { index, _ ->
            val (name, text) = folded[index]
            words.all { it in name || it in text }
        }
    }
}

private fun searchWords(query: String): List<String> =
    foldForSearch(query).split(' ', '\n', '\t').filter { it.isNotEmpty() }

internal data class TextMatch(val line: Int, val start: Int, val end: Int)

// Every place where the query appears as it was typed, for stepping through them.
internal fun findInLines(lines: List<String>, query: String): List<TextMatch> {
    val wanted = foldForSearch(query.trim())
    if (wanted.isEmpty()) return emptyList()
    return lines.flatMapIndexed { line, text ->
        val folded = foldForSearch(text)
        generateSequence(folded.indexOf(wanted)) { folded.indexOf(wanted, it + wanted.length) }
            .takeWhile { it >= 0 }.map { TextMatch(line, it, it + wanted.length) }.toList()
    }
}

// The stretch of the text around the first word found, or null when only the name matches.
internal fun searchExcerpt(text: String, query: String): String? {
    val folded = foldForSearch(text)
    val at = searchWords(query).map { folded.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: return null
    var start = (at - EXCERPT_LEAD).coerceAtLeast(0)
    if (start > 0) start = text.indexOf(' ', start).let { if (it in 0 until at) it + 1 else at }
    val end = (start + EXCERPT_LENGTH).coerceAtMost(text.length)
    return (if (start > 0) "…" else "") + text.substring(start, end).replace('\n', ' ').trim() +
        (if (end < text.length) "…" else "")
}

// The stretches with speech, joining the sentences that follow each other closely.
internal fun speechSpans(segments: List<TranscriptSegment>): List<AudioRange> {
    val spans = ArrayList<AudioRange>()
    for (segment in segments) {
        if (segment.startMs < 0 || segment.endMs <= segment.startMs) continue
        val last = spans.lastOrNull()
        if (last != null && segment.startMs - last.endMs < SPEECH_GAP_MS) {
            spans[spans.lastIndex] = AudioRange(last.startMs, maxOf(last.endMs, segment.endMs))
        } else {
            spans += AudioRange(segment.startMs, segment.endMs)
        }
    }
    return spans
}

internal fun lengthText(ms: Long): String {
    val seconds = (ms + 500) / 1000
    val minutes = (seconds + 30) / 60
    return when {
        seconds < 60 -> "$seconds s"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

private const val SPEECH_GAP_MS = 1_000L
private const val EXCERPT_LEAD = 30
private const val EXCERPT_LENGTH = 110
