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

## Museum: tambat di kolam yang sudah ada (`/bismarck:berth`)
Untuk kolam museum yang sudah dibangun: **tidak ada yang digali, diisi, atau dibersihkan**, dan tembakan dikunci (mode museum).

```
/bismarck:berth <X> <Y> <Z> [barat|timur]
```
* `X Z` = sudut **barat-laut** kotak kapal (251 × 36). `Y` = **lapisan air teratas** (garis air). Lunas = Y − 8.
* `barat` (default) = haluan ke barat (−X); kapal diputar 180°, jadi sisi kanan (starboard) menghadap utara. `timur` = haluan ke timur.
* Sebelum memasang, seluruh kotak kapal (Y lunas sampai Y + 50) diperiksa: kalau ada blok selain udara/air, **tidak ada yang dipasang**
  dan rentang yang terisi dilaporkan.
* Di mode museum `/bismarck:fire`, `/bismarck:level` dan tombol TEMBAK menolak menembak. Putar turret, radar, lampu otomatis,
  telegraf, alarm, pintu, dan lift pesawat tetap berfungsi.

Contoh untuk `berth_bismarck_main` (X 84–334, Z 352–387, garis air ly −1): `/bismarck:berth 84 <Y absolut dari ly −1> 352 barat`.
Lunas jatuh di ly −9, satu lapis air di atas dasar air ly −10; lantai bata ly −11 tidak disentuh. Puncak tiang utama
(lampu tiang) ada di ly +49 dan sensor siang-malamnya di ly +50, yaitu 1–2 blok di atas batas bebas ly +48.

## Kendali tembak (redstone) di ANJUNGAN dan turret yang bisa berputar
**Cara ke anjungan:** masuk pintu samping rumah geladak depan (di tengah panjangnya), lalu naik tangga di sisi belakang
menara (lokal X 135–137, Z 16) sampai lantai paling atas yang berjendela (lantai Y 29, berdiri di Y 30). Setelah build/berth,
chat menampilkan koordinat dunia anjungan.

Di anjungan (lokal X 135–149, Z 14–21), semuanya di lantai:
* **4 baris TEMBAK**, satu per turret: Dora (X 138), Anton (X 144), Bruno (X 146), Cäsar (X 148). Tiap baris punya tombol
  TEMBAK, lampu TEMBAK + bel, dan papan nama. Sinyal **MUAT** naik dari ruang barbette lewat **menara obor redstone**
  (blok/obor bergantian, dibungkus seperti pipa suara) ke gerbang AND di baris itu.
* **Tombol ALARM UMUM** di atas blok (X 140, Z 17). Sinyalnya turun lewat **poros kabel** spiral 2 × 3 dengan repeater di setiap
  putaran ke dek baterai, lalu membunyikan 6 bel di dek awak.
* **Konsol JARAK/MODE** (X 136, Z 18–21): 3 tuas JARAK (1 / 2 / 4): jarak = 100 + n × 50 blok. Tuas MODE: OFF = ledakan, ON = meratakan.
* Konsol radar FuMO 23 tetap di dinding belakang anjungan.

**Ruang barbette** tiap turret (Anton/Bruno: Zwischendeck, Cäsar/Dora: dek baterai; pintu dari lorong):
1. Nyalakan tuas **MUAT**: lampu SIAP menyala dan sinyal naik ke anjungan.
2. Di anjungan tekan **TEMBAK** turret itu: MUAT + TEMBAK = lampu TEMBAK + bel. Script menembak hanya kalau lampu itu benar-benar
   menyala, ke arah turret sedang menghadap, sejauh jarak yang diatur. Setelah itu tuas MUAT kembali OFF (isi ulang).
   Di kapal museum (`/bismarck:berth`) lampu dan bel tetap bekerja, tapi tidak ada tembakan.
3. Tombol **PUTAR kiri/kanan** menyalakan lampu motor putar; turret berputar **45°** per tekanan, dalam sektor aslinya
   (Anton/Bruno 225°–0°–135°, Cäsar/Dora 45°–180°–315°). Tidak berputar kalau ada blok yang menghalangi.
4. Naik tangga di tengah barbette untuk masuk ke rumah turret.

Feuerleitstand lama di dek platform (seksi XV) sekarang kosong, dengan papan petunjuk ke anjungan.

## Meriam lewat perintah (untuk meratakan bukit ke segala arah)
1. Berdiri di dekat kapal (≤ 300 blok), arahkan pandangan ke bukit/sasaran (≤ 480 blok, chunk harus sudah dimuat).
2. `/bismarck:fire` = ledakan HE, atau `/bismarck:level 70` = bukit dipotong rata di Y 70.
3. Hanya turret yang bisa mengarah ke sasaran yang menembak: Anton & Bruno ke depan dan samping, Cäsar & Dora ke belakang dan samping.
   Sasaran di samping kapal ditembak keempat turret (8 peluru).
4. Sasaran yang lebih dekat dari 40 blok ke kapal ditolak supaya kapal tidak ikut hancur. Jeda isi ulang 3 detik.

