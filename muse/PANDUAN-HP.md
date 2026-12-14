# Panduan Muse 1.0.8 di HP

Panduan ini berisi cara memasang Muse, lalu menghubungkannya ke AI agent (Claude Code) lewat MCP. Semuanya berjalan di satu HP.

```
Claude Code (Termux / proot Debian) → node ~/muse-bridge.mjs → 127.0.0.1:47615 + token → app Muse
```

Polanya sama seperti Godot MCP. Muse membuka "pintu" lokal di HP, lalu bridge kecil (`muse-bridge.mjs`) menyambungkan Claude Code ke pintu itu. Bridge sudah ikut di dalam APK, jadi tidak perlu clone repo atau `npm install`.

---

## 1. Pasang APK

1. Salin `muse-1.0.0-release.apk` ke HP, lalu buka dari file manager.
2. Kalau diminta, izinkan "Instal aplikasi tak dikenal" untuk file manager itu.
3. Kalau Android menolak karena "paket bertentangan", uninstall Muse versi lama dulu. Kunci tanda tangannya berbeda.
   - **Penting:** uninstall menghapus semua proyek. Sebelumnya, cadangkan dulu lewat Home → Back up (`.muse.zip`).

> APK ini ditandatangani dengan kunci debug, khusus untuk pemakaian pribadi. Cara membuat kunci rilis sendiri ada di `docs/release.md`.

## 2. Siapkan Claude Code

Pilih salah satu: Termux biasa atau proot Debian.

**Termux (dari F-Droid):**
```sh
pkg install nodejs
npm install -g @anthropic-ai/claude-code
claude          # login sekali
```

**proot Debian:**
```sh
apt update && apt install -y curl nodejs
node -v         # minimal v18
npm install -g @anthropic-ai/claude-code   # lewati kalau Claude Code sudah terpasang
claude          # login sekali
```

## 3. Hubungkan Muse (sekali saja)

1. Buka **Muse → AI agent**, lalu nyalakan **Muse AI**. Akan muncul notifikasi kecil selama Muse menunggu agent.
2. Tap **Copy setup command**, lalu paste di Termux / proot.
   Perintah ini mengunduh bridge dari Muse dan melakukan pairing. Node hanya dipasang kalau belum ada.
   Baris terakhir harus berbunyi:
   ```
   OK: connected to Muse on 127.0.0.1:47615 ...
   ```
3. Tap **Copy Claude Code command**, paste, lalu jalankan Claude:
   ```sh
   claude mcp add muse -- node ~/muse-bridge.mjs
   claude
   ```
4. Di dalam Claude, ketik `/mcp`. `muse` harus berstatus connected.

> Perintah setup berisi token rahasia. Jangan dibagikan atau di-screenshot. Siapa pun yang memegang token bisa mengedit proyekmu selama Muse AI menyala.

## 4. Pakai

Buka Muse dan Termux berdampingan (split screen), lalu minta sesuatu, misalnya:

- "buat poster konser 4:5 di Muse, judul NIGHT SHOW, latar gradien ungu"
- "buat proyek gambar 1:1 dan gambar bulan sabit di layer baru"
- "buat video 9:16 dari foto-foto di library, potong pas beat lagunya, kasih pulse di tiap beat"
- "render preview proyek tadi dan perbaiki kalau teksnya kepotong"

Setiap perubahan dari AI tercatat di **AI agent → Activity**:

- **Undo AI** membatalkan satu tugas terakhir AI sekaligus.
- **Read-only mode** membuat AI hanya bisa melihat proyek, tidak bisa mengubah.

## 4b. Menggambar ilustrasi dan manhwa (skill "Manhwa Development")

Muse membawa skill khusus untuk Claude Code. Isinya:
- **Gambar referensi**:
  - diagram cahaya dan bentuk, gaya cel vs soft, pipeline pewarnaan, proporsi kepala dan tubuh, line weight, rambut, warna bayangan, tata panel webtoon;
  - 10 plat anatomi Bridgman (public domain, 1920).
- **Panduan teks**, ditambah daftar video YouTube dan artikel per topik.
- **Resep tool Muse** langkah demi langkah.

Pasang sekali, di tempat Claude Code berjalan (misalnya di proot Debian):
1. Nyalakan AI agent di Muse.
2. Tap **Drawing skill** di layar AI agent untuk menyalin perintahnya, lalu paste di terminal:
   ```
   mkdir -p ~/.claude/skills && curl -fsS http://127.0.0.1:47615/manhwa-development.tgz | tar xz -C ~/.claude/skills
   ```
3. Jalankan ulang `claude`. Skill terpakai otomatis saat kamu minta gambar, misalnya:
   - "gambar fan art karakter cewek rambut ungu gaya manhwa, cahaya dari kiri atas, shading soft"
   - "buat model sheet karakter ini: depan, 3/4, samping, ekspresi"
   - "buat episode webtoon 1600×12000 dengan 8 panel"

Alat menggambar yang dipakai AI (baru di 1.0.2):

