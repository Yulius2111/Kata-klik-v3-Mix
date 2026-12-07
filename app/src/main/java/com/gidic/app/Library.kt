package com.gidic.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import java.io.File

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val path: String,
    val durationMs: Long
)

data class VideoFolder(val path: String, val name: String, val videos: List<VideoItem>, val subs: List<File> = emptyList())

internal fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            var ie = i
            while (ie < a.length && a[ie].isDigit()) ie++
            var je = j
            while (je < b.length && b[je].isDigit()) je++
            val na = a.substring(i, ie).trimStart('0')
            val nb = b.substring(j, je).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return c
            i = ie
            j = je
        } else {
            val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (c != 0) return c
            i++
            j++
        }
    }
    return (a.length - i) - (b.length - j)
}

object Library {
    fun videoPerm(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasVideoPerm(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, videoPerm()) == PackageManager.PERMISSION_GRANTED

    /** Akses file mentah (untuk menelusuri folder & membaca .srt). */
    fun hasFileAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun openAllFilesSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        } catch (_: Exception) {
            try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } catch (_: Exception) {}
        }
    }

    fun openAppSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        } catch (_: Exception) {}
    }

    /** Baca semua video dari MediaStore, kelompokkan per folder (hanya folder yang berisi video). */
    @Suppress("DEPRECATION")
    fun scan(ctx: Context): List<VideoFolder> {
        val items = ArrayList<VideoItem>()
        val proj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DURATION
        )
        try {
            ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val iData = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (c.moveToNext()) {
                    val path = c.getString(iData) ?: continue
                    if (path.isEmpty()) continue
                    val id = c.getLong(iId)
                    items.add(
                        VideoItem(
                            id = id,
                            uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                            name = c.getString(iName) ?: File(path).name,
                            path = path,
                            durationMs = c.getLong(iDur)
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        val access = hasFileAccess(ctx)
        return items.groupBy { File(it.path).parent ?: "/" }
            .map { (dir, vids) ->
                val subs = if (access) {
                    (File(dir).listFiles()?.toList() ?: emptyList())
                        .filter { it.isFile && it.extension.lowercase() == "srt" }
                        .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                } else emptyList<File>()
                VideoFolder(dir, File(dir).name.ifEmpty { dir }, vids.sortedWith { a, b -> naturalCompare(a.name, b.name) }, subs)
            }
            .sortedWith { a, b -> naturalCompare(a.name, b.name) }
    }
}

/** srt dianggap "senama" bila namanya sama dengan video, atau diawali nama video + titik (mis. Video.en.srt). */
internal fun isSameNameSub(f: File, videoBase: String): Boolean {
    val n = f.nameWithoutExtension
    return n.equals(videoBase, true) || n.startsWith("$videoBase.", true)
}

/** Cari subtitle otomatis: yang pernah dipilih untuk video ini, lalu srt senama di folder video. */
internal fun findAutoSub(saved: String?, v: VideoItem): Pair<String, ByteArray>? {
    if (!saved.isNullOrEmpty()) {
        val f = File(saved)
        if (f.isFile) try { return f.absolutePath to f.readBytes() } catch (_: Exception) {}
    }
    val base = v.name.substringBeforeLast('.')
    val dir = File(v.path).parentFile ?: return null
    val cands = dir.listFiles()?.filter { it.isFile && it.extension.lowercase() == "srt" && isSameNameSub(it, base) } ?: return null
    // Prioritas: persis senama, lalu bertag English (.en/.eng/.english), lalu sisanya (mis. hasil extract banyak bahasa).
    val enTag = Regex("\\.(en|eng|english)(\\.\\d+)?$", RegexOption.IGNORE_CASE)
    val best = cands.minByOrNull {
        val n = it.nameWithoutExtension
        when {
            n.equals(base, true) -> 0
            enTag.containsMatchIn(n) -> 1
            else -> 2
        }
    } ?: return null
    return try { best.absolutePath to best.readBytes() } catch (_: Exception) { null }
}

object Thumbs {
    private val cache = LruCache<Long, Bitmap>(80)

    @Suppress("DEPRECATION")
    fun load(ctx: Context, v: VideoItem): Bitmap? {
        cache.get(v.id)?.let { return it }
        val bmp: Bitmap? = try {
            if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(v.uri, Size(480, 270), null)
            else MediaStore.Video.Thumbnails.getThumbnail(ctx.contentResolver, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        } catch (_: Exception) { null }
        if (bmp != null) cache.put(v.id, bmp)
        return bmp
    }
}
