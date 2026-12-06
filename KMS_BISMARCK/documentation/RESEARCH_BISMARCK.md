# Riset KMS Bismarck (24 Mei 1941): dasar untuk model 1:1 dan sistem redstone

Dokumen ini mengumpulkan data kapal asli yang dipakai untuk membangun ulang model dalam skala 1:1 (1 blok = 1 m).
Data mentah hasil pengukuran ada di [`source/data/bismarck_reference.json`](../source/data/bismarck_reference.json),
supaya generator membaca angka yang sama dengan yang tertulis di sini.

Tanda **(perkiraan)** dipakai untuk angka yang disimpulkan sendiri, bukan dikutip dari sumber.

## 1. Sumber

| Sumber | Isi yang dipakai |
|---|---|
| kbismarck.com, *Technical Data* (genedata.html) | dimensi, koefisien lambung, perlengkapan kendali tembak, kru |
| kbismarck.com, *Protection* (proteccioni.html) | nomor gading (frame) sabuk/sekat, tinggi dek, susunan dek |
| kbismarck.com, *Propulsion Plant* (propulsioni.html) | ketel, turbin, propeller, kemudi, pembangkit listrik per seksi |
| kbismarck.com, *Armament*, *Fire Control*, *Aircraft*, *Other Equipment* | posisi turret (frame), radar FuMO 23, Arado, hangar, katapel, sekoci (frame), lampu sorot, derek, jangkar |
| Gambar "Bismarck, 24 May 1941" karya Manuel P. González López (kbismarck.com/drawings.html, 3014 px, skala meter) | **diukur per meter**: lebar lambung, tinggi sisi lambung, posisi dan tinggi bangunan atas |
| *Bismarck Survivor Reports* 1941 (arsip kbismarck.com) | isi tiap kompartemen, nama dek, pusat kendali kerusakan, pompa, pendingin magasin, posisi kemudi darurat |

## 2. Dimensi dan proporsi

| Data | Nilai | Catatan untuk model 1:1 |
|---|---|---|
| Panjang keseluruhan | 250,5 m | **251 blok** |
| Panjang garis air | 241,55 m | |
| Lebar | 36,0 m | **36 blok** (lebar genap; garis tengah jatuh di antara dua blok) |
| Rasio panjang garis air/lebar | 6,71 (panjang keseluruhan/lebar ≈ 6,95) | gambar referensi: 6,95 |
| Sarat standar / maksimum | 9,33 m / 10,55 m | air sampai y = 8 (permukaan 9 m) |
| Tinggi sisi lambung di tengah kapal (lunas → dek atas) | 15,0 m | dek atas di y = 14 |
| Freeboard tengah kapal | 4,45–5,67 m | |
| Koefisien blok / garis air / prismatik | 0,55 / 0,66 / 0,57 | lambung ramping, ujung runcing panjang |

**Nomor gading.** Gading Jerman diberi nomor dalam meter dari ujung belakang garis air (frame 0).
Dari posisi keempat turret pada gambar berskala, ujung buritan berada 2,5 m di belakang frame 0.
Jadi **x (m dari ujung buritan) = frame + 2,5**, dan haluan berada di sekitar frame 248.

### Lebar lambung terukur (setengah lebar, per 10 m dari buritan)

```
x (m):  0    10   20    30    40    50    60    70    80    90   100   110   120   130   140   150   160   170   180   190   200   210   220   230   240   250
½B (m): 0.5  5.8  8.4  10.4  11.9  13.3  14.7  15.7  16.6  17.3  17.8  17.9  18.0  17.9  17.6  17.0  16.3  15.3  14.1  12.8  11.4  10.0   8.1   5.8   3.4   1.1
```

Lebar penuh 36 m hanya ada sekitar x = 100–135 m. Buritan menyempit perlahan; ujung buritan berbentuk bulat (cruiser stern).
Haluan menyempit sangat panjang, dari turret Bruno sampai linggi.

### Tinggi sisi lambung (sheer) di atas lunas

16,1 m di buritan → 14,9 m di tengah kapal → 16,0 m di x = 210 → 17,4 m di x = 240 → 18,7 m di linggi (haluan Atlantik).

## 3. Dek (dari atas ke bawah)

