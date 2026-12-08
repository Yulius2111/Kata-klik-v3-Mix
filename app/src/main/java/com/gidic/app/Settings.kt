package com.gidic.app

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Semua pengaturan disimpan permanen di SharedPreferences: sekali diubah, berlaku untuk
 * video baru dan setelah aplikasi dibuka lagi.
 */
class AppSettings(ctx: Context) {
    private val p = ctx.getSharedPreferences("kataklik", Context.MODE_PRIVATE)

    private val _folderGrid = mutableStateOf(p.getBoolean("folderGrid", true))
    var folderGrid: Boolean
        get() = _folderGrid.value
        set(v) { _folderGrid.value = v; p.edit().putBoolean("folderGrid", v).apply() }

    private val _videoGrid = mutableStateOf(p.getBoolean("videoGrid", true))
    var videoGrid: Boolean
        get() = _videoGrid.value
        set(v) { _videoGrid.value = v; p.edit().putBoolean("videoGrid", v).apply() }

    /** Video lebih pendek dari ini disembunyikan (0 = tampilkan semua). Bawaan 30 menit. */
    private val _minMinutes = mutableStateOf(p.getInt("minMinutes", 30))
    var minMinutes: Int
        get() = _minMinutes.value
        set(v) { _minMinutes.value = v; p.edit().putInt("minMinutes", v).apply() }

    private val _wifiOnly = mutableStateOf(p.getBoolean("mlWifiOnly", true))
    var wifiOnly: Boolean
        get() = _wifiOnly.value
        set(v) { _wifiOnly.value = v; p.edit().putBoolean("mlWifiOnly", v).apply() }

    private val _capSize = mutableStateOf(p.getFloat("capSize", 30f))
    var capSize: Float
        get() = _capSize.value
        set(v) { _capSize.value = v; p.edit().putFloat("capSize", v).apply() }

    /** true = pakai subtitle bawaan video (MKV/WebM) sebagai sumber teks ketuk-kata; false = subtitle luar (.srt). */
    private val _useEmbedded = mutableStateOf(p.getBoolean("useEmbedded", false))
    var useEmbedded: Boolean
        get() = _useEmbedded.value
        set(v) { _useEmbedded.value = v; p.edit().putBoolean("useEmbedded", v).apply() }

    /** Ketebalan garis tepi (outline) hitam teks subtitle, 0 = mati. */
    private val _capOutline = mutableStateOf(p.getInt("capOutline", 2))
    var capOutline: Int
        get() = _capOutline.value
        set(v) { _capOutline.value = v; p.edit().putInt("capOutline", v).apply() }

    /** Latar hitam transparan di belakang subtitle (seperti YouTube). */
    private val _capBg = mutableStateOf(p.getBoolean("capBg", false))
    var capBg: Boolean
        get() = _capBg.value
        set(v) { _capBg.value = v; p.edit().putBoolean("capBg", v).apply() }

    private val _capBgAlpha = mutableStateOf(p.getFloat("capBgAlpha", 0.5f))
    var capBgAlpha: Float
        get() = _capBgAlpha.value
        set(v) { _capBgAlpha.value = v; p.edit().putFloat("capBgAlpha", v).apply() }

    /** Jarak subtitle dari tepi bawah layar (dp). Makin besar = makin ke atas. */
    private val _capBottom = mutableStateOf(p.getInt("capBottom", 28))
    var capBottom: Int
        get() = _capBottom.value
        set(v) { _capBottom.value = v; p.edit().putInt("capBottom", v).apply() }

    private val _fill = mutableStateOf(p.getBoolean("fillMode", false))
    var fill: Boolean
        get() = _fill.value
        set(v) { _fill.value = v; p.edit().putBoolean("fillMode", v).apply() }

    private val _softwareDecode = mutableStateOf(p.getBoolean("softDecode", false))
    var softwareDecode: Boolean
        get() = _softwareDecode.value
        set(v) { _softwareDecode.value = v; p.edit().putBoolean("softDecode", v).apply() }

