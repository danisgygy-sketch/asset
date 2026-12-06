# KMS Bismarck 1:1 — Referensi Teknis & Koordinat

Replika **skala 1:1 (1 blok = 1 m)** kapal tempur KMS Bismarck sesuai konfigurasi **24 Mei 1941** (Pertempuran Selat Denmark).
Data kapal asli, sumber, dan alasan tiap keputusan ada di [`RESEARCH_BISMARCK.md`](RESEARCH_BISMARCK.md); garis lambung dan posisi
terukur ada di `source/data/bismarck_reference.json`. Semua koordinat di bawah dihasilkan oleh `source/generate_ship.py`;
peta per dek dan daftar kontrol lengkap ada di `BLUEPRINT_MAPS.txt` (dibuat otomatis).

Pratinjau datar (bukan tangkapan layar game): `preview_side.png`, `preview_top.png`, `preview_oblique.png`.

## Ukuran

| Data | Kapal asli | Model |
|---|---|---|
| Panjang keseluruhan | 250,5 m | 251 blok (X 0–250) |
| Lebar | 36,0 m | 36 blok (Z 0–35), garis tengah di antara Z 17 dan Z 18 |
| Sarat | 9,33 m | air sampai Y 8 (lunas Y 0) |
| Tinggi sisi tengah kapal | 15,0 m | dek atas Y 14, naik ke Y 15 di buritan dan Y 18 di haluan (sheer terukur) |
| Puncak tiang utama / depan | ≈ 57,8 / 52,3 m | Y 58 / Y 53 |
| Bentuk lambung | setengah lebar terukur tiap 1 m dari gambar | bagian bawah membulat (bilge radius 2,5 m), buritan naik mengikuti profil |
| Total blok | | ≈ 65.600 blok non-udara, 4 file struktur |

## Sistem koordinat
* Lokal = koordinat di dalam file struktur. **+X = ke haluan (timur)**, +Z = kanan/starboard (selatan), Y 0 = lunas.
* Frame Jerman F berada di **X = F + 2,5**.
* Struktur dipecah menjadi 4 segmen sepanjang X: `bismarck:kms_bismarck_0` (X 0–63), `_1` (64–127), `_2` (128–191), `_3` (192–250).

## Dek dan seksi
| Lantai (Y) | Dek | Isi |
|---|---|---|
| 1 | dasar dalam | poros propeller, dasar ruang mesin |
| 2–4 | Unterplattformdeck | ruang peluru (shell room), ruang ketel/turbin (2 dek tinggi) |
| 5 | Oberplattformdeck | ruang mesiu, **Kabelgang** (lorong kabel) di dalam sekat torpedo, **Kommandozentrale** (seksi XIV) |
| 8 | dek baja (Panzerdeck) | |
| 9–10 | Zwischendeck | lorong kiri/kanan, ruang makan awak di sisi luar, ruang layanan di tengah |
| 11–13 | dek baterai | sama, dengan tempat tidur susun dan meja makan |
| 14 | dek atas (jati) | turret, superstruktur |

22 seksi kedap air dengan sekat pada X 13, 24, 35, 46, 58, 70, 82, 94, 103, 112, 122, 131, 140, 150, 159, 168, 177, 187, 196, 205, 227.
Citadel (sabuk baja) X 35–205. Di Zwischendeck dan dek baterai setiap sekat punya iron door dengan tombol di kedua sisi.
Tangga turun dari dek atas ada di setiap seksi (lajur 4 dari garis tengah, Z 13 dan Z 22).

## Persenjataan
| Turret | Frame | X pusat | Sektor tembak | Moncong (lokal) |
|---|---|---|---|---|
| Anton | 192,55 | 195 | 215°–0°–145° | (216, 20, 16/19) — tanpa rangefinder (dilepas musim dingin 1940/41) |
| Bruno | 174,35 | 177 | 215°–0°–145° | (198, 22, 16/19) — superfiring di atas Anton |
| Cäsar | 64,35 | 67 | 035°–180°–325° | (46, 22, 16/19) |
| Dora | 46,15 | 49 | 035°–180°–325° | (28, 18, 16/19) |