| Dek (Jerman) | Tinggi di atas lunas | Fungsi | Lantai di model 1:1 |
|---|---|---|---|
| Aufbaudeck / Deckhaus-Decke | bangunan atas | ruang perwira, anjungan, hangar, sekoci | mulai y = 17 |
| **Oberdeck** (dek atas) | 15,0 m | geladak jati, berlapis baja 50–80 mm | y = 14 |
| **Batteriedeck** | 12,6 m (2,4 m di bawah dek atas) | tempat tinggal awak, ruang makan per divisi | y = 11 |
| **Zwischendeck** | di atas dek baja | tempat tinggal awak | y = 8 |
| **Panzerdeck** (dek baja) | 10,3 m (1 m di atas garis air) | atap "rakit" lapis baja, bagian tepi miring 22° | lantai Zwischendeck |
| Oberplattformdeck | (perkiraan) ≈ 7,5 m | magasin propelan, ruang hitung tembak, Kommandozentrale, ruang kemudi, lorong kabel | y = 5 |
| Mittelplattformdeck | (perkiraan) ≈ 5 m | ruang peluru 38 cm | y = 2 (digabung dengan dek bawahnya) |
| Unterplattformdeck | (perkiraan) ≈ 2,5 m | pendingin magasin, pompa bahan bakar | digabung |
| Stauung + dasar ganda | 0–1,5 m | tangki | y = 0–1 (tidak bisa dimasuki) |

**Penyesuaian yang tidak bisa dihindari.** Jarak antar dek asli sekitar 2,3–2,4 m. Pemain Minecraft butuh 3 blok (lantai + 2 udara).
Karena itu dek-dek di bawah dek baja digabung menjadi dua tingkat yang bisa dimasuki (y 2–4 dan y 5–7).
Ruang mesin dan ketel dibuat tinggi, mencakup beberapa dek, seperti di kapal aslinya. Batteriedeck dan Zwischendeck tetap terpisah.

## 4. Pembagian kompartemen (22 seksi, dinomori dari buritan)

Sabuk baja dan citadel membentang dari frame 32 sampai 202,7 (170,7 m = 70% garis air) dan mencakup **17 dari 22 seksi**.

| Seksi | Frame (sebagian perkiraan) | Isi (menurut sumber) |
|---|---|---|
| I | −2,5 – 10,5 | buritan, jangkar buritan kiri |
| II | 10,5 – 21 | **mesin kemudi listrik**, motor kemudi (Oberplattformdeck) |
| III | 21 – 32 | (perkiraan) gudang, ruang awak |
| IV | 32 – 52 | **turret Dora** (frame 46,15), magasin |
| VI | 62 – 72 | **turret Cäsar** (frame 64,35), pendingin magasin |
| VII | 72 – 82 | ruang hitung tembak belakang, ruang motor diesel No.1 (AC 550 kVA) |
| VIII | 82 – 91,3 | **turbin tengah**; pembangkit listrik No.1 (kanan) dan No.2 (kiri): 4 × 500 kW diesel masing-masing |
| IX | 91,3 – 102 | gudang bom pesawat (kiri) |
| X | 102 – 112 | **turbin kiri dan kanan** |
| XI | 112 – 122 | **ruang ketel No.1** kiri/tengah/kanan (2 ketel Wagner per ruang) |
| XII | 122 – 132 | mesin bantu ketel |
| XIII | 132 – 142 | **ruang ketel No.2** kiri/tengah/kanan |
| XIV | 142 – 152 | pembangkit No.3 dan No.4 (5 × 690 kW + 1 × 460 kW turbo-generator), ketel bantu, **Kommandozentrale** |
| XV | 152 – 162 | ruang hitung tembak depan dan ruang hitung AA |
| XVII | 172 – 182 | **turret Bruno** (frame 174,35), mesin pendingin dan gudang dingin |
| XIX | 192 – 202,7 | **turret Anton** (frame 192,55) |
| XX–XXII | 202,7 – 248 | haluan; tergenang setelah terkena tembakan di Selat Denmark |

Batas seksi selain frame 32 dan 202,7 adalah perkiraan, dibagi rata sekitar 10 m dan disesuaikan dengan isi yang diketahui.
Contohnya, gudang bom di frame 91,3–95,55 berada di seksi IX, jadi seksi IX dimulai paling lambat di frame 91,3.
Rencana kompartemen asli ada di Royal Museums Greenwich, tetapi tidak tersedia online.

## 5. Sistem kapal

### Penggerak
* **12 ketel Wagner bertekanan tinggi**: 58 kg/cm², 450 °C, 52,8 t per ketel. Tiap ruang ketel punya 2 pompa air umpan, 1 blower uap per ketel, dan 1 kipas listrik.
* **3 set turbin Blohm & Voss** (HP, IP, LP, dan turbin mundur) untuk 3 poros. Total 150.170 hp, 30,1 knot.
* **3 propeller**: diameter 4,7 m, 3 daun, 270 rpm. Propeller kiri dan tengah berputar berlawanan arah jarum jam, yang kanan searah jarum jam.
* **2 kemudi sejajar** (24,21 m² masing-masing, condong 8° ke garis tengah), digerakkan **listrik**.
  Ada empat pos kemudi: Friedensfahrstand (di depan anjungan), Gefechtsfahrstand (menara komando berlapis baja),
  Kommandozentrale (seksi XIV), dan pos kemudi belakang.