    private val _showTools = mutableStateOf(p.getBoolean("showTools", true))
    var showTools: Boolean
        get() = _showTools.value
        set(v) { _showTools.value = v; p.edit().putBoolean("showTools", v).apply() }

    /** Kecerahan layar player (-1 = ikut sistem). */
    private val _brightness = mutableStateOf(p.getFloat("brightness", -1f))
    var brightness: Float
        get() = _brightness.value
        set(v) { _brightness.value = v; p.edit().putFloat("brightness", v).apply() }

    private val _exOnlyEnglish = mutableStateOf(p.getBoolean("exEn", false))
    var exOnlyEnglish: Boolean
        get() = _exOnlyEnglish.value
        set(v) { _exOnlyEnglish.value = v; p.edit().putBoolean("exEn", v).apply() }
}

// ======================= Komponen kecil =======================

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
}

@Composable
private fun ChoiceRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.width(72.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, o ->
                val on = i == selected
                val shape = RoundedCornerShape(12.dp)
                Box(
                    Modifier.weight(1f).height(42.dp).clip(shape).background(if (on) Accent else BtnBg)
                        .border(1.4f.dp, if (on) Accent else Color(0xFF3A4660), shape).clickable { onSelect(i) },
                    contentAlignment = Alignment.Center
                ) { Text(o, color = if (on) OnAccent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
        )
    }
}

private fun mb(b: Long): String = if (b >= 1024L * 1024L) "%.1f MB".format(b / 1048576.0) else "%d KB".format(b / 1024)

@Composable
private fun ModelRow(label: String, lang: String, wifiOnly: Boolean) {
    val ctx = LocalContext.current
    var downloaded by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(tick) {
        MlKit.isDownloaded(lang) { downloaded = it }
        size = withContext(Dispatchers.IO) { MlKit.sizeOf(ctx, lang) }
    }

    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(RowBg)
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Model $label", color = Color.White, fontSize = 15.sp)
            val st = when {
                busy -> "Sedang bekerja…"
                downloaded == null -> "Memeriksa…"
                downloaded == true -> "✓ Terunduh" + if (size > 0) " · ${mb(size)}" else ""
                else -> "Belum diunduh"
            }
            Text(st, color = if (downloaded == true && !busy) Accent else Muted, fontSize = 12.sp)
        }
        val canAct = !busy && downloaded != null
        Box(
            Modifier.clip(RoundedCornerShape(12.dp))
                .background(if (!canAct) Color(0xFF3A4252) else if (downloaded == true) Color(0xFF2A3548) else Accent)
                .clickable(enabled = canAct) {
                    busy = true
                    if (downloaded == true) {
                        MlKit.delete(lang) { err ->
                            busy = false
                            if (err != null) Toast.makeText(ctx, "Gagal menghapus: $err", Toast.LENGTH_LONG).show()
                            tick++
                        }
                    } else {
                        Toast.makeText(ctx, "Mengunduh model $label…", Toast.LENGTH_SHORT).show()
                        MlKit.download(lang, wifiOnly) { err ->
                            busy = false
                            Toast.makeText(ctx, if (err == null) "Model $label siap" else "Gagal mengunduh: $err", Toast.LENGTH_LONG).show()
                            tick++
                        }
                    }
                }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (downloaded == true) "Hapus" else "Unduh",
                color = if (downloaded == true || !canAct) Color.White else OnAccent,
                fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
        }
    }
}

// ======================= Layar Pengaturan (menu titik 3 di Home) =======================

