package com.guitarglasses

import android.content.Context
import java.io.File

data class SongFile(val id: String, val title: String, val artist: String?)

/**
 * Songs are plain ChordPro files in the app's external files folder, so they can also be copied with
 *   adb push mysong.cho /sdcard/Android/data/com.guitarglasses/files/songs/
 */
class SongRepository(private val context: Context) {
    val dir: File = (context.getExternalFilesDir("songs") ?: File(context.filesDir, "songs")).also { it.mkdirs() }

    init {
        val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("samples_installed", false)) {
            context.assets.list("songs")?.forEach { name ->
                val target = File(dir, name)
                if (!target.exists()) {
                    context.assets.open("songs/$name").use { input -> target.outputStream().use { input.copyTo(it) } }
                }
            }
            prefs.edit().putBoolean("samples_installed", true).apply()
        }
    }

    @Synchronized
    fun list(): List<SongFile> = (dir.listFiles() ?: emptyArray())
        .filter { it.isFile && (it.extension.equals("cho", true) || it.extension.equals("chordpro", true) || it.extension.equals("txt", true)) }
        .map { f ->
            val song = ChordPro.parse(f.readText(), f.nameWithoutExtension)
            SongFile(f.name, song.title, song.artist)
        }
        .sortedBy { it.title.lowercase() }

    @Synchronized
    fun read(id: String): String? = file(id)?.takeIf { it.exists() }?.readText()

    fun load(id: String): Song? = read(id)?.let { ChordPro.parse(it, id.substringBeforeLast('.')) }

    @Synchronized
    fun save(id: String, text: String): String? {
        val f = file(id) ?: return null
        f.writeText(text)
        return f.name
    }

    /** Creates a new file named after the song title and returns its id. */
    @Synchronized
    fun create(text: String): String {
        val title = ChordPro.parse(text, "song").title
        val base = safeName(title).ifBlank { "song" }
        var name = "$base.cho"
        var n = 2
        while (File(dir, name).exists()) name = "$base-${n++}.cho"
        File(dir, name).writeText(text)
        return name
    }

    @Synchronized
    fun delete(id: String): Boolean = file(id)?.delete() ?: false

    private fun file(id: String): File? {
        val name = safeName(id)
        if (name.isBlank() || name != id) return null
        return File(dir, name)
    }

    companion object {
        /** Keeps letters (including Thai), digits, dot, dash and underscore; no path separators. */
        fun safeName(s: String): String =
            s.trim().replace(Regex("""\s+"""), "-")
                .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' || ChordPro.isAttachingMark(it) }
                .trimStart('.')
                .take(80)
    }
}
