# Silicon Frontier — rancangan update berikutnya

Dokumen rancangan saja, belum ada yang dikerjakan. Urutan prioritas ada di bagian akhir.

Model yang sudah ada (77): gedung (HQ 3 level, lab, pabrik, studio, expo, datacenter kecil/besar, pembangkit, rival tower), 7 pekerja, produk (CPU, GPU, RAM, SSD, baterai, board, HP, laptop, OS, akselerator AI), prop kantor/pabrik, lingkungan kota.

## 1. Model 3D yang perlu ditambah

Prinsip: setiap model baru harus mengubah **apa yang pemain lihat tentang keputusannya**, bukan hanya dekorasi. Gaya tetap low-poly flat, satu palet, sesuai kit Blender yang ada (`Tools/Blender`).

### A. Dunia hidup (membuat kampus terasa hidup)
| Model | Alasan | Tris |
|---|---|---|
| Karyawan dengan animasi kerja (ketik, rapat, istirahat, berlari saat deadline) | Sekarang pekerja hanya jalan; animasi memberi sinyal moral/kelelahan tim | 800 |
| Kafe/kantin + vending | Tempat istirahat, naikkan morale, titik berkumpul | 700 |
| Gym/ruang santai, ruang tidur (pod) | Fasilitas moral & burnout yang terlihat | 600 |
| Drone antar paket + truk kontainer | Rantai pasok terlihat (stok masuk/keluar) | 500 |
| Billboard produk / layar iklan di kota | Kampanye iklan terlihat di dunia, bukan angka | 400 |
| Antrean toko saat peluncuran | Hype yang bisa dilihat | 300 + crowd |
| Mobil/bus yang sudah ada diberi variasi warna dan logo perusahaan | Murah, sudah ada modelnya | 0 baru |

### B. Industri dan rantai pasok
| Model | Alasan |
|---|---|
| Fab wafer (cleanroom) + kristal silikon | Pemain yang memilih membuat chip sendiri punya bangunan sendiri |
| Gudang otomatis + AGV | Kapasitas gudang jadi mekanik nyata |
| Tambang/pemurnian langka (litium, kobalt) | Risiko pasokan & geopolitik terlihat |
| Pelabuhan, bandara kargo | Ekspor ke wilayah baru, latensi/pasar regional |
| Kapal kontainer, pesawat kargo (animasi lewat peta) | Pengiriman internasional |
| Pusat perakitan HP/laptop (lini produksi beda dari chip) | Setiap kategori punya pabrik yang terlihat berbeda |

### C. Ekosistem AI dan platform
| Model | Alasan |
|---|---|
| Kampus AI dengan klaster GPU di dalam (rak berlampu sesuai utilisasi) | Datacenter yang sekarang statis jadi cermin beban nyata |
| Menara pendingin/liquid cooling, panel baterai raksasa | Pilihan daya & pendinginan terlihat |
| Stan expo dan panggung keynote | Peluncuran model/OS punya momen visual |
| Perangkat ekosistem: jam tangan, earbuds, tablet, kacamata AR, router, mobil | Pasar baru kategori produk, dan perangkat Gulugulu vs milikmu berdampingan |
| Toko aplikasi (storefront) dan pusat pengembang | Ekosistem OS: pemain melihat developer mengantre |
| Satelit/ground station | Fase akhir: jaringan sendiri |

### D. Rival, Gulugulu, netizen
| Model | Alasan |
|---|---|
| Menara Gulugulu raksasa + campus multi-sektor, tumbuh sesuai pangsa | Ancaman yang terlihat dari kejauhan |
| Gedung regulator/pengadilan | Kasus antitrust punya tempat |
| Demo/demonstran netizen (kerumunan kecil dengan plakat) di depan HQ saat boikot, konfeti saat viral | Kampanye netizen jadi pengalaman visual, bukan hanya meter |
| Papan skor peringkat di tengah kota | Rank 8 kategori terlihat |

### E. Produk (kualitas tampilan di layar desain)
- Varian per generasi (HP lipat, laptop tipis, GPU dengan 2/3 kipas) supaya pilihan desain terlihat di model.
- Chip die-shot ala wafer untuk layar peneliti.
- Paket kotak retail per produk (layar unboxing saat peluncuran).

**Anggaran:** karakter 800 tris, bangunan 1.5–3k, prop 300–800, model hero (datacenter besar) sampai 16k. Total target tambahan ±45 model.

## 2. Mekanisme yang perlu ditambah

Yang sudah ada: riset, desain produk, pabrik, pasar regional, AI (scaling law, datacenter, model line), Gulugulu, netizen, rating, goals, sandbox.

