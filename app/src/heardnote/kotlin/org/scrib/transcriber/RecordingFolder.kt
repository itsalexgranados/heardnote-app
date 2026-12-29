package org.scrib.transcriber

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow

// The folder of the phone where finished recordings live, in sight of the user and of other apps, so
// that they outlive the app. Audio that was already there is listed next to our own; it gets a
// history entry only once there is something to remember about it, such as its text.
internal object RecordingFolder {

    private const val LOG_TAG = "RecordingFolder"
    private const val PREFS = "recording_folder"
    private const val PATH = "path"
    private const val EARLIER = "earlier"
    private const val EARLIER_NOTES = "earlierNotes"
    private const val DOCUMENTS = "com.android.externalstorage.documents"
    private const val FOUND = "folder-"
    private const val DEFAULT_NAME = "Voice Notes"
    private const val NOTES = "Transcripts"
    private const val KEEP_TRANSCRIBED = "keepTranscribed"
    private val AUDIO = setOf("wav", "mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "amr", "3gp", "mka")

    // Safer than the type an app gives: the system's own Files calls an M4A an MP3.
    internal fun audioExtension(name: String?): String? =
        name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it in AUDIO }

    private const val INDEX_SECONDS = 10L

    // Files this app is writing or has just written, which are not somebody else's.
    private val ours = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var found: List<TranscriptHistory.Entry> = emptyList()

    // Whether the folder has been looked at since the app started.
    @Volatile
    var scanned = false
        private set

    // What was in the folder the last time, until it is looked at again.
    @Synchronized
    fun restore(entries: List<TranscriptHistory.Entry>) {
        if (!scanned) found = entries
    }