### Listrik (220 V DC, total 7.910 kW)
* Empat pembangkit (E-Werk 1–4), masing-masing dengan papan hubung sendiri, ditambah 1 generator AC.
* Melayani penerangan, kemudi, derek, kipas, giro, pompa, dan semua instrumen.
* Kabel berjalan di **lorong kabel** (Kabelgänge) di Oberplattformdeck, di bawah dek baja.

### Pengendalian kerusakan
* **Leckwehrzentrale** (pusat kendali kerusakan): dari sini diperintahkan pembanjiran atau pemompaan kompartemen, lewat jaringan telepon khusus.
* Pompa pemadam kebakaran listrik, pipa pemadam utama, alat busa, dan pompa portabel.
* Magasin punya **sistem semprot** (Berieselungsanlage) dan katup pembanjiran yang bisa dibuka dari dalam maupun luar. Magasin besar bisa dibanjiri dalam 2 menit.
* Ada pendingin magasin (berbasis brine) dan kipas suplai/buang. Suhu magasin dijaga 25 °C.
* Pompa transfer bahan bakar memindahkan sekitar 4.000 t bahan bakar dari depan ke belakang untuk mengoreksi trim setelah kapal tertembak.

### Navigasi, sensor, dan komunikasi
* **3 radar FuMO 23** (antena "kasur" 2 × 4 m) di foretop, pos komando depan, dan pos komando belakang.
  Layarnya **A-scope** (garis jarak dengan satu titik pantul), **bukan layar putar PPI**.
  Model 1:2 sebelumnya memakai sapuan berputar; versi 1:1 akan diperbaiki menjadi A-scope.
* Hidrofon GHG: 2 × 60 mikrofon, satu panel di tiap sisi lambung.
* Rangefinder Zeiss: 10,5 m di foretop, pos belakang, dan turret; 7 m di pos depan; 4 SL-8 untuk AA.
  Dua SL-8 di samping tiang depan berkubah ("Wackeltopf").
* 7 lampu sorot 1,5 m: 1 di platform tiang depan, 4 di samping cerobong, 2 di belakang tiang utama.

### Penerbangan dan dek
* 4 Arado Ar 196: 2 di hangar ganda di bawah tiang utama (120 m²) dan 2 di hangar tunggal di kiri-kanan cerobong (60 m² masing-masing).
* Katapel ganda 32 m (bisa diperpanjang menjadi 48 m), melintang di antara tiang utama dan cerobong.
* 2 derek 12 t di tengah kapal dan 2 derek kecil di bawah platform lampu sorot cerobong.
* Pada Mei 1941 kapal membawa 4 picket boat, 2 motor launch, 1 motor yawl, 2 cutter, dan 2 yawl.
  Posisinya diketahui per frame, misalnya picket boat di frame 101 dan 103,1.
* 4 jangkar (3 di haluan, 1 di buritan kiri), masing-masing 9,5 t, rantai 72 mm.
  Jangkar di linggi dilepas sebelum Operasi Rheinübung.

### Tampilan 24 Mei 1941
* Garis hitam-putih di lambung sudah dicat ulang menjadi abu-abu di Korsfjord pada 21 Mei.
* Bagian atas turret dan simbol pengenal udara di geladak dicat abu-abu pada 22 Mei.
  **Model ini tidak memuat simbol politik apa pun.**
* Ada "gelombang haluan" putih palsu di sisi haluan.

## 6. Rencana sistem redstone (non-tempur) untuk model 1:1

Turret, meriam, dan semua sistem amunisi tetap **dekoratif**. Tidak ada mekanisme yang melontarkan proyektil atau meledak.

