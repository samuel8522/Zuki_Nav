package com.th4rv4.zukinav.ui

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local voice history for Talk: the rider's own outgoing group PTT
 * transmissions, saved on this device only, newest kept first, oldest
 * deleted past [MAX]. Nothing is uploaded, shared, or readable by other
 * riders, and no other rider's audio is recorded.
 */
object VoiceHistory {
    const val FOLDER = "voice_history"
    const val MAX = 50
    const val MAX_BYTES = 3_000_000

    /** ptt-<13-digit epoch ms>-<6 lowercase hex>.webm — validated on every entry point. */
    const val NAME_REGEX = "^ptt-\\d{13}-[a-f0-9]{6}\\.webm$"

    fun dir(context: Context): File = File(context.filesDir, FOLDER)

    fun clipFileName(ts: Long, rand: String): String = "ptt-$ts-$rand.webm"

    fun validName(name: String): Boolean = Regex(NAME_REGEX).matches(name)

    fun clipTs(name: String): Long =
        name.removePrefix("ptt-").substringBefore('.').substringBefore('-').toLongOrNull() ?: 0L

    /** Decodes base64 WebM and stores it locally, then prunes to the newest [MAX]. */
    fun save(context: Context, name: String, base64: String): Boolean {
        if (!validName(name) || base64.isEmpty() || base64.length > 4_200_000) return false
        val bytes = try { Base64.decode(base64, Base64.DEFAULT) } catch (_: IllegalArgumentException) { return false }
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return false
        return try {
            val folder = dir(context)
            folder.mkdirs()
            File(folder, name).writeBytes(bytes)
            prune(folder)
            true
        } catch (_: Exception) { false }
    }

    /** Deletes the oldest clip files past max, oldest first. Returns how many were removed. */
    fun prune(folder: File, max: Int = MAX): Int {
        val clips = folder.listFiles()?.filter { it.isFile && validName(it.name) } ?: return 0
        if (clips.size <= max) return 0
        var removed = 0
        clips.sortedBy { clipTs(it.name) }.take(clips.size - max).forEach { if (it.delete()) removed++ }
        return removed
    }

    /** JSON array of {id, ts, bytes}, newest first. */
    fun list(context: Context): String {
        val clips = dir(context).listFiles()?.filter { it.isFile && validName(it.name) } ?: return "[]"
        val arr = JSONArray()
        clips.sortedByDescending { clipTs(it.name) }.forEach { f ->
            arr.put(JSONObject().put("id", f.name).put("ts", clipTs(f.name)).put("bytes", f.length()))
        }
        return arr.toString()
    }

    /** Base64 of one clip, or "" when the id is invalid or too large. */
    fun data(context: Context, id: String): String {
        if (!validName(id)) return ""
        val f = File(dir(context), id)
        if (!f.isFile || f.length() > MAX_BYTES) return ""
        return try { Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) } catch (_: Exception) { "" }
    }

    fun delete(context: Context, id: String): Boolean {
        if (!validName(id)) return false
        return try { File(dir(context), id).delete() } catch (_: Exception) { false }
    }
}
