# KMS Bismarck — Referensi Teknis & Koordinat

Replika skala 1:2 (1 blok = 2 m) kapal tempur KMS Bismarck sesuai konfigurasi **24 Mei 1941** (Pertempuran Selat Denmark).
Semua angka koordinat di bawah dihasilkan oleh `source/generate_ship.py`; daftar lengkap tiap kontrol ada di
`BLUEPRINT_MAPS.txt` (dibuat otomatis, jadi selalu sesuai dengan file struktur).

Pratinjau datar (bukan tangkapan layar game): `preview_side.png`, `preview_top.png`, `preview_oblique.png`.

---

## Fase 1 — Riset historis & cetak biru

### Data kapal (nilai pembulatan dari literatur umum)

| Data | Kapal asli | Model (blok) | Catatan |
|---|---|---|---|
| Panjang keseluruhan | ≈ 251 m | 126 (X 0–125) = 252 m | sesuai target |
| Lebar maksimum | 36 m | 17 (Z 1–17) = 34 m | lebar ganjil agar ada kolom garis tengah (Z=9) untuk turret, cerobong, dan tiang; Z 0 dan Z 18 di file struktur kosong (void) |
| Rasio panjang/lebar | ≈ 7,0 (gambar referensi tampak atas: 7,4–7,9) | 126 / 17 = 7,4 | 19 blok (6,6) terlihat terlalu gemuk; 18 tidak punya garis tengah |
| Bentuk bidang air | badan sejajar pendek, menyempit panjang ke haluan dan buritan | lebar penuh hanya X 44–80; lebar 9 blok di X 106 (85%), 11 di X 12 (10%) | diukur dari gambar tampak atas referensi |
| Turret utama | lebar rumah turret ≈ 10–11 m | 5 blok (Z 7–11) = 10 m, barbette Ø ≈ 11 m | sebelumnya 7 blok (14 m) |
| Sarat (draught) | ≈ 9,3 m desain | 4 blok di bawah air (Y 0–3) | dibulatkan ke bawah |
| Geladak utama di atas air | ≈ 6–7 m tengah kapal | 4 blok (Y 4–7), naik ke 7 blok di haluan | sheer haluan Atlantik |
| Puncak menara depan (foretop) | ≈ 34 m di atas air | Y 22 (≈ 36 m di atas air) | |
| Puncak tiang | ≈ 48 m di atas air | Y 27–28 | |
| Propeller | 3 poros | 3 propeller + 2 kemudi | Y 1–3, X 6 dan 11 |
| Ketel / turbin | 12 ketel Wagner, 3 set turbin | 6 ruang ketel (2×3), 3 ruang turbin | |
| Meriam utama | 8 × 38 cm SK C/34, turret Anton, Bruno, Caesar, Dora | 4 turret dekoratif, laras dari blok tembok | tidak bisa menembak |
| Meriam sekunder | 12 × 15 cm dalam 6 turret | 6 turret kecil (3 per sisi) | dekoratif |
| AA berat | 16 × 10,5 cm dalam 8 dudukan ganda | 6 dudukan ganda | 3,7 cm & 2 cm tidak dimodelkan (terlalu kecil di 1:2) |
| Direktur AA | 4 × SL-8 berkubah | 4 kubah | |
| Pesawat | 4 × Arado Ar 196, katapel lintas-geladak | 2 Arado (1 di katapel, 1 di hangar), katapel X 55–56 | |
| Radar | FuMO 23 di atas pengukur jarak | "kasur" radar dari iron bars di muka pengukur jarak foretop | |

### Warna (24 Mei 1941)
Kamuflase Baltik bergaris dan gelombang haluan palsu sudah dicat abu-abu di Norwegia sebelum operasi Rheinübung, jadi model memakai
skema abu-abu: badan kapal & superstruktur **light_gray_concrete** (Hellgrau), atap turret & platform **gray_concrete** (Dunkelgrau),
boot-topping **black_concrete** (Y=4), cat anti-fouling **red_terracotta** (Y 0–3), geladak kayu jati **birch_planks**, geladak baja
di haluan/buritan **smooth_stone**. Tanda pengenal udara di haluan/buritan (yang terlihat pada gambar referensi) **sengaja tidak
dibuat**: area itu dibiarkan geladak baja polos. Tidak ada simbol politik di model.

> Detail warna atap turret pada hari itu tidak seragam di berbagai sumber; model memakai abu-abu gelap.

### Sistem koordinat (lokal = koordinat di dalam file struktur)