@Composable
fun SettingsScreen(s: AppSettings, onBack: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar("Pengaturan", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("TAMPILAN")
            ChoiceRow("Folder", listOf("Grid", "Mendatar"), if (s.folderGrid) 0 else 1) { s.folderGrid = it == 0 }
            ChoiceRow("Video", listOf("Grid", "Mendatar"), if (s.videoGrid) 0 else 1) { s.videoGrid = it == 0 }
            Text(
                "Mode mendatar menampilkan nama lengkap tanpa terpotong. Tahan folder atau video untuk melihat nama penuh.",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )

            SectionTitle("FILTER VIDEO")
            Text(
                if (s.minMinutes == 0) "Semua video ditampilkan" else "Sembunyikan video di bawah ${s.minMinutes} menit",
                color = Color.White, fontSize = 15.sp
            )
            Slider(
                value = s.minMinutes.toFloat(),
                onValueChange = { s.minMinutes = (it / 5f).roundToInt() * 5 },
                valueRange = 0f..120f, steps = 23,
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent)
            )
            Text(
                "Video yang lebih pendek tidak ikut masuk daftar. Folder yang tidak punya video tersisa juga disembunyikan. 0 = matikan filter.",
                color = Muted, fontSize = 12.sp
            )

            SectionTitle("TERJEMAHAN OFFLINE (GOOGLE ML KIT)")
            ModelRow("Inggris", MlKit.EN, s.wifiOnly)
            ModelRow("Indonesia", MlKit.ID, s.wifiOnly)
            SwitchRow("Unduh hanya lewat Wi-Fi", s.wifiOnly) { s.wifiOnly = it }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                var total by remember { mutableStateOf(0L) }
                LaunchedEffect(Unit) { total = withContext(Dispatchers.IO) { MlKit.totalSize(ctx) } }
                Text(
                    "Total model: " + if (total > 0) mb(total) else "—",
                    color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).border(1.2f.dp, Accent, RoundedCornerShape(12.dp))
                        .clickable {
                            MlKit.translate("hello") { r, e ->
                                Toast.makeText(ctx, if (r != null) "hello = $r" else (e ?: "Gagal"), Toast.LENGTH_LONG).show()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) { Text("Tes terjemahan", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            }
            Text(
                "Kata di subtitle diterjemahkan Inggris ke Indonesia langsung di perangkat tanpa internet. Unduh kedua model sekali saja.",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )

            SectionTitle("EXTRACT SUBTITLE (MKV)")
            Text(
                "Masuk ke folder lalu ketuk Extract Subtitle. Video yang punya subtitle di dalam file ditandai bintik hijau di thumbnail.",
                color = Muted, fontSize = 12.sp
            )
            SwitchRow("Hanya subtitle English", s.exOnlyEnglish) { s.exOnlyEnglish = it }

            Spacer(Modifier.height(32.dp).navigationBarsPadding())
        }
    }
}

// ======================= Panel "Setting" di dalam player (overlay dari samping) =======================