    // From Android 11 an app can add files to Documents without asking for anything. Before that the
    // recordings stay inside the app until a folder is chosen.
    private fun default(): File? = if (Build.VERSION.SDK_INT < 30) null else
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), DEFAULT_NAME)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun current(context: Context): File? = prefs(context).getString(PATH, null)?.let(::File) ?: default()

    fun label(context: Context): String? = current(context)?.let { labelOf(it.path) }

    // The name as other apps show it, which may have been written with other capitals.
    private fun labelOf(path: String): String {
        val storage = Environment.getExternalStorageDirectory()
        if (!path.startsWith(storage.path + "/")) return path.removePrefix("/storage/")
        return asWritten(path.removePrefix(storage.path + "/")) { File(storage, it).list() }
    }

    fun readPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun canReadAll(context: Context): Boolean =
        context.checkSelfPermission(readPermission()) == PackageManager.PERMISSION_GRANTED

    // Whether the folder was there before this installation, with audio Android may not show yet.
    val earlier = MutableStateFlow(false)

    // Whether all the audio in the folder can be seen, as of the last look at it.
    val readable = MutableStateFlow(false)

    // Has to run before anything is saved, since that creates the folder.
    fun lookForEarlier(context: Context) {
        val prefs = prefs(context)
        if (!prefs.contains(EARLIER)) {
            val folder = current(context)
            prefs.edit().putBoolean(EARLIER, folder?.isDirectory == true)
                .putBoolean(EARLIER_NOTES, folder != null && File(folder, NOTES).isDirectory).apply()
        }
        readable.value = canReadAll(context)
        earlier.value = prefs.getBoolean(EARLIER, false) && !canReadAll(context)
    }

    fun offerEarlier() {
        earlier.value = true
    }

    fun earlierDone(context: Context) {
        prefs(context).edit().putBoolean(EARLIER, false).apply()
        earlier.value = false
    }

    // Texts of an earlier installation that this one has no way to read yet.
    fun hasNotes(context: Context): Boolean =
        prefs(context).getBoolean(EARLIER_NOTES, true) && current(context)?.let { File(it, NOTES).isDirectory && document(context, it) == null } == true

    // Whether files that were transcribed leave a light copy of their audio, or only their text.
    fun keepsTranscribed(context: Context): Boolean = prefs(context).getBoolean(KEEP_TRANSCRIBED, true)

    fun setKeepsTranscribed(context: Context, keep: Boolean) =
        prefs(context).edit().putBoolean(KEEP_TRANSCRIBED, keep).apply()

    // Where audio is listed from: the folder in use and the one inside it for transcribed files.
    private fun folders(context: Context): List<File> =
        current(context)?.let { listOf(it, File(it, TRANSCRIBED)) }.orEmpty()

    // Set when there may be audio to see that Android's index doesn't have yet.
    @Volatile
    private var unindexed = false

    // Starts over with the folder, because it is another one or more of it can be read.
    fun forget() {
        found = emptyList()
        unindexed = true
    }

    private fun index(context: Context) {
        val places = folders(context).filter { it.isDirectory }.map { it.path }
        if (places.isEmpty()) return
        val done = CountDownLatch(places.size)
        MediaScannerConnection.scanFile(context, places.toTypedArray(), null) { _, _ -> done.countDown() }
        done.await(INDEX_SECONDS, TimeUnit.SECONDS)
    }

    private fun indexed(context: Context): List<File> = runCatching {
        val path = MediaStore.Audio.Media.DATA
        context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf(path), null, null, null)?.use {
            generateSequence { if (it.moveToNext()) it.getString(0).orEmpty() else null }.map(::File).toList()
        }
    }.getOrNull().orEmpty().filter { !it.name.startsWith(".") && it.extension.lowercase(Locale.ROOT) in AUDIO }

    // Where the folder picker opens.
    fun start(context: Context): Uri? = current(context)?.also { runCatching { it.mkdirs() } }?.let(::start)

    fun start(folder: File): Uri? {
        val primary = Environment.getExternalStorageDirectory().path
        if (!folder.path.startsWith("$primary/")) return null
        return DocumentsContract.buildDocumentUri(DOCUMENTS, "primary:" + folder.path.removePrefix("$primary/"))
    }

    // The path behind a picked folder, or null when it is not in the storage of this phone.
    fun accept(context: Context, tree: Uri): File? {
        if (tree.authority != DOCUMENTS) return null
        val folder = folderPath(DocumentsContract.getTreeDocumentId(tree), Environment.getExternalStorageDirectory())
            ?: return null
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return try {
            context.contentResolver.takePersistableUriPermission(tree, flags)
            folder
        } catch (e: SecurityException) {
            Log.w(LOG_TAG, "The folder can't be kept", e)
            null
        }
    }

    fun use(context: Context, folder: File) {
        prefs(context).edit().putString(PATH, folder.path).apply()
        forget()
    }

    // Whether what is saved in the folder can be played afterwards.
    fun usable(context: Context, folder: File): Boolean {
        if (canReadAll(context)) return true
        val probe = File(folder, freeName(folder, "heardnote", "wav"))
        ours += placeOf(probe.path)
        return try {
            probe.outputStream().use { it.write(0) }
            probe.canRead()
        } catch (e: IOException) {
            false
        } finally {
            runCatching { probe.delete() }
        }
    }

    // Moves a finished file to the folder and returns how the history should refer to it. If that
    // fails for any reason the audio stays safe inside the app.
    fun keep(context: Context, file: File, title: String?, atMs: Long, transcribed: Boolean = false): String {
        val kept = copy(context, file, title, atMs, transcribed) ?: return file.name
        file.delete()
        return kept.path
    }

    fun copy(context: Context, file: File, title: String?, atMs: Long, transcribed: Boolean = false): File? {
        val folder = current(context)?.let { if (transcribed) File(it, TRANSCRIBED) else it } ?: return null
        val name = safeName(title) ?: SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date(atMs))
        val kept = write(folder, file, name) ?: writeDocument(context, folder, file, name) ?: return null
        runCatching { kept.setLastModified(atMs) }
        return kept
    }

    private fun write(folder: File, file: File, name: String): File? {
        var created: File? = null
        return try {
            folder.mkdirs()
            val target = File(folder, freeName(folder, name, file.extension))
            ours += placeOf(target.path)
            // A file we can't see may still have that name, and must not be written over.
            if (!target.createNewFile()) throw IOException("The name is taken")
            created = target
            target.outputStream().use { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) } }
            if (!target.canRead() || target.length() != file.length()) throw IOException("The copy is not complete")
            target
        } catch (e: IOException) {
            Log.i(LOG_TAG, "Not written directly: ${e.message}")
            created?.delete()
            null
        }
    }

    // Folders other than the shared ones can only be written through the permission the picker gave.
    private fun writeDocument(context: Context, folder: File, file: File, name: String): File? {
        val parent = document(context, folder) ?: return null
        if (!folder.isDirectory) try {
            DocumentsContract.createDocument(
                context.contentResolver, document(context, folder.parentFile!!)!!,
                DocumentsContract.Document.MIME_TYPE_DIR, folder.name
            )
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Couldn't create the folder", e)
            return null
        }
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension) ?: "audio/*"
        val free = freeName(folder, name, file.extension)
        ours += placeOf(File(folder, free).path)
        var created: Uri? = null
        return try {
            created = DocumentsContract.createDocument(context.contentResolver, parent, type, free)
                ?: throw IOException("Nothing was created")
            val target = folderPath(DocumentsContract.getDocumentId(created), Environment.getExternalStorageDirectory())
                ?: throw IOException("It has no path")
            ours += placeOf(target.path)
            val out = context.contentResolver.openOutputStream(created, "w") ?: throw IOException("It can't be written")
            out.use { file.inputStream().use { source -> source.copyTo(it, 1 shl 16) } }
            if (!target.canRead() || target.length() != file.length()) throw IOException("The copy can't be read back")
            target
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Couldn't save to the folder", e)
            created?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
            null
        }
    }

    // Whether the file is gone. Its text goes with it.
    fun delete(context: Context, file: File): Boolean {
        remove(context, file)
        if (file.exists()) return false
        remove(context, noteOf(file))
        found = others(setOf(file.path))
        return true
    }

    private fun remove(context: Context, file: File) {
        if (file.delete()) return
        document(context, file)?.let {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) }
        }
    }

    // The file as seen through one of the folders picked so far.
    private fun document(context: Context, file: File): Uri? {
        val primary = Environment.getExternalStorageDirectory()
        for (grant in context.contentResolver.persistedUriPermissions) {
            if (!grant.isWritePermission || grant.uri.authority != DOCUMENTS) continue
            val root = DocumentsContract.getTreeDocumentId(grant.uri)
            val rootPath = folderPath(root, primary)?.path ?: continue
            if (!file.path.equals(rootPath, ignoreCase = true) && !file.path.startsWith("$rootPath/", ignoreCase = true)) continue
            val rest = file.path.drop(rootPath.length).removePrefix("/")
            val id = if (rest.isEmpty()) root else if (root.endsWith(":")) root + rest else "$root/$rest"
            return DocumentsContract.buildDocumentUriUsingTree(grant.uri, id)
        }
        return null
    }

    // What the app knows about a recording is also written next to it, so that a new installation can
    // pick it up.
    private fun noteOf(audio: File) = File(File(audio.parentFile, NOTES), audio.name + ".json")

    fun saveNote(context: Context, audio: String, json: String) {
        val note = noteOf(File(audio))
        try {
            note.parentFile?.mkdirs()
            note.writeText(json)
        } catch (e: IOException) {
            // It belongs to an earlier installation, or the folder only opens through its permission.
            try {
                val resolver = context.contentResolver
                val existing = document(context, note) ?: return
                try {
                    resolver.openOutputStream(existing, "wt")!!.use { it.write(json.toByteArray()) }
                } catch (missing: Exception) {
                    val folder = note.parentFile!!
                    if (!folder.isDirectory) DocumentsContract.createDocument(
                        resolver, document(context, folder.parentFile!!)!!, DocumentsContract.Document.MIME_TYPE_DIR, NOTES
                    )
                    val created = DocumentsContract.createDocument(
                        resolver, document(context, folder)!!, "application/json", note.name
                    )!!
                    resolver.openOutputStream(created, "wt")!!.use { it.write(json.toByteArray()) }
                }
            } catch (failed: Exception) {
                Log.w(LOG_TAG, "Couldn't write the text next to its audio", failed)
            }
        }
    }

    private fun readNote(context: Context, audio: File): String? {
        val note = noteOf(audio)
        return runCatching { note.readText() }.getOrNull() ?: document(context, note)?.let { uri ->
            runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()
        }
    }

    // Looks at the folder again; it can hold thousands of files, so not on the main thread.
    @Synchronized
    fun scan(context: Context) {
        val known = TranscriptHistory.audioInUse(context).mapTo(HashSet(), ::placeOf)
        // The first time everything is looked at anew: a text may have become readable.
        val before = if (scanned) found.associateBy { it.id to it.savedAtMs } else emptyMap()
        if (unindexed && canReadAll(context)) {
            unindexed = false
            index(context)
        }
        val folders = folders(context)
        val places = folders.mapTo(HashSet()) { placeOf(it.path) }
        val files = (folders.flatMap { folder -> runCatching { folder.listFiles() }.getOrNull().orEmpty().toList() } +
            indexed(context).filter { file -> file.parent?.let(::placeOf) in places }).distinctBy { placeOf(it.path) }
        found = files.filter {
            !it.name.startsWith(".") && it.extension.lowercase(Locale.ROOT) in AUDIO && placeOf(it.path) !in ours &&
                placeOf(it.path) !in known && it.isFile && it.length() > 0 && it.canRead()
        }.mapNotNull { file ->
            val entry = TranscriptHistory.Entry(
                id = idOf(file.path), savedAtMs = file.lastModified(), fileName = file.name, modelName = null,
                text = "", segments = emptyList(), audio = file.path
            )
            before[entry.id to entry.savedAtMs] ?: run {
                val restored = readNote(context, file)?.let { TranscriptHistory.fromNote(it, entry) }
                if (restored != null && TranscriptHistory.write(context, restored)) null else entry
            }
        }
        scanned = true
    }

    fun others(known: Set<String>): List<TranscriptHistory.Entry> {
        val places = known.mapTo(HashSet(), ::placeOf)
        return found.filterNot { it.audio?.let(::placeOf) in places }
    }

    fun find(id: String): TranscriptHistory.Entry? = found.firstOrNull { it.id == id }

    // Audio that was in the folder already: it is the user's, whatever the app knows about it.
    fun isFound(id: String): Boolean = id.startsWith(FOUND)

    fun foundId(audio: String?): String? =
        audio?.let(::placeOf)?.let { place -> found.firstOrNull { it.audio?.let(::placeOf) == place }?.id }

    private fun idOf(path: String): String = FOUND + MessageDigest.getInstance("SHA-256")
        .digest(path.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}

