@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gidic.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

// ======================= Kotak dengan tooltip nama lengkap (tahan lama) =======================

/** Ketuk = onClick. Tahan = muncul nama lengkap seperti toast kecil di dekat item (ala MX Player). */
@Composable
internal fun TipBox(name: String, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    var tip by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.combinedClickable(
            onClick = onClick,
            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); tip = true }
        )
    ) {
        content()
        if (tip) {
            LaunchedEffect(Unit) { delay(3000); tip = false }
            Popup(alignment = Alignment.BottomCenter, onDismissRequest = { tip = false }) {
                Text(
                    name, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 270.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xF02B3445)).padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

// ======================= HOME: folder (grid atau mendatar) =======================

@Composable
fun HomeScreen(
    folders: List<VideoFolder>,
    loading: Boolean,
    hasPerm: Boolean,
    grid: Boolean,
    onRequestPerm: () -> Unit,
    onOpen: (VideoFolder) -> Unit,
    onVocab: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar("KataKlik", null) {
            Box {
                IconBtn({ menu = true }) { MoreIcon(Color.White) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Kosakata") }, onClick = { menu = false; onVocab() })
                    DropdownMenuItem(text = { Text("Pengaturan") }, onClick = { menu = false; onSettings() })
                    DropdownMenuItem(text = { Text("Segarkan") }, onClick = { menu = false; onRefresh() })
                }
            }
        }
        when {
            !hasPerm -> Column(
                Modifier.fillMaxSize().padding(32.dp),
                Arrangement.Center, Alignment.CenterHorizontally
            ) {
                Text("KataKlik butuh izin membaca video untuk menampilkan folder.", color = Muted, textAlign = TextAlign.Center, fontSize = 15.sp)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Accent).clickable(onClick = onRequestPerm)
                        .padding(horizontal = 26.dp, vertical = 12.dp)
                ) { Text("Beri izin", color = OnAccent, fontWeight = FontWeight.Medium) }
            }
            folders.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator(color = Accent)
                else Text("Tidak ada video ditemukan.", color = Muted, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
            }
            grid -> LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(folders, key = { it.path }) { f ->
                    TipBox(f.name, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), { onOpen(f) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            FolderIcon(FolderColor, Modifier.size(width = 84.dp, height = 68.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                f.name, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, textAlign = TextAlign.Center,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                            Text("${f.videos.size} video", color = Muted, fontSize = 11.sp)
                        }
                    }
                }
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(folders, key = { it.path }) { f ->
                    TipBox(f.name, Modifier.fillMaxWidth(), { onOpen(f) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FolderIcon(FolderColor, Modifier.size(width = 44.dp, height = 36.dp))
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                // Mode mendatar: nama ditampilkan penuh (boleh turun baris), tidak dipotong
                                Text(f.name, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp)
                                Text("${f.videos.size} video", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================= Isi folder: video (grid atau mendatar) =======================

@Composable
internal fun VideoThumb(v: VideoItem, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, v.id) {
        value = withContext(Dispatchers.IO) { Thumbs.load(ctx, v) }
    }
    Box(modifier.background(Color(0xFF1B2639))) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun ThumbBox(v: VideoItem, progress: Float, hasSub: Boolean, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp))) {
        VideoThumb(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        if (hasSub) GreenDot(Modifier.align(Alignment.TopStart).padding(6.dp))
        Text(
            fmtTime(v.durationMs), color = Color.White, fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                .clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
        if (progress > 0.01f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(Accent))
        }
    }
}

@Composable
fun FolderScreen(
    folder: VideoFolder,
    lastId: Long,
    tick: Int,
    grid: Boolean,
    progressOf: (VideoItem) -> Float,
    onBack: () -> Unit,
    onPlay: (VideoItem) -> Unit,
    onSub: (File) -> Unit,
    onExtract: () -> Unit
) {
    val ctx = LocalContext.current
    val hasMkv = remember(folder.videos) { folder.videos.any { SubProbe.isMkv(it.name) } }

    // Pindai cepat tiap MKV: ada subtitle di dalamnya atau tidak -> bintik hijau di thumbnail.
    LaunchedEffect(folder.path, folder.videos) {
        withContext(Dispatchers.IO) {
            for (v in folder.videos) if (SubProbe.isMkv(v.name)) SubProbe.check(ctx, v)
        }
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(folder.name, onBack) {
            if (hasMkv) {
                Box(
                    Modifier.padding(end = 10.dp).clip(RoundedCornerShape(18.dp))
                        .border(1.dp, Accent, RoundedCornerShape(18.dp)).clickable(onClick = onExtract)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) { Text("Extract Subtitle", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            }
        }
        if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(100.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(folder.videos, key = { it.id }) { v ->
                    val progress = remember(tick, v.path) { progressOf(v) }
                    val hasSub = SubProbe.found[v.id] == true
                    TipBox(v.name, Modifier.fillMaxWidth(), { onPlay(v) }) {
                        Column(Modifier.fillMaxWidth()) {
                            ThumbBox(v, progress, hasSub, Modifier)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                v.name.substringBeforeLast('.'),
                                color = if (v.id == lastId) Accent else Color.White,
                                fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                // File subtitle (.srt) yang ada di folder ini
                items(folder.subs, key = { "sub:" + it.absolutePath }) { f ->
                    TipBox(f.name, Modifier.fillMaxWidth(), { onSub(f) }) {
                        Column(Modifier.fillMaxWidth()) {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1B2639)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(painterResource(R.drawable.ic_srt), null, Modifier.fillMaxHeight().padding(8.dp), contentScale = ContentScale.Fit)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(f.name, color = Muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp), modifier = Modifier.fillMaxSize()) {
                items(folder.videos, key = { it.id }) { v ->
                    val progress = remember(tick, v.path) { progressOf(v) }
                    val hasSub = SubProbe.found[v.id] == true
                    TipBox(v.name, Modifier.fillMaxWidth(), { onPlay(v) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ThumbBox(v, progress, hasSub, Modifier.width(136.dp))
                            Spacer(Modifier.width(12.dp))
                            // Mode mendatar: nama penuh, tidak dipotong
                            Text(
                                v.name.substringBeforeLast('.'),
                                color = if (v.id == lastId) Accent else Color.White,
                                fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                items(folder.subs, key = { "sub:" + it.absolutePath }) { f ->
                    TipBox(f.name, Modifier.fillMaxWidth(), { onSub(f) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.width(136.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1B2639)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(painterResource(R.drawable.ic_srt), null, Modifier.fillMaxHeight().padding(8.dp), contentScale = ContentScale.Fit)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(f.name, color = Muted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

// ======================= Kosakata (menu titik 3 di Home) =======================

@Composable
fun VocabScreen(
    history: History,
    selected: MutableList<String>,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit
) {
    val list = history.items.reversed()
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar("Kosakata", onBack)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            if (list.isEmpty()) item { Text("Belum ada kata yang diterjemahkan.", color = Muted, fontSize = 14.sp) }
            items(list, key = { it.word.lowercase() }) { item ->
                val k = item.word.lowercase()
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(RowBg)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GreenCheck(k in selected) { if (it) selected.add(k) else selected.remove(k) }
                    Spacer(Modifier.width(14.dp))
                    Text(item.word, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(100.dp))
                    Text("=", color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(item.meaning, color = Muted, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(Modifier.clickable { history.remove(item.word); selected.remove(k) }.padding(4.dp)) { TrashIcon(Muted) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(14.dp)).background(Accent).clickable(onClick = onExport),
                contentAlignment = Alignment.Center
            ) { Text("Export Excel", color = OnAccent, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            Box(
                Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2A3548)).clickable(onClick = onClear),
                contentAlignment = Alignment.Center
            ) { Text("Hapus Riwayat", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

// ======================= Popup cari subtitle (gambar 3) =======================

@Composable
private fun DlgRow(onClick: () -> Unit, highlight: Boolean, icon: @Composable () -> Unit, text: String) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterStart) { icon() }
        Spacer(Modifier.width(14.dp))
        Text(text, color = if (highlight) Accent else Color.White, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SubtitleDialog(
    startDir: String,
    videoBase: String,
    fileAccess: Boolean,
    onNeedAccess: () -> Unit,
    onPick: (String) -> Unit,
    onManual: () -> Unit,
    onOnline: () -> Unit,
    onSkip: () -> Unit
) {
    var dir by remember(startDir) { mutableStateOf(startDir) }
    val entries: Pair<List<File>, List<File>> = remember(dir, fileAccess) {
        if (!fileAccess) Pair(emptyList<File>(), emptyList<File>())
        else {
            val all = File(dir).listFiles()?.toList() ?: emptyList()
            val dirs = all.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
            val subs = all.filter { it.isFile && it.extension.lowercase() == "srt" }
                .sortedWith(compareByDescending<File> { isSameNameSub(it, videoBase) }.thenBy { it.name.lowercase() })
            Pair(dirs, subs)
        }
    }
    val canUp = dir != "/" && dir != "/storage" && File(dir).parent != null

    Dialog(onDismissRequest = onSkip, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.88f).widthIn(max = 520.dp).fillMaxHeight(0.9f)
                .clip(RoundedCornerShape(26.dp)).background(Color(0xFF26282E))
        ) {
            Text(
                "Pilih subtitle", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp)
            )
            Text(
                dir, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                if (!fileAccess) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Untuk menelusuri folder dan membaca .srt, izinkan akses semua file. Atau pilih file secara manual.",
                                color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Box(
                                Modifier.clip(RoundedCornerShape(12.dp)).background(Accent).clickable(onClick = onNeedAccess)
                                    .padding(horizontal = 22.dp, vertical = 10.dp)
                            ) { Text("Beri akses file", color = OnAccent, fontWeight = FontWeight.Medium) }
                        }
                    }
                } else {
                    if (canUp) item {
                        DlgRow({ dir = File(dir).parent ?: dir }, false, { BackIcon(Color.White) }, "(Folder up)")
                    }
                    items(entries.first, key = { it.absolutePath }) { f ->
                        DlgRow({ dir = f.absolutePath }, false, { FolderIcon(Color(0xFFB9BEC9), Modifier.size(width = 26.dp, height = 22.dp)) }, f.name)
                    }
                    items(entries.second, key = { it.absolutePath }) { f ->
                        DlgRow({ onPick(f.absolutePath) }, isSameNameSub(f, videoBase), { CCIcon(Accent) }, f.name)
                    }
                    if (entries.first.isEmpty() && entries.second.isEmpty()) item {
                        Text("Tidak ada subfolder atau file .srt di sini.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onManual) { Text("Pilih file…", color = Color.White) }
                TextButton(onClick = onOnline) { Text("Cari online", color = Color.White) }
                TextButton(onClick = onSkip) { Text("Tanpa subtitle", color = Accent) }
            }
        }
    }
}