### Yang paling terasa kurang
1. **Tutorial/onboarding 10 menit**: kampanye pembuka terpandu (produk pertama → jual → riset → hire). Tanpa ini pemain baru tersesat di layar penuh angka.
2. **Kontrak jangka panjang berulang** (OEM tahunan, kontrak pemerintah) agar arus kas bisa direncanakan, dengan penalti jika pasokan gagal.
3. **Skenario dan era**: kampanye bertema (Era PC 1995, Era Mobile 2007, Era AI 2022) dengan target dan musuh berbeda, supaya replay beda tiap kali.
4. **Event yang memengaruhi rival** (bencana pabrik, embargo, bocor desain) dan juga peluang untuk pemain.
5. **Rantai pasok nyata**: bahan baku, pemasok, bencana (gempa, banjir), embargo; pilihan single-source vs multi-source.
6. **Tim dan budaya**: kelelahan, serikat, rekrut dari rival, kandidat dengan sifat; morale terlihat di model karyawan.
7. **Pendanaan**: seed → seri A/B → IPO → buyback, investor punya tuntutan; kehilangan kendali = ancaman nyata.
8. **Hukum dan etika**: paten (lisensi, troll), privasi data, regulasi AI per wilayah (melarang model tertentu).
9. **Mod/penyimpanan awan opsional**: bagikan desain produk lewat kode.
10. **Beta tester TECHPULSE dan roadmap publik**: janji yang ditagih netizen (menambah risiko/reward komunitas).
11. **Lokalisasi Indonesia + Inggris** (teks sudah dipusatkan di kode, tapi belum di tabel string).

### Keseimbangan
- Satu kalibrasi lintas sistem: boikot netizen vs revolusi AI vs fee Gulugulu supaya tidak ada satu jalur yang selalu menang.
- Tingkat kesulitan: Santai / Normal / Brutal (parameter rival, bukan hanya angka kas awal).

## 3. Pengalaman pengguna dan rasa senang

### UX (kejelasan)
- **Satu layar utama dengan tiga lapisan info**: (1) status satu kalimat ("Kas cukup 8 bulan, 1 produk menunggu keputusan"), (2) tindakan berikutnya yang disarankan, (3) detail di sheet. Sekarang detail terlalu cepat muncul.
- **Notifikasi bertingkat**: kritis (kas, recall), penting (rival, event), santai (komentar). Yang santai masuk feed, bukan popup.
- **Pembaca kasus**: tiap angka bisa disentuh lama untuk "kenapa" (misal pangsa turun karena apa).
- **Layout landscape sungguhan**: sheet kiri-kanan sudah ada; perlu uji di 16:9, 20:9, tablet, dan mode lipat.
- **Undo ringan** untuk keputusan murah (harga, target produksi) selama jeda hari yang sama.
- **Penghemat baterai**: 30 fps, kampus sleep saat sheet terbuka.
- **Aksesibilitas**: ukuran teks 3 level, mode warna aman buta warna, haptik opsional.

### Kegembiraan (momen senang)
- **Momen peluncuran**: keynote singkat (kamera ke panggung, produk berputar, tepuk tangan), angka penjualan pertama muncul seperti hitung suara.
- **Unboxing 5 detik**: produk baru berputar di layar dengan kotak, bintang rating langsung terlihat.
- **Konfeti dan momen lucu** saat rekor: pertama kali 1 juta unit, peringkat #1, IPO, model AI kalahkan Gulugulu.
- **Karakter**: CEO Gulugulu dengan avatar dan kutipan; netizen dengan username berulang dan "komentator tetap" yang kamu kenali.
- **Mikro-animasi**: koin naik dari gedung saat profit, asap dari pabrik saat produksi penuh, lampu gedung menyala per karyawan.
- **Audio yang bereaksi**: musik berubah per era dan kondisi (tenang saat aman, tegang saat kas tipis, megah saat peluncuran), stinger berbeda per jenis keberhasilan.
- **Koleksi**: museum produk (semua produk yang pernah kamu buat, berputar), trofi, buku sejarah industri otomatis.
- **Ringkasan tahunan** ala "Wrapped": produk terlaris, rival terbesar, momen netizen terlucu, grafik pangsa.
- **Mode foto**: kamera bebas di kampus, simpan screenshot.

## 4. Urutan yang disarankan

| Tahap | Isi | Alasan |
|---|---|---|
| 1 | Tutorial, ringkasan 1-kalimat di hub, notifikasi bertingkat, uji layout landscape, fix teks terpotong | Pemain baru bertahan |
| 2 | Momen peluncuran + unboxing, animasi karyawan, demonstran/konfeti netizen, billboard | Rasa senang terbesar per usaha |
| 3 | Kontrak berulang, rantai pasok, pendanaan/IPO | Kedalaman strategi |
| 4 | Model industri (fab, pelabuhan, tambang), perangkat ekosistem, toko aplikasi | Dunia lebih kaya |
| 5 | Era/skenario, lokalisasi, mode foto, tahunan "Wrapped" | Replay value dan jangkauan |

## 5. Risiko yang perlu diketahui
- 45 model baru = banyak tris; layar HP kelas menengah butuh LOD dan batas jumlah objek.
- Banyak sistem berinteraksi (netizen, rating, Gulugulu, AI); tiap penambahan butuh skenario tes baru di `AiCheck`.
- Gemini live belum pernah diverifikasi di lingkungan ini; semua jalur AI harus tetap jalan offline.
