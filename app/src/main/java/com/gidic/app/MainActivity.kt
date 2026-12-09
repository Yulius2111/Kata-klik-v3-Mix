@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.gidic.app

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

private val WORD = Regex("[\\w’'-]+")
private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

class MainActivity : ComponentActivity() {
    /** Intent baru dari app lain (mis. Stremio) saat KataKlik sudah terbuka. */
    var newIntentState by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) { KataKlikApp(this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        newIntentState = intent
    }
}

@Composable
fun KataKlikApp(activity: MainActivity) {
    val ctx = LocalContext.current
    val libVLC = remember { LibVLC(ctx, arrayListOf("--no-spu")) }
    val player = remember { MediaPlayer(libVLC) }
    val pfdRef = remember { arrayOfNulls<ParcelFileDescriptor>(1) }
    DisposableEffect(Unit) {
        onDispose {
            try { player.stop(); player.detachViews(); player.release(); libVLC.release(); pfdRef[0]?.close() } catch (_: Exception) {}
        }
    }

    // Semua pengaturan tersimpan permanen (lihat AppSettings).
    val s = remember { AppSettings(ctx) }

    // ---------- Navigasi: Home -> Folder -> Player (landscape) ----------
    var folders by remember { mutableStateOf<List<VideoFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var hasPerm by remember { mutableStateOf(Library.hasVideoPerm(ctx)) }
    var fileAccess by remember { mutableStateOf(Library.hasFileAccess(ctx)) }
    var askedPerm by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var openFolderPath by remember { mutableStateOf<String?>(null) }
    var showVocab by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var extractorOpen by remember { mutableStateOf(false) }
    // Dibuka dari app lain (Stremio / Open with)? Langsung masuk player, tanpa melewati Home.
    val initialExt = remember { External.parse(ctx, activity.intent) }
    var externalMode by remember { mutableStateOf(initialExt != null) }
    var extSubs by remember { mutableStateOf(initialExt?.subs ?: emptyList<Uri>()) }
    var extStartMs by remember { mutableLongStateOf(initialExt?.startMs ?: 0L) }
    var current by remember { mutableStateOf<VideoItem?>(initialExt?.item) }
    var subDialog by remember { mutableStateOf(false) }
    var onlineDialog by remember { mutableStateOf(false) }
    var posTick by remember { mutableIntStateOf(0) }
    var brightness by remember { mutableFloatStateOf(s.brightness) }
    var panelOpen by remember { mutableStateOf(false) }
    val inPlayer = current != null

    // ---------- State player ----------
    var playing by remember { mutableStateOf(false) }
    var posMs by remember { mutableLongStateOf(0L) }
    var lenMs by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    val history = remember { History(ctx) }

    var cues by remember { mutableStateOf<List<Cue>>(emptyList()) }
    var caption by remember { mutableStateOf("") }
    var curIdx by remember { mutableIntStateOf(-1) }
    var videoName by remember { mutableStateOf(initialExt?.item?.name ?: "") }
    var showControls by remember { mutableStateOf(false) }
    var popupOpen by remember { mutableStateOf(false) }
    var popupWord by remember { mutableStateOf("") }
    var meaning by remember { mutableStateOf("") }
    var selRange by remember { mutableStateOf<IntRange?>(null) }
    var suppressTap by remember { mutableStateOf(false) }
    val prefs = remember { ctx.getSharedPreferences("kataklik", android.content.Context.MODE_PRIVATE) }
    var lastId by remember { mutableLongStateOf(prefs.getLong("lastVideoId", -1L)) }
    var modeToast by remember { mutableStateOf("") }
    LaunchedEffect(modeToast) { if (modeToast.isNotEmpty()) { delay(1200); modeToast = "" } }
    fun setFill(v: Boolean) {
        if (s.fill != v) {
            s.fill = v
            modeToast = if (v) "Fill" else "Fit"
        }
    }
    var captionRect by remember { mutableStateOf(Rect.Zero) }
    var popupRect by remember { mutableStateOf(Rect.Zero) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var wordAnchor by remember { mutableStateOf(Offset.Zero) }
    var pendingRows by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    val cache = remember { HashMap<String, String>() }
    val attached = remember { booleanArrayOf(false) }
    val hasPlayed = remember { booleanArrayOf(false) }

    // Track audio (muncul di panel Setting bila ada 2 atau lebih)
    var audioList by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var curAudio by remember { mutableIntStateOf(-1) }
    val audioDone = remember { booleanArrayOf(false) }
    fun readAudio() {
        try {
            audioList = player.audioTracks?.filter { it.id >= 0 }?.map { it.id to it.name } ?: emptyList()
            curAudio = player.audioTrack
        } catch (_: Exception) {}
    }
    LaunchedEffect(panelOpen) { if (panelOpen) readAudio() }

    // Subtitle bawaan video (MKV/WebM): track teks yang ditemukan + track terpilih
    val scope = rememberCoroutineScope()
    var embTracks by remember { mutableStateOf<List<SubTrack>>(emptyList()) }
    var embSel by remember { mutableLongStateOf(-1L) }
    var embBusy by remember { mutableStateOf(false) }
    val embGen = remember { java.util.concurrent.atomic.AtomicInteger(0) }

    // Simpan posisi nonton per video (lanjut dari situ saat dibuka lagi).
    fun savePos() {
        val v = current ?: return
        if (!hasPlayed[0]) return
        try {
            val t = player.time
            val len = player.length
            if (len > 0 && t >= 0) {
                val key = "pos:${v.path}"
                if (t < 5000 || t > len * 0.95) prefs.edit().remove(key).apply()
                else prefs.edit().putLong(key, t).apply()
            }
        } catch (_: Exception) {}
    }
    fun setBrightness(v: Float) {
        val lp = activity.window.attributes
        lp.screenBrightness = v
        activity.window.attributes = lp
    }

    // ---------- Izin & daftar video ----------
    val reqPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        askedPerm = true
        hasPerm = granted
        fileAccess = Library.hasFileAccess(ctx)
    }
    LaunchedEffect(Unit) { if (!hasPerm && !externalMode) reqPerm.launch(Library.videoPerm()) }
    LaunchedEffect(hasPerm, refreshKey) {
        if (hasPerm) {
            loading = true
            folders = withContext(Dispatchers.IO) { Library.scan(ctx) }
            loading = false
        }
    }

    // Filter durasi: video yang lebih pendek dari batas (bawaan 30 menit) tidak ditampilkan,
    // folder yang tidak punya video tersisa ikut disembunyikan.
    val shown = remember(folders, s.minMinutes) {
        val minMs = s.minMinutes * 60_000L
        folders.mapNotNull { f ->
            val vids = f.videos.filter { it.durationMs >= minMs }
            if (vids.isEmpty()) null else f.copy(videos = vids)
        }
    }

    // Subtitle bawaan MKV dimatikan; hanya SRT eksternal yang dipakai.
    DisposableEffect(player) {
        player.setEventListener { ev ->
            if (ev.type == MediaPlayer.Event.Playing) player.setSpuTrack(-1)
        }
        onDispose { player.setEventListener(null) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            if (!seeking) { posMs = max(0L, player.time); lenMs = max(0L, player.length) }
            playing = player.isPlaying
            if (playing) hasPlayed[0] = true
            // Setelah video jalan: pasang lagi track audio yang terakhir dipilih untuk video ini.
            if (playing && !audioDone[0]) {
                val tr: List<Int> = try {
                    player.audioTracks?.filter { it.id >= 0 }?.map { it.id } ?: emptyList()
                } catch (_: Exception) { emptyList() }
                if (tr.isNotEmpty()) {
                    audioDone[0] = true
                    val v = current
                    val saved = if (v != null) prefs.getInt("audio:${v.path}", -1) else -1
                    if (saved >= 0 && saved in tr) player.setAudioTrack(saved)
                }
            }
            delay(200)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            if (player.isPlaying) savePos()
        }
    }

    LaunchedEffect(s.fill, inPlayer) {
        delay(250)
        player.setVideoScale(if (s.fill && inPlayer) MediaPlayer.ScaleType.SURFACE_FIT_SCREEN else MediaPlayer.ScaleType.SURFACE_BEST_FIT)
    }

    // Sinkronisasi subtitle SRT dengan posisi video (dibekukan selama popup terbuka).
    LaunchedEffect(cues) {
        while (true) {
            if (cues.isNotEmpty() && !popupOpen) {
                val t = player.time / 1000.0
                val idx = cues.indexOfFirst { t >= it.start && t <= it.end }
                if (idx != curIdx) {
                    curIdx = idx
                    caption = if (idx >= 0) cues[idx].text else ""
                    selRange = null
                }
            }
            delay(80)
        }
    }

    // Player = landscape penuh tanpa system bar. Di luar player = orientasi bebas.
    LaunchedEffect(inPlayer) {
        val w = activity.window
        val c = WindowCompat.getInsetsController(w, w.decorView)
        if (inPlayer) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
            if (brightness >= 0f) setBrightness(brightness)   // kecerahan terakhir berlaku untuk video baru
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            c.show(WindowInsetsCompat.Type.systemBars())
        }
        showControls = false
    }

    // Tombol Home / pindah app / layar dikunci: video otomatis pause. Kembali ke app: cek ulang izin.
    DisposableEffect(activity) {
        val firstResume = booleanArrayOf(true)
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                savePos()
                try { if (player.isPlaying) player.pause() } catch (_: Exception) {}
            } else if (event == Lifecycle.Event.ON_RESUME) {
                hasPerm = Library.hasVideoPerm(ctx)
                fileAccess = Library.hasFileAccess(ctx)
                if (firstResume[0]) firstResume[0] = false else refreshKey++
            }
        }
        activity.lifecycle.addObserver(obs)
        onDispose { activity.lifecycle.removeObserver(obs) }
    }

    fun openMedia(uri: Uri, startMs: Long, autoPlay: Boolean) {
        try {
            pfdRef[0]?.close(); pfdRef[0] = null
            val media = if (uri.isRemote()) {
                Media(libVLC, uri).also { it.addOption(":network-caching=3000") }
            } else {
                val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")!!
                pfdRef[0] = pfd
                Media(libVLC, pfd.fileDescriptor)
            }
            media.setHWDecoderEnabled(!s.softwareDecode, false)
            if (startMs > 0) media.addOption(":start-time=${startMs / 1000.0}")
            player.media = media
            media.release()
            if (autoPlay) player.play()
            curIdx = -1
        } catch (e: Exception) {
            Toast.makeText(ctx, "Video gagal dibuka.", Toast.LENGTH_LONG).show()
        }
    }

    fun playVideo(v: VideoItem) {
        videoName = v.name
        if (v.id >= 0) {
            lastId = v.id
            prefs.edit().putLong("lastVideoId", v.id).apply()
        }
        cues = emptyList(); caption = ""; curIdx = -1; selRange = null; popupOpen = false
        hasPlayed[0] = false
        audioDone[0] = false; audioList = emptyList(); curAudio = -1
        embGen.incrementAndGet(); embTracks = emptyList(); embSel = -1L; embBusy = false
        onlineDialog = false
        panelOpen = false
        current = v
    }

    fun closePlayer() {
        val endPos = try { max(0L, player.time) } catch (_: Exception) { 0L }
        val endLen = try { max(0L, player.length) } catch (_: Exception) { 0L }
        savePos()
        try { player.stop() } catch (_: Exception) {}
        popupOpen = false; selRange = null; subDialog = false; onlineDialog = false; panelOpen = false
        embGen.incrementAndGet(); embBusy = false
        setBrightness(-1f)      // di luar player ikut kecerahan sistem; nilai terakhir tetap diingat
        posTick++
        cues = emptyList(); caption = ""; curIdx = -1
        playing = false; posMs = 0L; lenMs = 0L
        current = null
        if (externalMode) {
            // Hasil untuk app pemanggil (format MX Player + VLC), lalu kembali ke app itu (Stremio).
            activity.setResult(
                Activity.RESULT_OK,
                Intent().putExtra("position", endPos.toInt()).putExtra("duration", endLen.toInt())
                    .putExtra("extra_position", endPos).putExtra("extra_duration", endLen)
                    .putExtra("end_by", "user")
            )
            activity.finish()
        }
    }

    /** Pasang subtitle. path = lokasi file (diingat untuk video ini). Mengembalikan false bila tidak valid. */
    fun applySrt(txt: String, path: String?): Boolean {
        val parsed = parseSrt(txt)
        if (parsed.isEmpty()) {
            Toast.makeText(ctx, "Subtitle kosong atau formatnya tidak dikenali.", Toast.LENGTH_LONG).show()
            return false
        }
        cues = parsed; curIdx = -1; caption = ""
        if (path != null) current?.let { prefs.edit().putString("sub:${it.path}", path).apply() }
        Toast.makeText(ctx, "Subtitle dimuat: ${parsed.size} baris", Toast.LENGTH_SHORT).show()
        subDialog = false
        onlineDialog = false
        player.play()
        return true
    }

    /** Baca subtitle teks bawaan satu track secara bertahap (muncul sambil file dipindai di latar). */
    fun startEmbedded(v: VideoItem, trackNo: Long) {
        val gen = embGen.incrementAndGet()
        embSel = trackNo
        cues = emptyList(); caption = ""; curIdx = -1
        embBusy = true
        scope.launch(Dispatchers.IO) {
            try {
                val remote = v.uri.isRemote()
                val pfd0 = if (remote) null else ctx.contentResolver.openFileDescriptor(v.uri, "r")
                try {
                    val src: RandomSource = if (remote) HttpSource(v.uri.toString())
                        else FileSource(java.io.FileInputStream(pfd0!!.fileDescriptor).channel)
                    val p = MkvParser(src, false, { }, { embGen.get() == gen })
                    p.onlyTrack = trackNo
                    var last = 0L
                    p.onCluster = {
                        val now = System.currentTimeMillis()
                        if (now - last > 1500) {
                            last = now
                            val t = p.trackFor(trackNo)
                            if (t != null && embGen.get() == gen) {
                                val list = parseSrt(SrtWriter.build(t))
                                if (list.isNotEmpty()) cues = list
                            }
                        }
                        // Stream: jangan memindai jauh melewati posisi nonton (hemat data/torrent), maju lagi saat video berjalan.
                        if (remote) {
                            while (embGen.get() == gen && p.lastClusterMs > max(0L, player.time) + 15 * 60_000L) {
                                try { Thread.sleep(1500) } catch (_: InterruptedException) { break }
                            }
                        }
                    }
                    p.parse()
                    val t = p.trackFor(trackNo)
                    if (t != null && embGen.get() == gen) {
                        val list = parseSrt(SrtWriter.build(t))
                        if (list.isNotEmpty()) cues = list
                    }
                } finally { try { pfd0?.close() } catch (_: Exception) {} }
            } catch (_: Throwable) {}
            if (embGen.get() == gen) embBusy = false
        }
    }

    /** Muat subtitle untuk video: sumber "bawaan video" atau "subtitle luar" sesuai pengaturan. */
    suspend fun loadSubsFor(v: VideoItem) {
        // Subtitle kiriman app pemanggil (mis. Stremio) dipakai lebih dulu.
        if (extSubs.isNotEmpty()) {
            val list = extSubs
            extSubs = emptyList()
            for (u in list) {
                val bytes = withContext(Dispatchers.IO) { External.readBytes(ctx, u) }
                if (bytes != null && bytes.isNotEmpty() && parseSrt(decodeSubtitle(bytes)).isNotEmpty()) {
                    applySrt(decodeSubtitle(bytes), null)
                    return
                }
            }
        }
        if (s.useEmbedded) {
            // Stream (Stremio) tidak punya ekstensi di URL, jadi tetap dicoba; parser yang menentukan.
            if (v.uri.isRemote() || SubProbe.isMkv(v.name)) {
                val all: List<SubTrack> = withContext(Dispatchers.IO) {
                    try {
                        if (v.uri.isRemote()) {
                            MkvParser(HttpSource(v.uri.toString()), false, { }, { true }).probe()
                        } else {
                            ctx.contentResolver.openFileDescriptor(v.uri, "r")?.use { pfd ->
                                MkvParser(java.io.FileInputStream(pfd.fileDescriptor).channel, false, { }, { true }).probe()
                            } ?: emptyList()
                        }
                    } catch (_: Throwable) { emptyList() }
                }
                val texts = all.filter { it.isText }
                embTracks = texts
                if (texts.isNotEmpty()) {
                    val savedNo = prefs.getLong("emb:${v.path}", -1L)
                    val pick = texts.firstOrNull { it.number == savedNo } ?: texts.firstOrNull { it.isEnglish } ?: texts.first()
                    startEmbedded(v, pick.number)
                    player.play()
                    return
                }
                Toast.makeText(
                    ctx,
                    if (all.isEmpty()) "Video ini tidak punya subtitle bawaan. Memakai subtitle luar."
                    else "Subtitle bawaan berupa gambar atau format tidak didukung (${all.joinToString { it.codecLabel }}). Memakai subtitle luar.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(ctx, "Subtitle bawaan hanya untuk MKV/WebM. Memakai subtitle luar.", Toast.LENGTH_LONG).show()
            }
        }
        val saved = prefs.getString("sub:${v.path}", null)
        val auto = withContext(Dispatchers.IO) { findAutoSub(saved, v) }
        val ok = auto != null && applySrt(decodeSubtitle(auto.second), auto.first)
        if (!ok) subDialog = true
    }

    // Video dipilih -> player muncul. Lanjut dari posisi terakhir, lalu subtitle dimuat sesuai sumber pilihan.
    LaunchedEffect(current) {
        val v = current
        if (v != null) {
            while (!attached[0]) delay(16)
            val start = if (extStartMs > 0) extStartMs.also { extStartMs = 0L } else prefs.getLong("pos:${v.path}", 0L)
            openMedia(v.uri, if (start > 3000) start - 3000 else 0L, false)
            if (start > 3000) Toast.makeText(ctx, "Lanjut dari ${fmtTime(start)}", Toast.LENGTH_SHORT).show()
            loadSubsFor(v)
        }
    }

    // App lain (Stremio) memutar video baru saat KataKlik sudah terbuka.
    LaunchedEffect(activity.newIntentState) {
        val i = activity.newIntentState ?: return@LaunchedEffect
        activity.newIntentState = null
        val e = External.parse(ctx, i) ?: return@LaunchedEffect
        if (current?.uri == e.item.uri) return@LaunchedEffect
        externalMode = true
        extSubs = e.subs
        extStartMs = e.startMs
        savePos()
        playVideo(e.item)
    }

    /** Ganti sumber subtitle (luar / bawaan video) dari panel Setting. */
    fun switchSource(emb: Boolean) {
        val v = current ?: return
        s.useEmbedded = emb
        embGen.incrementAndGet(); embBusy = false; embTracks = emptyList(); embSel = -1L
        cues = emptyList(); caption = ""; curIdx = -1
        if (!emb) panelOpen = false
        scope.launch { loadSubsFor(v) }
    }

    // Simpan subtitle yang diunduh/dipilih manual ke file lalu pasang.
    fun storeSubtitle(v: VideoItem, bytes: ByteArray, online: Boolean) {
        val base = v.name.substringBeforeLast('.')
        var saved: File? = null
        if (online) {
            val dir = File(v.path).parentFile
            if (dir != null) {
                var target = File(dir, "$base.srt")
                if (target.exists()) target = File(dir, "$base.en.srt")
                try { target.writeBytes(bytes); saved = target } catch (_: Exception) {}
            }
        }
        if (saved == null) {
            try {
                val d = File(ctx.filesDir, "subs").apply { mkdirs() }
                val f = File(d, "${v.path.hashCode()}.srt")
                f.writeBytes(bytes); saved = f
            } catch (_: Exception) {}
        }
        if (applySrt(decodeSubtitle(bytes), saved?.absolutePath) && online && saved != null) {
            Toast.makeText(ctx, "Tersimpan: ${saved.name}", Toast.LENGTH_SHORT).show()
            refreshKey++
        }
    }

    val pickSrt = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                current?.let { storeSubtitle(it, bytes, false) }
            } catch (_: Exception) { Toast.makeText(ctx, "Subtitle gagal dibaca.", Toast.LENGTH_LONG).show() }
        }
    }
    val createXlsx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(Xlsx.build(pendingRows)) }
                Toast.makeText(ctx, "Excel tersimpan", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) { Toast.makeText(ctx, "Gagal membuat file Excel", Toast.LENGTH_LONG).show() }
        }
    }

    // Ketuk kata -> terjemahan offline Google ML Kit (Inggris -> Indonesia).
    fun translate(word: String, range: IntRange) {
        val key = word.lowercase().replace('’', '\'').replace(Regex("^[^a-z]+|[^a-z']+$"), "")
        if (key.isEmpty()) return
        player.pause()                       // ketuk kata: selalu pause
        popupWord = word
        selRange = range
        popupOpen = true
        val hit = cache[key]
        if (hit != null) {
            meaning = hit
            history.save(word, hit)
            return
        }
        meaning = "…"
        MlKit.translate(key) { res, err ->
            val m = res?.trim().orEmpty()
            if (m.isNotEmpty()) { cache[key] = m; history.save(word, m) }
            if (popupWord == word) meaning = if (m.isNotEmpty()) m else (err ?: "null")
        }
    }

    fun closePopup() {
        if (!popupOpen) return
        popupOpen = false
        selRange = null
        player.play()                        // ketuk di luar: lanjutkan video
    }

    fun openSubDialog() {
        player.pause()
        panelOpen = false
        popupOpen = false; selRange = null
        subDialog = true
    }

    fun skipSubtitle() {
        subDialog = false
        player.play()
    }

    fun previousSubtitle() {
        if (cues.isEmpty()) { player.setTime(max(0L, player.time - 5000)); player.play(); return }
        val t = player.time / 1000.0
        var cur = cues.indexOfFirst { t >= it.start && t <= it.end }
        if (cur < 0) { cur = 0; for (i in cues.indices) { if (cues[i].start < t) cur = i else break } }
        player.setTime((cues[max(0, cur - 1)].start * 1000).toLong())
        curIdx = -1
        player.play()
    }

    fun setDecode(software: Boolean) {
        if (s.softwareDecode != software) {
            s.softwareDecode = software
            modeToast = if (software) "Dekode software" else "Dekode otomatis"
            audioDone[0] = false
            current?.let { openMedia(it.uri, player.time, true) }
        }
    }

    // ---------- Tombol Back ----------
    // Di player: hanya menutup player. Di Home: tanya "Tutup aplikasi?".
    BackHandler(true) {
        when {
            confirmExit -> confirmExit = false
            confirmClear -> confirmClear = false
            inPlayer -> if (panelOpen) panelOpen = false
                else if (onlineDialog) onlineDialog = false
                else if (subDialog) skipSubtitle()
                else if (popupOpen) closePopup()
                else closePlayer()
            showSettings -> showSettings = false
            showVocab -> showVocab = false
            openFolderPath != null -> openFolderPath = null
            else -> confirmExit = true
        }
    }

    @Composable
    fun Video(modifier: Modifier) {
        DisposableEffect(Unit) {
            onDispose { attached[0] = false; try { player.detachViews() } catch (_: Exception) {} }
        }
        AndroidView(
            factory = { c -> VLCVideoLayout(c).also { player.attachViews(it, null, false, true); attached[0] = true } },
            modifier = modifier
        )
    }

    @Composable
    fun Controls(modifier: Modifier) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                if (suppressTap) suppressTap = false
                else { if (player.isPlaying) player.pause() else player.play() }
            }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(if (playing) "Jeda" else "Putar", fontSize = 14.sp, color = Color.White) }
            Text(fmtTime(posMs), color = Color.White, fontSize = 12.sp)
            Slider(
                value = if (lenMs > 0) (posMs.toFloat() / lenMs).coerceIn(0f, 1f) else 0f,
                onValueChange = { seeking = true; posMs = (it * lenMs).toLong() },
                onValueChangeFinished = { player.setTime(posMs); seeking = false },
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
            )
            Text(fmtTime(lenMs), color = Color.White, fontSize = 12.sp)
        }
    }

    @Composable
    fun CaptionView(modifier: Modifier, size: TextUnit) {
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        val annotated = remember(caption, selRange) {
            buildAnnotatedString {
                append(caption)
                selRange?.let { if (it.last < caption.length) addStyle(SpanStyle(color = Accent), it.first, it.last + 1) }
            }
        }
        val outline = s.capOutline
        Box(modifier, contentAlignment = Alignment.Center) {
            Box(
                Modifier.clip(RoundedCornerShape(6.dp))
                    .background(if (s.capBg) Color.Black.copy(alpha = s.capBgAlpha) else Color.Transparent)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                if (outline > 0) {
                    // Lapisan bawah: garis tepi hitam (tebal diatur di Setting)
                    Text(
                        caption, fontSize = size, lineHeight = size * 1.3f, textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(
                            color = Color.Black,
                            drawStyle = Stroke(width = outline * 2f * 2.5f, join = StrokeJoin.Round)
                        )
                    )
                }
                Text(
                    annotated, color = Color.White, fontSize = size, lineHeight = size * 1.3f, textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    style = if (outline > 0) TextStyle() else TextStyle(shadow = Shadow(Color.Black, Offset(2f, 2f), 8f)),
                    onTextLayout = { layout = it },
                    modifier = Modifier
                        .onGloballyPositioned { captionRect = it.boundsInWindow() }
                        .pointerInput(caption) {
                            detectTapGestures { pos ->
                                val l = layout ?: return@detectTapGestures
                                val off = l.getOffsetForPosition(pos)
                                val m = WORD.findAll(caption).firstOrNull { off in it.range || off == it.range.last + 1 } ?: return@detectTapGestures
                                val a = l.getBoundingBox(m.range.first)
                                val z = l.getBoundingBox(m.range.last)
                                val cx = if (a.top == z.top) (a.left + z.right) / 2f else a.center.x
                                wordAnchor = Offset(captionRect.left + cx, captionRect.top + a.top)
                                translate(m.value, m.range)
                            }
                        }
                )
            }
        }
    }

    @Composable
    fun Popup() {
        var psize by remember { mutableStateOf(IntSize.Zero) }
        val density = LocalDensity.current
        val margin = with(density) { 8.dp.toPx() }
        val gap = with(density) { 8.dp.toPx() }
        val ax = wordAnchor.x - rootOrigin.x
        val x = (ax - psize.width / 2f).coerceIn(margin, max(margin, rootSize.width - psize.width - margin))
        val y = max(margin, wordAnchor.y - rootOrigin.y - psize.height - gap)
        val arrowStart = with(density) { (ax - x - 9.dp.toPx()).coerceIn(10.dp.toPx(), max(10.dp.toPx(), psize.width - 28.dp.toPx())).toDp() }
        Column(
            Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .alpha(if (psize == IntSize.Zero) 0f else 1f)
                .onSizeChanged { psize = it }
                .onGloballyPositioned { popupRect = it.boundsInWindow() }
                .widthIn(max = 340.dp)
                .pointerInput(Unit) { detectTapGestures { player.pause() } }
        ) {
            Column(
                Modifier.clip(RoundedCornerShape(14.dp)).background(BubbleBg).padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Pesan panjang (mis. model belum diunduh) memakai huruf lebih kecil
                Text(meaning, color = Color.White, fontSize = if (meaning.length > 40) 14.sp else 22.sp, textAlign = TextAlign.Center)
            }
            Canvas(Modifier.padding(start = arrowStart).size(width = 18.dp, height = 9.dp)) {
                drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close() }, BubbleBg)
            }
        }
    }

    // ======================= UI =======================
    val openFolder = shown.firstOrNull { it.path == openFolderPath }

    Box(Modifier.fillMaxSize().background(Bg)) {
        when {
            inPlayer -> Box(
                Modifier.fillMaxSize().background(Color.Black)
                    .onGloballyPositioned { rootOrigin = it.positionInWindow() }
                    .onSizeChanged { rootSize = it }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.any { it.changedToDown() }) {
                                    if (popupOpen) {
                                        val p = e.changes.first().position + rootOrigin
                                        if (!captionRect.contains(p) && !popupRect.contains(p)) { closePopup(); suppressTap = true }
                                    } else suppressTap = false
                                }
                            }
                        }
                    }
            ) {
                Video(Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = {
                                        if (suppressTap) suppressTap = false
                                        else if (!popupOpen) { if (player.isPlaying) player.pause() else player.play() }
                                    },
                                    onDoubleTap = { previousSubtitle() }
                                )
                            }
                            .pointerInput(Unit) {
                                // Geser vertikal di 20% sisi kiri layar = kecerahan
                                var active = false
                                detectVerticalDragGestures(
                                    onDragStart = { pos ->
                                        active = pos.x < size.width * 0.2f
                                        if (active && brightness < 0f) {
                                            val cur = activity.window.attributes.screenBrightness
                                            brightness = if (cur >= 0f) cur else try {
                                                Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
                                            } catch (_: Exception) { 0.5f }
                                        }
                                    },
                                    onDragEnd = { active = false; s.brightness = brightness },
                                    onDragCancel = { active = false; s.brightness = brightness },
                                    onVerticalDrag = { change, dy ->
                                        if (active) {
                                            change.consume()
                                            brightness = (brightness - dy / size.height).coerceIn(0.02f, 1f)
                                            setBrightness(brightness)
                                            modeToast = "Kecerahan ${(brightness * 100).roundToInt()}%"
                                        }
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    var total = 1f
                                    do {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.size > 1) {
                                            total *= ev.calculateZoom()
                                            if (total > 1.18f) setFill(true) else if (total < 0.82f) setFill(false)
                                        }
                                    } while (ev.changes.any { it.pressed })
                                }
                            }
                    )
                    if (showControls) {
                        Row(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Controls(Modifier.weight(1f))
                            Box(
                                Modifier.padding(start = 6.dp).size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x33FFFFFF))
                                    .clickable { setDecode(!s.softwareDecode) },
                                contentAlignment = Alignment.Center
                            ) { Text(if (s.softwareDecode) "SW" else "HW", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                            Box(
                                Modifier.padding(start = 6.dp).size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x33FFFFFF))
                                    .clickable { setFill(!s.fill) },
                                contentAlignment = Alignment.Center
                            ) { FitFillIcon(s.fill, Color.White) }
                        }
                    }
                    if (modeToast.isNotEmpty()) {
                        Text(
                            modeToast, color = Color.White, fontSize = 15.sp,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp)
                                .clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    if (caption.isNotEmpty()) {
                        CaptionView(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = (s.capBottom + (if (showControls) 56 else 0)).dp).fillMaxWidth(0.94f),
                            s.capSize.sp
                        )
                    }
                    Row(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (s.showTools) {
                            // Satu tombol "Setting": buka subtitle, posisi, ukuran, track audio, dekode, layar
                            Row(
                                Modifier.height(36.dp).clip(RoundedCornerShape(18.dp))
                                    .clickable { panelOpen = true; showControls = false }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GearIcon(Color(0xB3FFFFFF))
                                Spacer(Modifier.width(5.dp))
                                Text("Setting", color = Color(0xB3FFFFFF), fontSize = 13.sp)
                            }
                            TextButton(onClick = { showControls = !showControls }, modifier = Modifier.size(36.dp), contentPadding = PaddingValues(0.dp)) {
                                Text(if (showControls) "-" else "+", color = Color(0xB3FFFFFF), fontSize = 16.sp)
                            }
                        }
                        // Titik dua: hanya tampil/sembunyikan tombol di sebelah kirinya
                        Box(
                            Modifier.size(40.dp).clickable { s.showTools = !s.showTools; if (!s.showTools) showControls = false },
                            contentAlignment = Alignment.Center
                        ) { ColonIcon(Color(0xB3FFFFFF)) }
                    }

                    // Overlay Setting dari samping (transparan, ala MX Player). Ketuk di luar panel = tutup.
                    if (panelOpen) {
                        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { panelOpen = false } })
                    }
                    AnimatedVisibility(
                        visible = panelOpen,
                        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
                            PlayerSettingsPanel(
                                s = s,
                                audioTracks = audioList,
                                curAudio = curAudio,
                                onPickAudio = { id ->
                                    player.setAudioTrack(id)
                                    curAudio = id
                                    current?.let { prefs.edit().putInt("audio:${it.path}", id).apply() }
                                },
                                onOpenSub = { openSubDialog() },
                                onSetDecode = { setDecode(it) },
                                onSetSource = { switchSource(it) },
                                embTracks = embTracks.map { t ->
                                    t.number to listOf(t.name, t.lang).filter { x -> x.isNotBlank() }.joinToString(" · ").ifEmpty { "Track ${t.number}" }
                                },
                                curEmb = embSel,
                                embBusy = embBusy,
                                onPickEmb = { no ->
                                    current?.let { v ->
                                        prefs.edit().putLong("emb:${v.path}", no).apply()
                                        startEmbedded(v, no)
                                    }
                                },
                                onClose = { panelOpen = false }
                            )
                        }
                    }
                }
                if (popupOpen) Popup()
            }

            showSettings -> SettingsScreen(s = s, onBack = { showSettings = false })

            showVocab -> VocabScreen(
                history = history,
                selected = selected,
                onBack = { showVocab = false },
                onExport = {
                    val rows = history.items.filter { it.word.lowercase() in selected }
                    if (rows.isEmpty()) Toast.makeText(ctx, "Centang minimal satu kata terlebih dahulu.", Toast.LENGTH_SHORT).show()
                    else {
                        pendingRows = rows
                        val base = if (videoName.isNotEmpty()) videoName.substringBeforeLast('.') else "KataKlik_Offline"
                        createXlsx.launch("$base.xlsx")
                    }
                },
                onClear = { if (history.items.isNotEmpty()) confirmClear = true }
            )

            openFolder != null -> FolderScreen(
                folder = openFolder,
                lastId = lastId,
                tick = posTick,
                grid = s.videoGrid,
                progressOf = { v ->
                    val p = prefs.getLong("pos:${v.path}", 0L)
                    if (p > 0 && v.durationMs > 0) (p.toFloat() / v.durationMs).coerceIn(0f, 1f) else 0f
                },
                onBack = { openFolderPath = null },
                onPlay = { playVideo(it) },
                onSub = { Toast.makeText(ctx, it.name, Toast.LENGTH_SHORT).show() },
                onExtract = { extractorOpen = true }
            )

            else -> HomeScreen(
                folders = shown,
                loading = loading,
                hasPerm = hasPerm,
                grid = s.folderGrid,
                onRequestPerm = {
                    if (askedPerm) Library.openAppSettings(ctx) else reqPerm.launch(Library.videoPerm())
                },
                onOpen = { openFolderPath = it.path },
                onVocab = { showVocab = true },
                onSettings = { showSettings = true },
                onRefresh = { refreshKey++ }
            )
        }
    }

    // Overlay manajemen Extract Subtitle (MKV) untuk folder yang sedang dibuka.
    val extFolder = openFolder
    if (extractorOpen && extFolder != null && !inPlayer) {
        ExtractorDialog(
            folder = extFolder,
            settings = s,
            fileAccess = fileAccess,
            onNeedAccess = {
                if (android.os.Build.VERSION.SDK_INT >= 30) Library.openAllFilesSettings(ctx)
                else reqPerm.launch(Library.videoPerm())
            },
            onClose = { extractorOpen = false },
            onFinished = { refreshKey++ }
        )
    }

    // Popup pencarian subtitle: tampil bila belum ada subtitle otomatis & saat tombol CC ditekan.
    val cur = current
    if (subDialog && cur != null && !onlineDialog) {
        SubtitleDialog(
            startDir = File(cur.path).parent ?: "/storage/emulated/0",
            videoBase = cur.name.substringBeforeLast('.'),
            fileAccess = fileAccess,
            onNeedAccess = {
                if (android.os.Build.VERSION.SDK_INT >= 30) Library.openAllFilesSettings(ctx)
                else reqPerm.launch(Library.videoPerm())
            },
            onPick = { path ->
                try { applySrt(decodeSubtitle(File(path).readBytes()), path) }
                catch (_: Exception) { Toast.makeText(ctx, "Subtitle gagal dibaca. Coba \"Pilih file…\".", Toast.LENGTH_LONG).show() }
            },
            onManual = { pickSrt.launch(arrayOf("*/*")) },
            onOnline = { onlineDialog = true },
            onSkip = { skipSubtitle() }
        )
    }
    if (onlineDialog && cur != null) {
        OnlineSubtitleDialog(
            video = cur,
            onBack = { onlineDialog = false },
            onDownloaded = { bytes -> storeSubtitle(cur, bytes, true) }
        )
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Tutup aplikasi?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    try { player.pause() } catch (_: Exception) {}
                    activity.finishAndRemoveTask()
                }) { Text("Ya") }
            },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Tidak") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Hapus semua riwayat kata?") },
            confirmButton = { TextButton(onClick = { history.clear(); selected.clear(); confirmClear = false }) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Batal") } }
        )
    }
}
