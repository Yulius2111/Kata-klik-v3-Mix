package com.gidic.app

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean

/** Pindai cepat: apakah MKV punya subtitle teks di dalamnya (hasil disimpan, jadi tidak dipindai ulang). */
object SubProbe {
    /** id video -> punya subtitle teks di dalam file. Dibaca UI (snapshot state). */
    val found = mutableStateMapOf<Long, Boolean>()

    fun isMkv(name: String): Boolean {
        val l = name.lowercase()
        return l.endsWith(".mkv") || l.endsWith(".webm")
    }

    /** Memblokir (baca file): panggil dari thread latar. */
    fun check(ctx: Context, v: VideoItem) {
        if (found.containsKey(v.id)) return
        val p = ctx.getSharedPreferences("subprobe", Context.MODE_PRIVATE)
        val key = "${v.path}|${v.durationMs}"
        if (p.contains(key)) {
            found[v.id] = p.getBoolean(key, false)
            return
        }
        val has: Boolean = try {
            ctx.contentResolver.openFileDescriptor(v.uri, "r")?.use { pfd ->
                val ch = FileInputStream(pfd.fileDescriptor).channel
                MkvParser(ch, false, { }, { true }).probe().any { it.isText }
            } ?: false
        } catch (_: Throwable) {
            return   // gagal dibaca: jangan disimpan, coba lagi lain kali
        }
        p.edit().putBoolean(key, has).apply()
        found[v.id] = has
    }
}

object Extractor {
    /** Bongkar subtitle teks dari satu MKV, simpan sebagai .srt di folder yang sama. Mengembalikan teks status. */
    fun processOne(ctx: Context, v: VideoItem, onlyEn: Boolean, cancel: AtomicBoolean, progress: (Float) -> Unit): String {
        try {
            val t0 = System.currentTimeMillis()
            val pfd = ctx.contentResolver.openFileDescriptor(v.uri, "r") ?: return "gagal membuka file"
            val subs = pfd.use {
                val ch = FileInputStream(it.fileDescriptor).channel
                MkvParser(ch, onlyEn, progress) { !cancel.get() }.parse()
            }
            if (cancel.get()) return "dibatalkan"
            if (subs.isEmpty()) return "tidak ada subtitle"
            val textTracks = subs.filter { it.isText }
            if (textTracks.isEmpty()) return "format subtitle belum didukung: " + subs.joinToString(", ") { it.codecLabel } + " (gambar atau lainnya)"
            if (onlyEn && textTracks.none { it.isEnglish }) return "tidak ada subtitle English"
            val wanted = textTracks.filter { it.cues.isNotEmpty() && (!onlyEn || it.isEnglish) }
            if (wanted.isEmpty()) return "subtitle kosong"

            val dir = File(v.path).parentFile ?: return "gagal: folder video tidak ditemukan"
            val base = v.name.substringBeforeLast('.')
            val used = HashSet<String>()
            var count = 0
            for (t in wanted) {
                val srt = SrtWriter.build(t)
                if (srt.isEmpty()) continue
                val tag = t.lang.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' }.ifEmpty { "sub" }
                var fname = if (wanted.size == 1) "$base.srt" else "$base.$tag.srt"
                var n = 2
                while (!used.add(fname)) {
                    fname = "$base.$tag.$n.srt"
                    n++
                }
                try {
                    File(dir, fname).writeBytes(srt.toByteArray(Charsets.UTF_8))
                } catch (e: Exception) {
                    return "gagal menulis $fname (beri akses semua file)"
                }
                count++
            }
            val sec = (System.currentTimeMillis() - t0) / 100 / 10.0
            return if (count == 0) "subtitle kosong" else "✓ $count file .srt · $sec dtk"
        } catch (e: Throwable) {
            return "gagal: ${e.message ?: e.javaClass.simpleName}"
        }
    }
}

private class ExItem(val v: VideoItem) {
    var checked by mutableStateOf(true)
    var status by mutableStateOf("")
}

