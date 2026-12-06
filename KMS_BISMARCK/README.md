# KMS BISMARCK — Replika Historis untuk Minecraft Bedrock

Kapal tempur Bismarck (konfigurasi 24 Mei 1941) **skala 1:1: 251 blok panjang × 36 blok lebar**, lunas sampai puncak tiang 58 blok.
Garis lambung, posisi turret, dek, dan 22 seksi kedap air mengikuti data riset (lihat `documentation/RESEARCH_BISMARCK.md`).
Ada interior yang bisa dijelajahi, sistem redstone yang diverifikasi simulator, radar A-scope, dan meriam 38 cm yang bisa menembak lewat script. Penempatannya otomatis di laut, atau di darat dengan menggali kolam pelabuhan, memakai mesin yang
sama seperti "Regional Airport Peak v2".

![preview](documentation/preview_side.png)

## File siap pasang (`builds/`)
| File | Isi |
|---|---|
| `KMS_Bismarck.mcaddon` | add-on lengkap (berisi Behavior Pack) — **pakai ini** |
| `KMS_Bismarck_BP.mcpack` | Behavior Pack yang sama, terpisah |

Resource Pack tidak diperlukan karena kapal hanya memakai blok vanilla.

## Cara memasang
1. Buka `KMS_Bismarck.mcaddon` dengan Minecraft Bedrock **1.26.60+** (Android, Windows, iOS, konsol).
2. Buat atau edit dunia → **Behavior Packs** → aktifkan **KMS Bismarck 1941**.
3. Aktifkan **Cheats**. Tidak ada toggle eksperimen yang diperlukan.

## Cara memakai
Berdiri di **sudut barat-laut** lokasi. Kapal memanjang **251 blok ke timur (+X, haluan)** dan **36 blok ke selatan (+Z)**.

| Perintah | Fungsi |
|---|---|
| `/bismarck:survey` | memindai air/daratan dan menyarankan garis air (tidak mengubah apa pun) |
| `/bismarck:build_auto` | survei, lalu membangun di garis air yang terdeteksi (laut atau kolam pelabuhan) |
| `/bismarck:build` | membangun dengan garis air = blok di bawah kakimu |
| `/bismarck:remove` | menghapus kapal terdekat (≤ 200 blok) yang dibuat add-on ini; area kembali menjadi air |
| `/bismarck:fire` | salvo meriam 38 cm ke blok yang kamu lihat (ledakan, merusak blok) |
| `/bismarck:level [tinggi]` | salvo peratakan: semua blok di atas Y `tinggi` dihapus dalam radius 8 di sekitar tiap titik jatuh (default: garis air + 1) |
| `/function build_bismarck` | sama dengan `build_auto` (`build_bismarck_here` = sama dengan `build`) |

Progres tampil di action bar. Setelah selesai kamu dipindahkan ke geladak belakang.

**PENTING — merusak.** Area 263 × 48 blok (kapal + margin 6) dibersihkan sampai di atas tiang dan dikeruk menjadi air sampai 2 blok di bawah lunas.
Tanggul stone bricks dibuat di tempat air bisa tumpah. Jangan bangun di atas base atau desa.

## Kendali tembak redstone di dalam turret
Di dalam setiap turret (naik lewat tangga di barbette dari dek baterai) ada panel redstone:
1. Atur **jarak** dengan 3 tuas di dinding kanan (biner 1 / 2 / 4): jarak = 100 + n × 50 blok (100–450).
2. Tuas **MODE** di dinding kiri: OFF = ledakan HE, ON = meratakan (di atas garis air + 1).
3. Nyalakan tuas **MUAT**: lampu SIAP menyala.
4. Tekan tombol **TEMBAK**. Gerbang AND (obor redstone) menyalakan lampu TEMBAK dan bel note block. Script hanya menembak kalau
   lampu itu benar-benar menyala, lurus searah laras (Anton/Bruno ke depan, Cäsar/Dora ke belakang).
5. Setelah menembak, tuas MUAT dikembalikan ke OFF oleh script: harus "diisi ulang" dulu.

