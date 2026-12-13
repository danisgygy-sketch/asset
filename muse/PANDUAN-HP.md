# Panduan Muse 1.0.0 di HP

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

## 5. Tombol lain di layar AI agent

| Tombol | Fungsi |
|---|---|
| **New token** | Memutus pairing lama dan menyalin perintah pair baru. Paste perintah itu di terminal. |
| **Update bridge** | Menyalin perintah `curl` untuk mengunduh bridge terbaru setelah Muse di-update. |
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