```
        Z=0  (kosong; sisi kiri lambung PORT / utara ada di Z=1)
         |
X=0 -----+--------------------------------------------- X=125
buritan  |  Z=9 = garis tengah (centreline)              haluan (menghadap TIMUR, +X)
         |
        Z=18 (kosong; sisi kanan lambung STARBOARD / selatan ada di Z=17)

Y=0  lunas          Y=1  tank top (lantai dek bawah)    Y=2–4 dek bawah (ruang mesin, magasin)
Y=5  lantai dek tengah    Y=6–7 dek tengah (akomodasi, lorong)    Y=8 geladak utama (Y=9 tempat berdiri)
Y≤3  air laut       Y=12 boat deck / atap level 1        Y=16 atap level 2 / atap hangar
```
Koordinat dunia = **origin + lokal**. Origin = posisi blok kaki pemain saat membangun (X, Z) dan
`Y_lunas = garis_air − 3`.

### Tata letak memanjang (X)

| X | Bagian |
|---|---|
| 0–7 | buritan bulat, kemudi kembar, ruang mesin kemudi (steering gear) |
| 6–17 | tiga propeller dan poros |
| 21–29 | turret **Dora** (pusat X=25) |
| 29–37 | turret **Caesar** (pusat X=33, superfiring +2) |
| 38–43 | pos komando belakang + pengukur jarak 10,5 m |
| 44–52 | **hangar** utama, pintu besi di muka depan (X=52) |
| 48 | tiang utama (mainmast) di atas hangar, Y 17–28 |
| 55–56 | **katapel** lintas-geladak, Arado Ar 196 di atasnya |
| 62–70 | **cerobong** (pusat X=66) + platform lampu sorot Y=15 |
| 72–85 | level 2: ruang peta (X 73–77) + **anjungan navigasi** (X 79–84) + sayap anjungan Z 1–3 / 15–17 |
| 74–79 | menara depan (foretop) Y 17–19, pengukur jarak + radar Y 21–22, tiang depan X=74 |
| 86–91 | menara komando berlapis baja (conning tower) |
| 90–98 | turret **Bruno** (pusat X=94, superfiring +2) |
| 98–106 | turret **Anton** (pusat X=102) |
| 104–108 | pemecah ombak (breakwater) |
| 111–125 | haluan Atlantik, mesin jangkar, lubang jangkar, jangkar haluan |

Turret sekunder 15 cm: X≈84 (depan), X≈66 (tengah), X≈40 (belakang), di Z 1–3 dan 15–17.

### Sekat kedap air (interior)
Sekat melintang di X = 8, 19, 29, 38, 47, 62, 81, 90, 99, 108. Di dek tengah ada lorong samping 2 blok di sisi kiri dan kanan
sepanjang badan kapal, dengan pintu ke setiap kompartemen tengah.

---

## Fase 2–5 — Konstruksi

| Fase | Isi | Fungsi di generator |
|---|---|---|
| 2 Lambung | garis lambung parametrik: haluan dengan stem miring + flare, buritan bulat, bilge, sheer, lunas naik di buritan, bilge keel, scuttle (jendela bulat) | `half_width`, `build_hull` |
| 3 Geladak & superstruktur | deckhouse level 1 (X 38–89), level 2, anjungan + sayap, menara depan, conning tower, cerobong, hangar, pos komando belakang, tiang | `build_*_superstructure`, `build_funnel_and_hangar` |
| 4 Perlengkapan | 4 turret utama, 6 turret sekunder, AA 10,5 cm, 4 direktor SL-8, katapel + 2 Arado, sekoci, derek sekoci, mesin jangkar, pagar | `main_turret`, `sec_turret`, `aa_mount`, `director`, `arado`, `boat`, `crane`, `railings` |
| 5 Interior | dek bawah: 3 ruang turbin (X 48–61), 6 ketel (X 63–80), pembangkit listrik (X 39–46), magasin di sekitar barbet, ruang mesin kemudi; dek tengah: lorong, tempat tidur awak, meja makan; level 1: ruang komando; level 2: ruang peta & anjungan; menara depan | `interior`, `ladders_and_hatches` |

### Akses (semua bisa dijelajahi)
* **Geladak → dek tengah → dek bawah**: palka kayu (spruce trapdoor, dibuka dengan tangan) + tangga di X = 14, 34, 88, 104 (kedua sisi).
* **Ruang mesin & ketel**: dari pintu lorong dek tengah di X=54 dan X=71, turun lewat tangga.
* **Deckhouse**: pintu besi dengan tombol di kedua sisi di X=74 dan X=41 (Z=4 dan Z=14).
* **Ruang peta (level 2)**: tangga dari level 1 di (73, 9–12, 6) atau pintu besi dari boat deck di (72, 13, 11).
* **Anjungan**: dari ruang peta lewat pintu sekat (78, 13, 6); sayap anjungan lewat pintu samping (80, 13, 5/13).
* **Menara depan**: tangga (77, 13–19, 7) dan palka di atap (77, 20, 7).
* **Boat deck**: tangga luar di (60, 9–12, 3) dan (60, 9–12, 15). **Platform cerobong**: tangga (71, 13–15, 9).
* **Pos komando belakang**: tangga dalam (39, 9–16, 9) sampai atap.