// The folder, inside the one for recordings, with the audio of the files that were transcribed.
internal const val TRANSCRIBED = "Transcribed audios"

private fun inTranscribed(audio: String?) = audio != null && File(audio).parentFile?.name.equals(TRANSCRIBED, ignoreCase = true)

// Which of the two lists an entry belongs to. A recording that was picked as a file is in both.
internal val TranscriptHistory.Entry.isTranscribed: Boolean get() = imported || inTranscribed(audio)

internal val TranscriptHistory.Entry.isRecording: Boolean
    get() = !inTranscribed(audio) && (!imported || audio?.startsWith("/") == true)

// The storage of a phone doesn't tell capitals apart: "Voice Notes" and "Voice notes" are one folder,
// and Android's index may name its files either way. Paths are compared by this.
internal fun placeOf(path: String): String = path.lowercase(Locale.ROOT)

// A path with the capitals its folders were created with.
internal fun asWritten(path: String, list: (String) -> Array<String>?): String {
    var written = ""
    for (name in path.split('/')) {
        val names = list(written).orEmpty()
        val real = if (name in names) name else names.firstOrNull { it.equals(name, ignoreCase = true) } ?: name
        written = if (written.isEmpty()) real else "$written/$real"
    }
    return written
}

// An audio listed once for each way of writing its path shows only once, with the entry that knows more.
internal fun withoutTwins(entries: List<TranscriptHistory.Entry>): List<TranscriptHistory.Entry> {
    val twins = entries.filter { it.audio != null }.groupBy { placeOf(it.audio!!) }.values
        .filter { same -> same.distinctBy { it.audio }.size > 1 }
    if (twins.isEmpty()) return entries
    val hidden = twins.flatMapTo(HashSet()) { same ->
        val best = same.maxWith(compareBy({ it.text.isNotBlank() }, { it.favorite }, { it.title != null }, { it.savedAtMs }))
        same.filter { it.audio != best.audio }.map { it.id }
    }
    return entries.filterNot { it.id in hidden }
}

// "primary:Documents/Voice Notes" and the like, as the folder picker names them.
internal fun folderPath(documentId: String, primary: File): File? {
    val volume = documentId.substringBefore(':', "")
    val rest = documentId.substringAfter(':')
    val root = when {
        volume.isEmpty() || volume.contains('/') || volume.startsWith(".") -> return null
        volume == "primary" -> primary
        volume == "home" -> File(primary, "Documents")
        else -> File("/storage", volume)
    }
    return if (rest.isEmpty()) root else File(root, rest)
}

internal fun safeName(title: String?): String? = title
    // The time in a name.
    ?.replace(Regex("(?<=\\d):(?=\\d)"), "-")
    ?.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")?.replace(Regex("\\s+"), " ")
    ?.trimStart('.', ' ')?.take(80)?.trimEnd('.', ' ')?.takeIf { it.isNotBlank() }

internal fun freeName(folder: File, name: String, extension: String): String {
    var number = 1
    while (true) {
        val candidate = (if (number == 1) name else "$name ($number)") + ".$extension"
        if (!File(folder, candidate).exists()) return candidate
        number++
    }
}
