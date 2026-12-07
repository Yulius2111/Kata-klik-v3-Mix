# KataKlik v3
Pemutar video native (LibVLC, mendukung MKV) + terjemah subtitle klik-kata **offline** (Google ML Kit) + extractor subtitle MKV bawaan.

## Yang baru di v3
- **Terjemahan offline Google ML Kit** (Inggris ke Indonesia) menggantikan kamus Gidic. Kode diambil dari Kamus 3.
  Unduh / hapus model di **titik 3 > Pengaturan > Terjemahan offline** (hanya Wi-Fi bisa dipilih).
- **Tombol Setting** di player (sebelah tombol `+`): overlay transparan dari samping berisi Buka subtitle, Posisi subtitle (panah atas/bawah),
  Ukuran (A- / A+), **Track audio** (muncul bila video punya 2 audio atau lebih), Dekode, Fit/Fill.
- **Extract Subtitle (MKV)** bawaan: video MKV yang punya subtitle di dalam file diberi **bintik hijau** di thumbnail.
  Di dalam folder ada tombol **Extract Subtitle** di kanan atas, membuka overlay manajemen extractor.
- **Filter durasi**: video di bawah 30 menit (bawaan) tidak ditampilkan; folder kosong ikut disembunyikan. Atur di Pengaturan (0 = matikan).
- **Tampilan folder dan video**: Grid atau Mendatar (nama penuh, tidak terpotong). Atur di Pengaturan.
- **Tahan** folder atau video = nama lengkap muncul seperti toast kecil.
- **Semua pengaturan permanen**: ukuran dan posisi subtitle, Fit/Fill, dekode, kecerahan, tampilan, filter, pilihan track audio per video.

## Build otomatis (GitHub)
1. Pastikan file `.github/workflows/build.yml` sudah ada di repo (tambahkan manual sekali; workflow tidak bisa dipasang lewat ZIP).
2. Upload `KataKlik-v3.zip` ke root repo. Workflow mengekstrak ZIP, mengganti source lama, menghapus ZIP, lalu membuild.
3. APK ada di tab **Releases** (`KataKlik-v3.apk`) dan di Actions > Artifacts.

APK hanya arm64-v8a. Tanda tangan memakai kunci tetap `app/kataklik.keystore`, jadi build berikutnya bisa menimpa app tanpa uninstall.

## Catatan
- Extract Subtitle menulis `.srt` di folder video, jadi butuh izin **akses semua file**.
- Subtitle gambar (PGS/VobSub) tidak bisa diekstrak; hanya subtitle teks (SRT/ASS/SSA/WebVTT di dalam MKV/WebM).
- Pindai bintik hijau hanya untuk file `.mkv` dan `.webm`.
- Subtitle online: OpenSubtitles (English), isi API key lewat tombol **Akun** di popup Cari online.
