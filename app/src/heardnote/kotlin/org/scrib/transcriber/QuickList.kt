package org.scrib.transcriber

import android.content.Context
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

// The list as it was the last time, with what each row draws and nothing else, so that it is there
// as soon as the app opens. What has changed since is found out afterwards.
internal object QuickList {
    class Row(val entry: TranscriptHistory.Entry, val length: Long?, val bars: FloatArray?)

    private const val NAME = "list"
    private const val VERSION = 1
    // What a row shows of a text, and a little more.
    private const val EXCERPT = 200
    private val worker = Executors.newSingleThreadExecutor()
    private var written: ByteArray? = null

    @Volatile
    private var latest: List<TranscriptHistory.Entry>? = null

    private var opening: Future<List<TranscriptHistory.Entry>?>? = null

    // Called as early as possible, so that it is read by the time the first screen is drawn.
    fun prepare(context: Context) {
        val app = context.applicationContext
        if (opening == null) opening = worker.submit(Callable { open(app) })
    }

    // The first screen waits for it, but never for long.
    fun ready(patienceMs: Long): List<TranscriptHistory.Entry>? =
        latest ?: runCatching { opening?.get(patienceMs, TimeUnit.MILLISECONDS) }.getOrNull()

    private fun open(context: Context): List<TranscriptHistory.Entry>? {
        val bytes = runCatching { file(context).takeIf { it.isFile }?.readBytes() }.getOrNull() ?: return null
        val rows = runCatching { unpack(bytes) }.getOrNull() ?: return null
        for (row in rows) {
            val audio = row.entry.audio ?: continue
            row.length?.let { AudioLengths.restore(audio, it) }
            row.bars?.let { SoundLines.restore(audio, it) }
        }
        RecordingFolder.restore(rows.map { it.entry }.filter { RecordingFolder.isFound(it.id) }.map { it.copy(partial = false) })
        return rows.map { it.entry }
    }

    // Audio that was replaced while the app was closed no longer sounds like what was kept.
    fun update(before: List<TranscriptHistory.Entry>, now: List<TranscriptHistory.Entry>) {
        val times = before.associate { it.id to it.savedAtMs }
        for (entry in now) {
            val audio = entry.audio ?: continue
            if (times[entry.id].let { it != null && it != entry.savedAtMs }) {
                AudioLengths.forget(audio)
                SoundLines.forget(audio)
            }
        }
    }

    fun keep(context: Context, entries: List<TranscriptHistory.Entry>) {
        latest = entries
        save(context)
    }

    // Also when leaving: lengths and sound lines keep arriving while the list is on the screen.
    fun save(context: Context) {
        val app = context.applicationContext
        worker.execute {
            val entries = latest ?: return@execute
            if (!RecordingFolder.scanned) return@execute
            try {
                val bytes = pack(entries.map { Row(it, AudioLengths.known(it.audio), SoundLines.known(it.audio)) })
                if (written.contentEquals(bytes)) return@execute
                val draft = File(file(app).path + ".tmp")
                draft.writeBytes(bytes)
                if (!draft.renameTo(file(app))) throw IOException("Couldn't replace the list")
                written = bytes
            } catch (e: IOException) {
                Log.w("QuickList", "The list will take a moment next time", e)
            }
        }
    }

    private fun file(context: Context) = File(context.noBackupFilesDir, NAME)

    fun pack(rows: List<Row>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeInt(rows.size)
            for (row in rows) with(row.entry) {
                out.writeUTF(id)
                out.writeLong(savedAtMs)
                out.writeUTF(fileName)
                out.writeUTF(modelName.orEmpty())
                out.writeUTF(text.take(EXCERPT))
                out.writeUTF(title.orEmpty())
                out.writeUTF(audio.orEmpty())
                out.writeBoolean(favorite)
                out.writeBoolean(imported)
                out.writeBoolean(unread)
                out.writeLong(row.length ?: -1L)
                val bars = row.bars?.let(::packLevels) ?: ByteArray(0)
                out.writeInt(bars.size)
                out.write(bars)
            }
        }
        return bytes.toByteArray()
    }

    // Null when another version of the app wrote it.
    fun unpack(bytes: ByteArray): List<Row>? = DataInputStream(bytes.inputStream()).use { source ->
        if (source.readInt() != VERSION) return null
        List(source.readInt()) {
            val entry = TranscriptHistory.Entry(
                id = source.readUTF(), savedAtMs = source.readLong(), fileName = source.readUTF(),
                modelName = source.readUTF().ifEmpty { null }, text = source.readUTF(), segments = emptyList(),
                title = source.readUTF().ifEmpty { null }, audio = source.readUTF().ifEmpty { null },
                favorite = source.readBoolean(), imported = source.readBoolean(), unread = source.readBoolean(),
                partial = true
            )
            val length = source.readLong().takeIf { it >= 0 }
            val bars = ByteArray(source.readInt()).also(source::readFully)
            Row(entry, length, if (bars.isEmpty()) null else unpackLevels(bars))
        }
    }
}