Ditambah 6 turret 15 cm, 8 dudukan ganda 10,5 cm, 4 direktur SL-8 (2 berkubah), menara komando, Vormars dengan rangefinder 10,5 m,
radar FuMO 23 ("kasur" iron bars) di Vormars, pos komando depan dan pos komando belakang.

## Bangunan atas (X awal–akhir, lantai → atap)
Deckhouse belakang 58–117 (Y 14→17), superstruktur belakang 76–98 (17→20) dan pos komando belakang 83–91 / 84–90 (sampai Y 26, kubah
rangefinder Y 27); **hangar ganda** 99–110 (2 Arado, 4 picket boat di atap) dan tiang utama X 105; **katapel** melintang X 113–114;
**hangar tunggal** kiri/kanan 115–126 (1 Arado masing-masing); cerobong elips X 119–129 sampai Y 34 dengan platform lampu sorot Y 28;
dek sekoci 127–139; menara depan 117–166 (7 tingkat, Y 14→37), anjungan navigasi Y 29–32 dengan sayap, menara komando berlapis
X 147–155, Vormars 137–142 (Y 37→40) dan tiang depan X 136.

## Sistem redstone (diverifikasi simulator)
Setiap sirkuit diperiksa `source/redstone.py`: dengan semua input mati tidak ada lampu menyala, dan menyalakan satu input hanya
menyalakan output miliknya (termasuk output yang menyala saat diam, misalnya lampu STOP). Total **134 sirkuit**.

| Sistem | Input (lokal x, y, z) | Output |
|---|---|---|
| Telegraf poros kiri / tengah / kanan | tuas lantai Kommandozentrale (147, 6, 15 / 17 / 19) | lampu MAJU ruang turbin X (109, 6, 12), VIII (89, 6, 17), X (109, 6, 23); obor di atasnya = gerbang NOT ke lampu STOP di sebelahnya |
| Lampu geladak otomatis (18) | sensor siang-malam terbalik di tepi atap deckhouse Y 14→17 | lampu di bawah sensor |
| Lampu tiang (2) | sensor di (105, 59, 17) dan (136, 54, 17) | lampu puncak tiang |
| Pintu kedap air (76 pintu) | pressure plate di kedua sisi | iron door; plate yang bersebelahan dengan kabel telegraf dibuang |
| Kendali tembak (4 turret) | tuas MUAT di barbette + tombol TEMBAK di anjungan (baris X 138 / 144 / 146 / 148, tombol di Z 21 atau 14, Y 30) | lampu SIAP di barbette; kabel lajur 8 → menara obor (X baris, Z 14 / 21, dari Y 9 / 13 sampai lantai anjungan Y 29) → gerbang AND obor di anjungan: lampu TEMBAK (Y 31) + bel |
| Motor putar turret (8) | tombol PUTAR kiri/kanan di ruang barbette | lampu motor di atas blok tombol (dibaca script) |
| Alarm umum | tombol di atas blok (140, 30, 17), anjungan | poros spiral 2 × 3 (X 141–142, Z 16–18, repeater tiap putaran) ke (142, 12, 17); 6 bel: dek baterai X 81–138, Zwischendeck X 163 |
| Semprot magasin (4) | tuas di ruang mesiu Y 6 (X 201, 183, 73, 55) | lampu SEMPROT di atasnya |
| 8 lampu sorot | tuas di dasar tiap lampu: (78,24,17), (102,23,16/19), (118,29,11/24), (130,29,11/24), (148,35,17) | lampu di atasnya |
| Lampu navigasi merah / hijau | tuas (148, 30, 9) / (148, 30, 26) ATAU sensor di atas lampu | (148, 31, 8) / (148, 31, 27) |
| Pintu hangar (8) | tuas di dalam hangar di samping tiap pintu | iron door |

Kabel telegraf: naik menembus dek baja di seksi XIV, ke belakang di garis tengah Zwischendeck (Y 9, Z 15/17/19, repeater tiap 14 blok),
lalu turun ke ruang turbin. Kabel kiri/kanan berbelok ke lajur 5 (Z 12 / Z 23) di X 113.

## Script
* **Radar FuMO 23 A-scope** (3 konsol): tuas di (138,38,17) Vormars, (135,30,17) anjungan navigasi, (85,24,17) pos komando belakang.
  Layarnya 6 blok di dinding belakang ruangan: sel pertama = pulsa kirim, jejak berjalan, satu sel = gema sasaran.