/** Overlay manajemen MKV Subtitle Extractor untuk satu folder. */
@Composable
fun ExtractorDialog(
    folder: VideoFolder,
    settings: AppSettings,
    fileAccess: Boolean,
    onNeedAccess: () -> Unit,
    onClose: () -> Unit,
    onFinished: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember(folder.path) { folder.videos.filter { SubProbe.isMkv(it.name) }.map { ExItem(it) } }
    var running by remember { mutableStateOf(false) }
    val cancelFlag = remember { AtomicBoolean(false) }
    var progress by remember { mutableStateOf(0f) }
    var statusText by remember { mutableStateOf("${rows.size} file MKV di folder ini") }
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
    val n = rows.count { it.checked }

    fun start() {
        val sel = rows.filter { it.checked }
        if (sel.isEmpty() || running) return
        if (!fileAccess) {
            Toast.makeText(ctx, "Izinkan akses semua file dulu agar .srt bisa disimpan di folder video.", Toast.LENGTH_LONG).show()
            onNeedAccess()
            return
        }
        running = true
        cancelFlag.set(false)
        for (s in sel) s.status = "menunggu"
        val onlyEn = settings.exOnlyEnglish
        scope.launch(Dispatchers.IO) {
            var made = 0
            var done = 0
            for ((idx, item) in sel.withIndex()) {
                if (cancelFlag.get()) {
                    item.status = "dibatalkan"
                    continue
                }
                statusText = "(${idx + 1}/${sel.size}) ${item.v.name}"
                progress = 0f
                item.status = "memproses…"
                val r = Extractor.processOne(ctx, item.v, onlyEn, cancelFlag) { f -> progress = f }
                if (r.startsWith("✓")) made++
                done++
                item.status = r
            }
            val cancelled = cancelFlag.get()
            progress = if (cancelled) 0f else 1f
            statusText = (if (cancelled) "Dihentikan. " else "Selesai. ") + "$made dari $done file menghasilkan .srt"
            running = false
            withContext(Dispatchers.Main) { onFinished() }
        }
    }

    Dialog(onDismissRequest = { if (!running) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.92f).widthIn(max = 560.dp).fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(26.dp)).background(Color(0xFF26282E))
        ) {
            Text(
                "Extract Subtitle", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp)
            )
            Text(
                folder.name, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)
            )
            Text(
                ".srt disimpan di folder yang sama dengan nama sama seperti videonya.", color = Muted, fontSize = 11.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hanya subtitle English", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.exOnlyEnglish, onCheckedChange = { if (!running) settings.exOnlyEnglish = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
                )
            }
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !running) {
                    val all = rows.any { !it.checked }
                    for (x in rows) x.checked = all
                }.padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GreenCheck(rows.isNotEmpty() && rows.all { it.checked }) { v -> if (!running) for (x in rows) x.checked = v }
                Spacer(Modifier.width(12.dp))
                Text("Pilih semua", color = Color.White, fontSize = 14.sp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(rows, key = { it.v.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !running) { item.checked = !item.checked }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GreenCheck(item.checked) { v -> if (!running) item.checked = v }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (SubProbe.found[item.v.id] == true) {
                                    GreenDot()
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(item.v.name, color = Color.White, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                            }
                            if (item.status.isNotEmpty()) {
                                Text(
                                    item.status, fontSize = 12.sp,
                                    color = when {
                                        item.status.startsWith("✓") -> Color(0xFF66BB6A)
                                        item.status.startsWith("gagal") -> Color(0xFFEF5350)
                                        else -> Muted
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
            Text(
                statusText, color = Muted, fontSize = 12.sp, maxLines = 2,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
            )
            LinearProgressIndicator(
                progress = { progress }, color = Accent, trackColor = Color(0x22FFFFFF),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(6.dp)
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { if (!running) onClose() }, enabled = !running) { Text("Tutup", color = Color.White) }
                Box(
                    Modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (running || n > 0) Accent else Color(0xFF3A4252))
                        .clickable { if (running) cancelFlag.set(true) else if (n > 0) start() }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (running) "Berhenti" else "Extract Subtitle ($n)",
                        color = OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