| Tool / opsi | Fungsi |
|---|---|
| `smooth`, `autoWeight` (stroke & lasso) | Beberapa titik jadi kurva mulus; garis meruncing di ujung seperti tinta |
| `projects_batch` | Puluhan stroke/fill sekaligus dalam satu panggilan, satu kali undo |
| `returnPreview` (semua tool pengubah) | Gambar hasil langsung dikirim balik |
| `projects_render_preview` `region` + `grid` | Zoom ke bagian tertentu, ada grid koordinat |
| `drawing_inspect` | Warna persis di suatu titik, dan kotak batas isi layer |
| `drawing_create_shape` `fill` | Bentuk terisi (pupil, iris, highlight) |
| `drawing_auto_flat` | Warna dasar otomatis untuk setiap area tertutup lineart (seperti colorize di CSP) |
| `drawing_shade` | Bayangan/rim light yang mengikuti bentuk, dari arah cahaya |
| `drawing_construct` | Kerangka badan berpose / kepala menoleh, otomatis pas di kanvas, dan memberi nama titik-titiknya (`chin`, `eye_left`, `knee_right`, …) |
| `drawing_draw_stroke` + `pen` | AI menggambar goresan demi goresan seperti tangan manusia, tanpa koordinat: mulai dari titik bernama, lalu "ke bawah 0.3 kepala, melengkung ke kiri, menuju dagu" (`dir`, `turn`, `len`, `bend`, `to`, `pressure`); goresan berikutnya bisa lanjut dari `"pen"` |
| `drawing_construct` + `lineOfAction` | **Line of action dan proporsi dulu.** AI menggores kurva gerak (C/S) dengan pena; manekin (tulang belakang, panggul, kaki, kemiringan kepala) mengikuti kurva itu. `build` pria/wanita mengatur lebar bahu dan pinggul; `shoulderTilt`/`hipTilt` memiringkan bahu dan pinggul berlawanan arah (contrapposto); hasilnya melaporkan proporsi dalam satuan kepala |
| Manekin bentuk 3D (1.0.6) | Konstruksi sekarang dari bentuk, bukan stik: kepala bola + bidang rahang + leher tebal, dada dan panggul **kotak** yang bisa diputar terpisah (`chestTurn`/`hipTurn`), lengan dan kaki **tabung** dengan cross-contour, kaki wedge, dan kedua kaki selalu di satu garis tanah |
| Tangan, satuan kepala, contoh lengkap (1.0.7) | Konstruksi tangan: telapak, buku jari, jari beda panjang, jempol (`knuckles_left`, `fingertips_right`, `thumb_left`). Geser titik dalam satuan kepala (`waist@-0.4h,0`) supaya cocok di ukuran apa pun. Skill membawa contoh gambar cewek lengkap (`examples/anime-woman-standing.jsonl`), daftar kesalahan yang kita temukan, catatan anatomi cewek dari referensi, materi Anime Illustration Master Guide, dan pelajaran video line of action |
| Tidak macet saat AI menggambar (1.0.8) | Gambar kanvas dibuat di thread sendiri, jadi layar tetap bisa digerakkan. Goresanmu langsung tampil lalu masuk antrean dan tersimpan begitu proyek bebas. Perintah ke proyek berbeda jalan bersamaan; perintah ke proyek yang sama bergantian. Tombol lain yang menunggu lebih dari sesaat menampilkan "Busy" alih-alih membekukan aplikasi |
| `drawing_measure` | Mengukur jarak dua titik dalam piksel dan satuan kepala, serta sudutnya, seperti seniman mengukur dengan pensil |
| `drawing_landmarks` | Memberi nama titik sendiri. Semua titik bisa ditulis sebagai nama: `"chin"`, `"eye_left~eye_right"` (tengah), `"chin@0,20"` (geser), `"40%,30%"`, jadi AI tidak perlu menebak koordinat |
| `projects_watch` | AI "melihat terus": setiap perubahan otomatis mengembalikan gambar hasilnya |
| `drawing_selection` + `dx`/`dy` | Geser/ubah ukuran bagian, misalnya mata digeser 5 px |

Perbaikan: layer multiply yang di-clip sekarang benar-benar menggelapkan (dulu tampil seperti normal). `projects_get_state` sekarang juga menampilkan blend, clip, alphaLock, dan properti layer lainnya.

## 5. Tombol lain di layar AI agent

| Tombol | Fungsi |
|---|---|
| **New token** | Memutus pairing lama dan menyalin perintah pair baru. Paste perintah itu di terminal. |
| **Update bridge** | Menyalin perintah `curl` untuk mengunduh bridge terbaru setelah Muse di-update. |
| **Drawing skill** | Menyalin perintah pasang skill Manhwa Development (lihat bagian 4b). |
| **Other apps (JSON)** | Menyalin konfigurasi untuk klien MCP lain (misalnya Gemini CLI). Kalau pakai proot, ganti path-nya jadi `/root/muse-bridge.mjs`. |

Daftar tool selalu diambil dari app, jadi tool baru di versi Muse berikutnya langsung muncul tanpa perlu mengganti bridge.

## 6. Kalau ada masalah

| Gejala | Solusi |
|---|---|
| `curl: (7) Failed to connect` | Muse AI mati, atau Android menutup Muse. Buka Muse dan nyalakan lagi. Matikan juga penghemat baterai untuk Muse. |
| `Pairing token rejected` | Tap **New token**, lalu paste perintahnya. |
| `pkg: not found` | Kamu di proot dan Node belum terpasang. Jalankan `apt install -y nodejs curl`, lalu paste perintah setup lagi. |
| Di Claude hanya ada tool `muse_status` | Muse belum terbuka waktu `claude` dijalankan. Buka Muse, lalu minta Claude memanggil `muse_status`. |
| Cek koneksi kapan saja | `node ~/muse-bridge.mjs doctor` |
| AI mengubah sesuatu yang tidak diinginkan | **Undo AI**, atau nyalakan **Read-only mode**. |

Muse hanya menerima koneksi dari HP itu sendiri (`127.0.0.1`). AI di laptop belum bisa terhubung.

## Yang belum diuji di HP sungguhan

Bagian berikut baru lolos tes otomatis, belum dicoba di perangkat:

- import dan ekspor video MP4 (zoom/flash kamera, caption, 4K);
- PDF;
- simpan ke folder Download;
- deteksi beat pada lagu nyata;
- rasa sentuhan dan stylus.

Kalau ada yang rusak, catat langkahnya dan pesan error-nya (tanpa token), lalu laporkan.