## Meriam lewat perintah (untuk meratakan bukit ke segala arah)
1. Berdiri di dekat kapal (≤ 300 blok), arahkan pandangan ke bukit/sasaran (≤ 480 blok, chunk harus sudah dimuat).
2. `/bismarck:fire` = ledakan HE, atau `/bismarck:level 70` = bukit dipotong rata di Y 70.
3. Hanya turret yang bisa mengarah ke sasaran yang menembak: Anton & Bruno ke depan dan samping, Cäsar & Dora ke belakang dan samping.
   Sasaran di samping kapal ditembak keempat turret (8 peluru).
4. Sasaran yang lebih dekat dari 40 blok ke kapal ditolak supaya kapal tidak ikut hancur. Jeda isi ulang 3 detik.

Kenapa bukan TNT sungguhan? TNT yang dilontarkan dispenser tidak bisa dibidik ratusan blok, mudah jatuh di geladak, dan meledakkan
kapalnya sendiri. Jadi peluru disimulasikan script: kilatan di moncong, jejak api melengkung, lalu ledakan atau peratakan di sasaran.
Turret dan laras tidak berputar (blok statis).

## Yang bisa dicoba di kapal
* **Kommandozentrale** (dek platform, seksi XIV, di bawah menara depan): 3 tuas **telegraf mesin**. Tuas ON menyalakan lampu "MAJU"
  di ruang turbin tengah (seksi VIII) dan ruang turbin sayap (seksi X); saat OFF, gerbang NOT (obor) menyalakan lampu "STOP".
  Kabelnya terlihat di garis tengah Zwischendeck.
* **Lampu otomatis**: sensor siang-malam (terbalik) menyalakan 18 lampu geladak di tepi atap deckhouse, lampu puncak kedua tiang,
  dan lampu navigasi pada malam hari.
* **Pintu kedap air otomatis**: pressure plate di kedua sisi pintu besi di setiap sekat (tombol tetap ada).
* **Radar FuMO 23**: tuas di Vormars, anjungan navigasi, dan pos komando belakang menyalakan layar A-scope.
* **Anjungan**: tuas lampu navigasi merah (kiri) dan hijau (kanan) di ujung sayap.
* **Lampu sorot** (8): tuas di dasar tiap lampu, di cerobong, tiang utama, menara belakang, dan platform depan.
* **Hangar**: hangar ganda (2 Arado) dan 2 hangar tunggal (1 Arado), tuas di samping tiap pintu.
* **Interior**: ruang ketel dan turbin, magasin, lorong kiri/kanan di Zwischendeck dan dek baterai dengan pintu kedap air di setiap sekat,
  ruang makan dengan tempat tidur susun, tangga di setiap seksi.

Semua koordinat, tata letak, sistem, dan keterbatasan dijelaskan di [`documentation/BUILD_REFERENCE.md`](documentation/BUILD_REFERENCE.md).
Peta denah per dek dan daftar posisi kontrol ada di [`documentation/BLUEPRINT_MAPS.txt`](documentation/BLUEPRINT_MAPS.txt).

> Status pengujian: semua file sudah divalidasi otomatis (JSON, UUID, state blok 1.26.60, format struktur, 121 sirkuit redstone di
> simulator, ZIP, self-test script dengan API tiruan termasuk meriam). Add-on ini **belum diuji di dalam Minecraft**.

## Untuk pengembang
```
source/generate_ship.py     model kapal 1:1 prosedural -> 4 segmen .mcstructure + ship_data.js + BLUEPRINT_MAPS.txt
source/ship_systems.py      sirkuit redstone + verifikasi dengan simulator
source/redstone.py          simulator redstone (dust, repeater, obor, tuas) dan peletak kabel
source/data/bismarck_reference.json   garis lambung dan posisi terukur
source/nbt_le.py            pembaca/penulis NBT little-endian (tanpa dependensi)
source/build.py             generate + validasi + self-test + kemas ke builds/
source/render_preview.py    gambar pratinjau (butuh Pillow)
source/test/                self-test main.js dengan @minecraft/server tiruan (Node.js)
source/data/                skema state blok Bedrock 1.26.60 untuk validasi offline
```
Bangun ulang: `python3 source/build.py`. Untuk memperbarui skema state blok ke versi Minecraft lain, tambahkan
`--states <minecraft-data>/data/bedrock/<versi>/blockStates.json`.