| # | Sistem di kapal asli | Implementasi di Minecraft | Lokasi |
|---|---|---|---|
| 1 | **Jaringan listrik 4 E-Werk** | Tuas "start generator" per pembangkit menyalakan lampu indikator. Bus listrik ke papan hubung utama memakai logika **ATAU**: penerangan seksi menyala selama setidaknya satu pembangkit yang memasoknya hidup. Jalur panjang memakai repeater. | seksi VIII dan XIV → Kommandozentrale |
| 2 | **Penerangan per seksi** + penerangan tempur (merah) | Satu sirkuit per seksi per dek. Saklar mode normal/tempur: lampu redstone, atau kaca merah untuk mode tempur. | semua dek awak |
| 3 | **Telegraf mesin** (anjungan → 3 ruang turbin) | Per poros, beberapa tuas posisi (Stop, Pelan, Setengah, Penuh, Mundur) di anjungan. Lampu posisi di ruang turbin dan lampu ulangan di anjungan. Jalur panjang (≈ 60 blok) memakai repeater. | anjungan ↔ seksi VIII/X |
| 4 | **Kemudi listrik** | Tuas kemudi kiri/kanan di anjungan, Kommandozentrale, dan pos belakang menggerakkan **sticky piston** di ruang mesin kemudi. Daun kemudi di bawah air ikut bergeser, dan lampu indikator sudut kemudi ada di anjungan. | anjungan → seksi II |
| 5 | **Leckwehrzentrale**: papan status | Panel lampu dengan satu lampu per seksi (I–XXII). Tuas "pompa" dan "pembanjiran kompensasi" per kelompok seksi hanya menyalakan indikator; tidak ada air sungguhan, supaya dunia pemain tidak rusak. | seksi XIV |
| 6 | **Semprot dan pendingin magasin** | Tuas per magasin menyalakan lampu "SPRAY AKTIF". Pendingin magasin: lampu "COOLING ON" yang disuplai pembangkit. | seksi IV, VI, XVII, XIX |
| 7 | **Alarm umum** (Alarmglocken) | Satu tombol di anjungan membunyikan note block di setiap dek lewat jalur repeater bercabang. Tombol lokal tetap berfungsi. | seluruh kapal |
| 8 | **Ketel dan turbin** | Tuas "pembakar" per ruang ketel; tungku menyala (lampu/campfire di dalam ruang tertutup). Indikator "uap tersedia" di ruang turbin menyala jika setidaknya satu ruang ketel aktif (ATAU). | seksi XI–XIII → VIII/X |
| 9 | **Lampu navigasi dan 7 lampu sorot** | Lampu sisi merah/hijau, lampu tiang, lampu buritan. Tuas per kelompok lampu sorot. | anjungan, tiang, cerobong |
| 10 | **Radar FuMO 23 (A-scope)** | Script: tuas ON → "blip" berjalan di garis jarak. Tiga konsol: foretop, pos depan, pos belakang. | bangunan atas |
| 11 | **Hangar dan katapel** | Pintu hangar (iron door / piston) dan troli katapel digeser piston sebagai peraga. Tidak ada peluncuran. | hangar, katapel |
| 12 | **Pintu kedap air** | Iron door dengan tombol di kedua sisi di setiap sekat yang memiliki pintu asli. Pintu pada sekat utama di bawah dek baja hanya bisa dilewati lewat tangga, seperti aslinya. | semua sekat |

**Logika yang dipakai.**
* Gerbang ATAU dibuat dari dust yang bertemu.
* Gerbang TIDAK dibuat dari obor redstone, misalnya untuk lampu "generator mati".
* Repeater dipakai sebagai penguat dan dioda untuk jalur di atas 15 blok.
* Sticky piston dipakai untuk kemudi dan pintu hangar.
* Script hanya untuk radar A-scope, papan tanda, dan blok yang butuh block entity.

**Arah repeater dan piston** akan diverifikasi dengan data state blok resmi 1.26.60, sama seperti blok lain di proyek ini, sebelum dipakai.

## 7. Konsekuensi skala 1:1 di Minecraft

* **Ukuran struktur**: kira-kira 251 × 62 × 36 blok (lunas sampai puncak tiang sekitar 58 m, ditambah ruang).
  Diperkirakan lebih dari 150.000 blok terpasang, sekitar 10 kali model 1:2.
* **Area kerja**: sekitar 263 × 48 blok dibersihkan dan dijadikan laut. Pemasangan bertahap per 64 blok seperti sekarang.
  Strukturnya akan dipecah menjadi beberapa segmen **≤ 64 blok** panjangnya, karena batas ukuran file struktur Bedrock untuk ukuran sebesar ini belum terverifikasi.
* **Android**: struktur dipasang bertahap dengan progres di action bar. Di perangkat lemah, render distance perlu cukup jauh untuk melihat kapal utuh,
  dan pembangunan bisa memakan waktu lebih lama. Belum diuji di perangkat apa pun.
* **Interior 1:1**: koridor 2 blok, pintu 2 blok, dan kabin bertempat tidur susun bisa dibuat realistis karena tinggi dek asli (2,4 m) hampir sama dengan 3 blok Minecraft.
