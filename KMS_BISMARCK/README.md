# KMS BISMARCK — Replika Historis untuk Minecraft Bedrock

Kapal tempur Bismarck (konfigurasi 24 Mei 1941) skala 1:2: **126 blok panjang × 17 blok lebar** (rasio 7,4, mengikuti gambar tampak atas), lambung, superstruktur, interior yang bisa dijelajahi,
dan sistem redstone non-tempur. Penempatannya otomatis di laut, atau di darat dengan menggali kolam pelabuhan, memakai mesin yang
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
Berdiri di **sudut barat-laut** lokasi. Kapal memanjang **126 blok ke timur (+X, haluan)** dan **19 blok ke selatan (+Z)** (lambung 17 blok di Z 1–17; baris Z 0 dan Z 18 kosong).

| Perintah | Fungsi |
|---|---|
| `/bismarck:survey` | memindai air/daratan dan menyarankan garis air (tidak mengubah apa pun) |
| `/bismarck:build_auto` | survei, lalu membangun di garis air yang terdeteksi (laut atau kolam pelabuhan) |
| `/bismarck:build` | membangun dengan garis air = blok di bawah kakimu |
| `/bismarck:remove` | menghapus kapal terdekat (≤ 200 blok) yang dibuat add-on ini; area kembali menjadi air |
| `/function build_bismarck` | sama dengan `build_auto` (`build_bismarck_here` = sama dengan `build`) |

Progres tampil di action bar. Setelah selesai kamu dipindahkan ke geladak belakang.

**PENTING — merusak.** Area 138 × 31 blok (kapal + margin 6) dibersihkan sampai di atas tiang dan dikeruk menjadi air sampai 2 blok di bawah lunas.
Tanggul stone bricks dibuat di tempat air bisa tumpah. Jangan bangun di atas base atau desa.

## Yang bisa dicoba di kapal
* **Ruang komando** (deckhouse depan): panel listrik pusat dengan 3 tuas penerangan.
* **Anjungan**: tuas lampu navigasi di binnacle (merah kiri, hijau kanan) dan tombol alarm.
* **Ruang peta** (di belakang anjungan): tuas radar FuMO 23, layar sapuan berputar.
* **Platform cerobong**: 2 tuas lampu sorot.
* **Kamar mesin** (dek bawah): konsol indikator 3 poros dan alarm.
* **Hangar**: tuas pintu hangar, Arado Ar 196, dan alarm. Arado kedua ada di katapel.
* **Dek tengah**: lorong kiri/kanan dengan tuas penerangan per seksi, tempat tidur awak, dan ruang makan.

Semua koordinat, tata letak, sistem, dan keterbatasan dijelaskan di [`documentation/BUILD_REFERENCE.md`](documentation/BUILD_REFERENCE.md).
Peta denah per dek dan daftar posisi kontrol ada di [`documentation/BLUEPRINT_MAPS.txt`](documentation/BLUEPRINT_MAPS.txt).

> Status pengujian: semua file sudah divalidasi otomatis (JSON, UUID, state blok 1.26.60, format struktur, ZIP, self-test script dengan
> API tiruan). Add-on ini **belum diuji di dalam Minecraft**.

## Untuk pengembang
```
source/generate_ship.py     model kapal prosedural -> .mcstructure + ship_data.js + BLUEPRINT_MAPS.txt
source/nbt_le.py            pembaca/penulis NBT little-endian (tanpa dependensi)
source/build.py             generate + validasi + self-test + kemas ke builds/
source/render_preview.py    gambar pratinjau (butuh Pillow)
source/test/                self-test main.js dengan @minecraft/server tiruan (Node.js)
source/data/                skema state blok Bedrock 1.26.60 untuk validasi offline
```
Bangun ulang: `python3 source/build.py`. Untuk memperbarui skema state blok ke versi Minecraft lain, tambahkan
`--states <minecraft-data>/data/bedrock/<versi>/blockStates.json`.