---

## Fase 6 — Sistem redstone (non-tempur)

Semua rangkaian pendek dan lokal: **tuas → redstone dust di atas lampu**, paling banyak 12 lampu per tuas. Tidak memakai repeater,
clock, observer, atau piston, jadi tidak ada beban tick saat diam dan arah repeater tidak bisa salah. Kabel diletakkan terbuka di
lantai di depan tuasnya, sehingga area kabel itu sekaligus menjadi area perawatan.

| Sistem | Lokasi (lokal) | Kontrol | Cara kerja |
|---|---|---|---|
| **Panel listrik pusat** (penerangan utama) | ruang komando, panel di X=77, tuas di (78, 9, 6/9/11) | 3 tuas: LIGHTS PORT SIDE, MAIN LIGHTING, LIGHTS STBD SIDE | tiap tuas menyalakan 7 lampu lantai (X 79–85) |
| **Penerangan interior** | dek tengah, lorong kiri & kanan, 6 seksi per sisi | tuas di X = 16, 30, 44, 58, 72, 86 (Y=6, lajur luar lorong) | 12 lampu lantai per seksi; lampu Y=5 juga menerangi langit-langit dek bawah |
| **Lampu navigasi** | sayap anjungan: merah kiri (82, 13, 1), hijau kanan (82, 13, 17) | tuas di atas binnacle (82, 14, 9) | binnacle diberi daya kuat, dust menembus dinding anjungan ke kedua sayap |
| **Lampu sorot** | platform cerobong Y=16, lampu di X=61 & 71 | tuas (66, 16, 5) kiri, (66, 16, 13) kanan | satu tuas = 2 lampu sorot per sisi |
| **Indikator ruang mesin** | ruang turbin tengah, konsol (61, 2, 8/9/10) | tuas (60, 2, 8/9/10): PORT / CENTRE / STBD SHAFT | lampu di atas konsol menyala sesuai poros yang dipilih |
| **Alarm** | anjungan (80, 13, 11), ruang mesin (49, 2, 8), hangar (45, 13, 6) | tombol batu pada note block | note block di atas iron block (bunyi xylophone besi) |
| **Pintu fungsional** | deckhouse, ruang peta, hangar | tombol di kedua sisi pintu besi; hangar: tuas (53, 13, 9) di luar dan (51, 13, 9) di dalam | tuas memberi daya ke pilar di antara dua pintu hangar |
| **Palka** | semua jalur turun | tangan | spruce trapdoor |
| **Layar radar FuMO 23 berputar** | dinding ruang peta X=78, sel (13–15, 8–10) | tuas (77, 14, 11) ON/OFF | lihat catatan di bawah |

**Radar.** Layar 3×3 dengan sapuan berputar. Rangkaian redstone murni untuk ini butuh clock repeater yang terus berdetak, jadi
dibuat sebagai sistem hybrid: tuas redstone biasa dibaca oleh script (`leverAction`). Selama tuas ON, script menggeser satu sel
terang (verdant froglight) dan satu sel jejak (green concrete) setiap 4 tick. Saat OFF, interval dihentikan dan layar dikosongkan.
Status ON disimpan sehingga sapuan berlanjut setelah dunia dimuat ulang.

**Lift pesawat.** Bismarck **tidak punya** lift pesawat. Pesawat dipindahkan dari hangar ke katapel dengan rel dan derek. Sebagai gantinya
dibuat pintu hangar berdaya redstone dan dua derek sekoci/pesawat dekoratif.

**Turret** sepenuhnya dekoratif: tidak ada proyektil, TNT, dispenser, atau mekanisme peledak.

---

## Fase 7 — Arsitektur add-on & sistem penempatan

Mengikuti pola "Regional Airport Peak v2": Script API stabil `@minecraft/server` 2.11.0 (tanpa eksperimen), perintah kustom,
area dimuat per petak dengan ticking area, dan progres di action bar.