* **Meriam** `/bismarck:fire` dan `/bismarck:level [tinggi]` — lihat README. Sasaran = blok yang dilihat pemain (≤ 480 blok, chunk harus
  dimuat); hanya turret yang sektornya mencakup baringan sasaran yang menembak; sasaran < 40 blok dari kapal ditolak; jeda 3 detik.
* **Tembakan turret**: tombol TEMBAK di anjungan → script mengamati lampu TEMBAK di anjungan sampai 60 tick (sinyal
  butuh waktu lewat repeater), menembak hanya jika lampu itu menyala, ke arah heading turret saat ini, sejauh 3 tuas jarak
  (100 + n × 50), mode dari tuas MODE, lalu mengembalikan tuas MUAT ke OFF. Posisi panel ada di `ship_data.js` (`guns[].control`).
* **Putar turret**: tombol PUTAR → lampu motor menyala → script menggambar ulang rumah turret dan laras pada heading ±45°
  (bentuk dari `generate_ship.turret_shape`, diputar dengan sampling terbalik di sekitar sel (X, 17); self-test memastikan hasil JS
  sama persis dengan Python untuk semua heading). Ditolak jika sel baru terisi blok lain. Heading disimpan per kapal.
* **Berth museum** `/bismarck:berth <X Y Z> [barat|timur]`: tanpa survei, galian, atau pembersihan. Per segmen
  `dimension.containsBlock` memeriksa kotak kapal (hanya udara/air yang boleh); jika bersih, segmen ditempatkan dengan
  `StructureRotation.Rotate180` (haluan barat) di X = sudut + 251 − segmen.x − lebar. Semua offset script (papan tanda, note block,
  sensor, radar, tombol, lampu, sel turret, moncong) melewati satu fungsi `W(s, x, y, z)` yang mencerminkan X dan Z di dalam kotak;
  `facing_direction` papan/tombol ditukar 2↔3, 4↔5; baringan perintah dikurangi 180°. Kapal dicatat dengan `rot: 180, museum: true`;
  semua penembakan ditolak.
* **Lentera, pintu dan perabot dengan block entity** (938 blok: pintu, lentera, peti, tong, kuali, tungku, smoker, lectern,
  jukebox, brewing stand, pot bunga) disimpan sebagai udara di struktur dan dipasang script setelah lambung lengkap (diurutkan
  menurut Y: bagian bawah pintu dulu; `minecraft:cardinal_direction` ikut diputar 180° di berth). Penempatan struktur dua kali: lintasan kedua menimpa air laut yang masuk
  lewat potongan segmen yang masih terbuka; item yang jatuh di dalam kotak kapal dihapus.
* **Interior** (`generate_ship.interior`, dibangun setelah sistem redstone): setiap sel di samping komponen redstone tidak disentuh
  dan semua sirkuit diverifikasi ulang. Inti tangga (`stair_cores`): dua lintasan tangga kayu di lajur 3–4 (Y9→Y12→geladak),
  bordes dengan pintu ke lorong; seksi IV dengan rumah tangga beratap rendah (laras Dora lewat di Y18), seksi VIII di rumah A1,
  seksi XII di rumah F1 (hanya sisi kanan: sisi kiri Y9 dipakai kabel telegraf). Ladder well lama dari geladak dihapus; tinggal
  palka berlangga Y6–Y9 di dalam sitadel. `build()` menolak setiap celah pelat geladak yang tidak beratap. Ruangan (`ROOMS`,
  `_room_cell`) per seksi dan dek, papan tanda nama ruangan dan seksi, karpet lorong merah (Y12) / biru (Y9), lampu dinding
  sea lantern. Geladak dijaga minimal Y14 pada X 40–200 (data sheer membulat ke 13 di dua ruas pendek sehingga dek baterai
  hanya setinggi 1 blok dan pintu di tengah seksi memotong pelat geladak).
* **Tekstur** (`generate_ship.texture`): noise nilai halus + jitter per blok dengan gradasi tinggi; lambung abu muda → stone /
  polished andesite / andesite (lebih kusam dekat boot-topping), abu tua → polished deepslate / deepslate tiles, boot-topping →
  blackstone, anti-fouling → red terracotta / packed mud, dek jati → bilah papan ±7 blok dengan stripped birch dan smooth sandstone,
  sekat interior → calcite, lantai → andesite / stone. Semua varian blok penuh dan padat, jadi sirkuit diverifikasi ulang setelahnya;
  rumah turret tidak diberi tekstur karena digambar ulang script.