@Composable
private fun PanelLabel(text: String) {
    Text(text, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}

@Composable
private fun SquareBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x33FFFFFF)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun PlayerSettingsPanel(
    s: AppSettings,
    audioTracks: List<Pair<Int, String>>,
    curAudio: Int,
    onPickAudio: (Int) -> Unit,
    onOpenSub: () -> Unit,
    onSetDecode: (Boolean) -> Unit,
    onSetSource: (Boolean) -> Unit,
    embTracks: List<Pair<Long, String>>,
    curEmb: Long,
    embBusy: Boolean,
    onPickEmb: (Long) -> Unit,
    onClose: () -> Unit
) {
    Column(
        Modifier.fillMaxHeight().width(310.dp).background(Color(0xD90B1220))
            .verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Setting", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Box(Modifier.size(40.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) { CloseIcon(Color.White) }
        }

        PanelLabel("SUBTITLE")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, emb) in listOf("Subtitle luar" to false, "Bawaan video" to true)) {
                val on = s.useEmbedded == emb
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) Accent else Color(0x33FFFFFF)).clickable { if (!on) onSetSource(emb) },
                    contentAlignment = Alignment.Center
                ) { Text(label, color = if (on) OnAccent else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!s.useEmbedded) {
            Row(
                Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x33FFFFFF)).clickable(onClick = onOpenSub)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CCIcon(Color.White)
                Spacer(Modifier.width(12.dp))
                Text("Buka subtitle", color = Color.White, fontSize = 15.sp)
            }
        } else {
            Text(
                when {
                    embTracks.isEmpty() -> "Tidak ada subtitle teks bawaan di video ini."
                    embBusy -> "Membaca subtitle dari video…"
                    else -> "Subtitle bawaan dimuat. Ketuk kata untuk terjemahan."
                },
                color = Color(0xCCFFFFFF), fontSize = 12.sp
            )
            for ((no, name) in embTracks) {
                val on = no == curEmb
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) Color(0x4454B88F) else Color(0x22FFFFFF))
                        .clickable { onPickEmb(no) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, color = if (on) Accent else Color.White, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                    if (on) Text("✓", color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Posisi", color = Color.White, fontSize = 15.sp, modifier = Modifier.width(64.dp))
            SquareBtn({ s.capBottom = (s.capBottom + 8).coerceAtMost(260) }) { ArrowIcon(true, Color.White) }
            Text("${s.capBottom}", color = Color(0xCCFFFFFF), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.width(52.dp))
            SquareBtn({ s.capBottom = (s.capBottom - 8).coerceAtLeast(0) }) { ArrowIcon(false, Color.White) }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ukuran", color = Color.White, fontSize = 15.sp, modifier = Modifier.width(64.dp))
            SquareBtn({ s.capSize = (s.capSize - 2f).coerceAtLeast(16f) }) { Text("A-", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Text("${s.capSize.roundToInt()}", color = Color(0xCCFFFFFF), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.width(52.dp))
            SquareBtn({ s.capSize = (s.capSize + 2f).coerceAtMost(60f) }) { Text("A+", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Outline", color = Color.White, fontSize = 15.sp, modifier = Modifier.width(64.dp))
            SquareBtn({ s.capOutline = (s.capOutline - 1).coerceAtLeast(0) }) { Text("-", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            Text(if (s.capOutline == 0) "Mati" else "${s.capOutline}", color = Color(0xCCFFFFFF), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.width(52.dp))
            SquareBtn({ s.capOutline = (s.capOutline + 1).coerceAtMost(8) }) { Text("+", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Latar", color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = s.capBg, onCheckedChange = { s.capBg = it },
                colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White)
            )
        }
        if (s.capBg) {
            Text("Transparansi hitam ${(s.capBgAlpha * 100).roundToInt()}%", color = Color(0xCCFFFFFF), fontSize = 12.sp)
            Slider(
                value = s.capBgAlpha, onValueChange = { s.capBgAlpha = it }, valueRange = 0.1f..1f,
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent)
            )
        }

        // Track audio: hanya muncul bila video punya 2 audio atau lebih
        if (audioTracks.size >= 2) {
            PanelLabel("TRACK AUDIO")
            for ((id, name) in audioTracks) {
                val on = id == curAudio
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) Color(0x4454B88F) else Color(0x22FFFFFF))
                        .clickable { onPickAudio(id) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, color = if (on) Accent else Color.White, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                    if (on) Text("✓", color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        PanelLabel("VIDEO")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dekode", color = Color.White, fontSize = 15.sp, modifier = Modifier.width(64.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, soft) in listOf("Otomatis" to false, "Software" to true)) {
                    val on = s.softwareDecode == soft
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) Accent else Color(0x33FFFFFF)).clickable { onSetDecode(soft) },
                        contentAlignment = Alignment.Center
                    ) { Text(label, color = if (on) OnAccent else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Layar", color = Color.White, fontSize = 15.sp, modifier = Modifier.width(64.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, fill) in listOf("Fit" to false, "Fill" to true)) {
                    val on = s.fill == fill
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) Accent else Color(0x33FFFFFF)).clickable { s.fill = fill },
                        contentAlignment = Alignment.Center
                    ) { Text(label, color = if (on) OnAccent else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