Kenapa bukan TNT sungguhan? TNT yang dilontarkan dispenser tidak bisa dibidik ratusan blok, mudah jatuh di geladak, dan meledakkan
kapalnya sendiri. Jadi peluru disimulasikan script: kilatan di moncong, jejak api melengkung, lalu ledakan atau peratakan di sasaran.
Perintah ini menembak dari posisi laras saat ini; untuk memutar turret pakai tombol di ruang barbette.

## Yang bisa dicoba di kapal
* **Kommandozentrale** (dek platform, seksi XIV, di bawah menara depan): 3 tuas **telegraf mesin**. Tuas ON menyalakan lampu "MAJU"
  di ruang turbin tengah (seksi VIII) dan ruang turbin sayap (seksi X); saat OFF, gerbang NOT (obor) menyalakan lampu "STOP".
  Kabelnya terlihat di garis tengah Zwischendeck.
* **Lampu otomatis**: sensor siang-malam (terbalik) menyalakan 18 lampu geladak di tepi atap deckhouse, lampu puncak kedua tiang,
  dan lampu navigasi pada malam hari.
* **Pintu kedap air otomatis**: pressure plate di kedua sisi pintu besi di setiap sekat (tombol tetap ada).
* **Semprot magasin**: tuas di tiap ruang mesiu 38 cm (dek platform, dekat barbette) menyalakan lampu SEMPROT.
* **Radar FuMO 23**: tuas di Vormars, anjungan navigasi, dan pos komando belakang menyalakan layar A-scope.
* **Anjungan**: tuas lampu navigasi merah (kiri) dan hijau (kanan) di ujung sayap.
* **Lampu sorot** (8): tuas di dasar tiap lampu, di cerobong, tiang utama, menara belakang, dan platform depan.
* **Hangar**: hangar ganda (2 Arado) dan 2 hangar tunggal (1 Arado), tuas di samping tiap pintu.
* **Interior**: ruang ketel dan turbin, magasin, lorong kiri/kanan di Zwischendeck dan dek baterai dengan pintu kedap air di setiap sekat,
  ruang makan awak dengan tempat tidur susun, loker dan meja, serta ruang-ruang berlabel (lihat di bawah).

## Masuk ke dalam kapal
Geladak atas tidak lagi berlubang: semua jalan masuk tertutup atap dan berpintu.
* **3 pintu masuk dengan tangga** (2 lintasan tangga kayu per sisi, berpagar):
  * **Rumah tangga buritan** di geladak belakang (seksi IV, dekat titik spawn): pintu ganda menghadap buritan.
  * **Rumah geladak belakang** (A1, seksi VIII): masuk pintu samping di tengah rumah, tangga di dalam.
  * **Rumah geladak depan** (F1, seksi XII, sisi kanan): masuk pintu samping di tengah rumah, tangga di dalam.
* **Urutan jalan:** pintu masuk → tangga → **lorong kiri/kanan** (karpet **merah** = dek baterai Y12, **biru** = Zwischendeck Y9,
  lampu dinding) → pintu kayu ke ruangan. Di setiap seksi ada papan: nomor seksi, arah BURITAN/HALUAN, dan arah ke tangga terdekat.
* **Ruangan dalam** (di antara kedua lorong, pintu di tengah seksi, papan nama di samping pintu):

  | Seksi | Dek baterai (Y12) | Zwischendeck (Y9) |
  |---|---|---|
  | III | Ruang perwira (Offiziersmesse) | Kabin perwira |
  | IV | **Tangga** | **Tangga** |
  | V | Kabin perwira | Gudang senjata |
  | VI | Ruang bintara | Gudang |
  | VII | Ruang awak | Ruang awak |
  | VIII | **Tangga** | **Tangga** |
  | IX | Dapur (Kombüse) | Gudang makanan |
  | X | Toko roti | Ruang awak |
  | XI | Kantin | Binatu |
  | XII | **Tangga** | **Tangga** |
  | XIII | Kantor kapal | Ruang awak |
  | XIV | Kantor radio | Ruang awak |
  | XV | Rumah sakit | Ruang awak |
  | XVI | Bengkel | Gudang |
  | XVII–XIX | Ruang awak / bintara | Ruang awak / gudang |
  | XX | Binatu | Gudang bosun |

  Ruang makan awak ada di sisi luar kedua lorong sepanjang kapal. Tangga turun ke dek platform (ruang mesin, Kommandozentrale) ada
  di lubang palka berlangga di Zwischendeck, di dalam ruangan seksi.
* Denah kedua dek: [`documentation/preview_decks.png`](documentation/preview_decks.png).
* Kabel merah yang terlihat di lantai beberapa ruangan adalah kabel alarm dan telegraf mesin (bagian dari sistem redstone).

Semua koordinat, tata letak, sistem, dan keterbatasan dijelaskan di [`documentation/BUILD_REFERENCE.md`](documentation/BUILD_REFERENCE.md).
Peta denah per dek dan daftar posisi kontrol ada di [`documentation/BLUEPRINT_MAPS.txt`](documentation/BLUEPRINT_MAPS.txt).

> Status pengujian: semua file sudah divalidasi otomatis (JSON, UUID, state blok 1.26.60, format struktur, 134 sirkuit redstone di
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