* **Papan tanda** (220), **note block** bel (10) dan **sensor siang-malam** (22) dipasang script setelah struktur ditempatkan (blok dengan block entity).

## Arsitektur add-on
```
behavior_pack/
  manifest.json                          data + script module, dependency @minecraft/server 2.11.0
  functions/build_bismarck*.mcfunction   -> scriptevent bismarck:build_here auto|manual
  scripts/main.js                        penempatan, radar, meriam, registri kapal
  scripts/ship_data.js                   (dibuat generator) segmen, papan tanda, radar, meriam
  structures/bismarck/kms_bismarck_0..3.mcstructure
```
Alur `/bismarck:build_auto`: survei footprint + margin 6 (263 × 48) per petak 64 blok → garis air (laut jika ≥ 50 % kolom berair,
jika tidak kolam pelabuhan digali) → per petak: langit dibersihkan, air dari 2 blok di bawah lunas sampai garis air, tanggul stone bricks
di tepi → **4 segmen struktur ditempatkan satu per satu**, masing-masing dengan ticking area sendiri → papan tanda → kapal dicatat di
dynamic property `bismarck:ships` → pemain dipindahkan ke geladak belakang (30, 15, 17).

## Validasi (`python3 source/build.py`)
* manifest, UUID, dependency, JSON, ikon;
* tiap segmen `.mcstructure` dibaca ulang (ukuran ≤ 64 × 60 × 36, total panjang 251), semua entri palet dicocokkan dengan skema
  state blok Bedrock 1.26.60 (`source/data/block_schema_1.26.60.json`, dari PrismarineJS minecraft-data);
* self-test simulator redstone dan verifikasi 21 sirkuit;
* self-test script offline (`source/test/selftest.mjs`, tiruan `@minecraft/server`): build di laut (4 segmen), 3 konsol radar,
  salvo depan/belakang sesuai sektor, penolakan sasaran dekat kapal, jeda isi ulang, mode peratakan, build di darat, hapus kapal; berth museum (berth terisi ditolak,
  segmen dicerminkan + `Rotate180`, papan tanda menghadap balik, dasar kolam tidak tersentuh, radar dan putar turret di kapal yang
  diputar, tembakan dikunci);
* ZIP tanpa entri folder kosong.

### Belum diuji di Minecraft
Add-on ini **belum diimpor atau dijalankan di klien Minecraft**. Yang hanya bisa dipastikan di game: arah blok berorientasi,
perilaku redstone setelah struktur dimuat, ID partikel/suara, kekuatan ledakan yang terasa, performa dan ticking area di Android.

### Keterbatasan
* `build`/`build_auto`: haluan selalu ke **timur (+X)**; hanya `berth` yang bisa menghadap barat. Bahwa `Rotate180` Bedrock menaruh
  sudut minimum kotak di titik tempat (seperti `/structure load`) adalah asumsi yang belum dicek di game. Turret berputar per 45°, bukan halus; laras tidak naik-turun (elevasi).
* Persiapan lokasi **merusak** area 263 × 48 blok. `/bismarck:fire` dan `/bismarck:level` juga merusak dunia di titik sasaran.
* Belum dibangun: jaringan listrik E-Werk, kemudi dengan piston, papan Leckwehrzentrale (lihat RESEARCH §6).
* Pusat rotasi turret 0,5 m di kiri garis tengah (rotasi 90° harus jatuh tepat di grid blok).
* Simulator redstone memakai model sederhana (sinyal tetap, tanpa waktu tunda); perilaku nyata di game belum dicek.
* Senjata AA kecil (3,7 cm / 2 cm), tali-temali dan antena tidak dimodelkan. Arado dibuat 10 blok (asli 11 m) agar muat di hangar.
* Cadangan tanpa script: `/structure load bismarck:kms_bismarck_0 ~ ~-8 ~`, lalu `_1` di `~64`, `_2` di `~128`, `_3` di `~192`
  (tanpa persiapan laut dan papan tanda).