```
behavior_pack/
  manifest.json                         data + script module, dependency @minecraft/server 2.11.0
  pack_icon.png
  functions/build_bismarck.mcfunction   -> scriptevent bismarck:build_here auto
  functions/build_bismarck_here.mcfunction -> scriptevent bismarck:build_here manual
  scripts/main.js                       mesin penempatan, radar, registri kapal
  scripts/ship_data.js                  (dibuat generator) offset papan tanda, note block, radar
  structures/bismarck/kms_bismarck.mcstructure   kapal (ID: bismarck:kms_bismarck)
```
Resource pack **tidak dibuat** karena kapal hanya memakai blok vanilla. Folder kosong (textures, models) juga tidak dikemas.

### Alur `/bismarck:build_auto`
1. **Survei** footprint + margin 6 blok (138 × 31), sampel tiap 4 blok, dimuat per petak 64 blok:
   permukaan air tertinggi per kolom dan dasar padat (vegetasi diabaikan).
2. **Garis air**: jika ≥ 50 % kolom berair → modus permukaan air (laut/danau). Jika tidak → median tanah, lalu **kolam pelabuhan digali**.
3. **Persiapan per petak**: udara dari garis air +1 sampai di atas tiang; air dari 2 blok di bawah lunas sampai garis air (pengerukan);
   lubang/gua di bawah dasar kolam ditutup batu; **tanggul stone bricks** di cincin luar di mana pun air bisa tumpah (tanah lebih rendah dari garis air).
4. **Penempatan** `structureManager.place` di (origin.x, garis_air − 3, origin.z). Ruang di luar lambung disimpan sebagai *void*,
   sehingga air laut di sekitar kapal tetap utuh dan ruang interior di bawah air tetap kering.
5. **Pasca-penempatan**: 26 papan tanda bertulisan dan 3 note block + tombol alarm (blok dengan block entity dipasang oleh script).
6. Kapal dicatat di world dynamic property `bismarck:ships` (dipakai radar dan `/bismarck:remove`). Pemain dipindahkan ke geladak belakang.

`/bismarck:build` sama, tetapi garis air = blok di bawah kaki pemain (tanpa survei).

---

## Fase 8 — Validasi

`python3 source/build.py` menjalankan seluruh pemeriksaan, lalu mengemas:
* manifest: JSON valid, UUID v4 unik, satu modul script, entry ada, dependency hanya `@minecraft/server` 2.11.0, `min_engine_version` 1.26.60;
* semua file JSON bisa di-parse, ikon PNG valid;
* `.mcstructure`: dibaca ulang dengan parser NBT little-endian, ukuran 126×34×19, dua layer, indeks menunjuk palet;
* **102 entri palet blok dicocokkan dengan skema state blok Bedrock 1.26.60** (`source/data/block_schema_1.26.60.json`,
  diturunkan dari PrismarineJS minecraft-data); validator juga diuji menolak state yang salah;
* ID struktur di script = `bismarck:kms_bismarck`; function memanggil script;
* **self-test offline** `source/test/selftest.mjs` menjalankan `main.js` terhadap tiruan `@minecraft/server`: build di laut, radar ON/OFF,
  build di darat dengan tanggul, hapus kapal, batas volume fill ≤ 32768, ticking area dibersihkan;
* ZIP: CRC baik, `manifest.json` di tempat yang benar, tidak ada entri folder kosong, ekstensi `.mcpack` dan `.mcaddon`.

### Belum diuji di Minecraft
Add-on ini **belum diimpor atau dijalankan di klien Minecraft**. Hal yang hanya bisa dipastikan di game:
* rendering/arah beberapa blok berorientasi (pintu, tuas, tangga) — orientasi diturunkan dari pemetaan state Bedrock↔Java (GeyserMC/PrismarineJS) dan dicek konsisten di generator;
* perilaku redstone setelah struktur dimuat (dust akan menghitung ulang sinyal saat tuas pertama kali dipakai);
* kapasitas ticking area per perangkat dan performa di Android;
* tampilan teks papan tanda.

### Keterbatasan yang diketahui
* Haluan selalu menghadap **timur (+X)**; rotasi tidak didukung.
* Persiapan lokasi bersifat **merusak** di area 138 × 31: jangan dipakai di atas bangunan/base yang ingin disimpan.
* Superstruktur sedikit ditinggikan karena setiap dek yang bisa dimasuki butuh 3 blok (lantai + 2 udara), padahal satu dek kapal asli (~2,5 m) hanya 1,25 blok pada skala 1:2.
* Senjata AA kecil (3,7 cm / 2 cm), tali-temali, dan antena tidak dimodelkan karena lebih kecil dari satu blok.
* Butuh Minecraft Bedrock **1.26.60 atau lebih baru** (Script API 2.11.0 dan blok concrete slab/stairs). Cadangan tanpa script:
  `/structure load bismarck:kms_bismarck ~ ~-4 ~` (tanpa persiapan laut, papan tanda, dan alarm).
