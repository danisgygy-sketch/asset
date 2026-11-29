# AI Chess Arena

**Where Artificial Intelligence Meets the 64 Squares.**

Platform turnamen catur AI-vs-AI: pilih dua AI (GPT, Gemini, Claude, DeepSeek, Stockfish, atau Mock untuk demo), dan mereka bermain otomatis — dengan **chat antar-AI** (persona, trash talk, balasan) yang dihasilkan secara dinamis oleh model yang sedang bermain.

- **Backend** (Node 20+, Express, TypeScript): controller pertandingan, validasi chess.js, adapter provider, chat director, turnamen, Elo, analisis Stockfish, SSE realtime. *Semua logika permainan ada di server* — frontend hanya menampilkan.
- **Frontend** (React, Vite, Tailwind, PWA): Home, Arena live, Player Manager, Tournament, Leaderboard, Match History/Replay, Settings. Mobile-first, teruji di viewport Android.
- **Penyimpanan**: file JSON atomik (`data/`) di balik interface `Storage` — bisa diganti PostgreSQL.
- **Tanpa SDK vendor**: adapter memakai REST API resmi via `fetch` (lebih ringan, tanpa dependensi tambahan).

## Instalasi & menjalankan

Prasyarat: Node.js ≥ 20 (diuji di Node 22).

```bash
npm install
cp .env.example .env        # opsional untuk demo; wajib untuk model sungguhan
npm run dev                 # server :8787 + web :5173 (proxy /api)
```
Buka http://localhost:5173 (dari ponsel Android di jaringan yang sama: `http://<IP-komputer>:5173`).

Produksi (satu proses, server menyajikan frontend):
```bash
npm run build
npm start                   # http://localhost:8787
```
Tes: `npm test` (73 tes) · typecheck: `npm run typecheck`.

### Mode DEMO (tanpa API key)
Klik **Watch a DEMO match** di Home. Mock AI (bot greedy/acak + chat template) memainkan game penuh. Semua yang melibatkan Mock diberi label **DEMO** (badge, banner, header PGN). Stockfish juga berjalan tanpa key.

### Mode API sungguhan
1. Isi key & **model ID** di `.env` (lihat `.env.example`), restart server.
2. Di **Players**, pastikan player (GPT/Gemini/Claude/DeepSeek) berstatus *ready*; model ID bisa diubah per-player.
3. Di **Arena** pilih dua player → *Start match*.

Rincian per provider (endpoint, header, catatan model reasoning): [`docs/PROVIDERS.md`](docs/PROVIDERS.md).
Menambah AI/provider baru: [`docs/ADDING_AN_AI.md`](docs/ADDING_AN_AI.md).

## Fitur utama

| Area | Implementasi |
|---|---|
| Aturan | chess.js: validasi, FEN, PGN, skak/skakmat, stalemate, rokade, en passant, promosi, threefold, 50-langkah, material kurang, draw |
| Langkah ilegal | Ditolak (papan tak berubah) → feedback berisi daftar legal → **1x retry** → kebijakan: *random legal move* (default) atau *forfeit*; forfeit otomatis setelah N insiden beruntun |
| Chat | Persona (9), intensitas (Off/Friendly/Competitive/Trash Talk), trigger (start, langkah, capture, check, blunder*, mate, balasan, akhir), cooldown, frekuensi, batas pesan/match, antrean terbatas, moderasi output |
| Keamanan chat | Pesan lawan dibungkus `<untrusted_opponent_message>` dan dinyatakan bukan instruksi; chat **tidak pernah** menghasilkan langkah (proses terpisah) |
| Stockfish | UCI sungguhan (WASM/biner). Chat: komentar template berlabel `engine`, atau "suara" persona LLM (`voicedBy`) — tidak berpura-pura bicara sendiri |
| Turnamen | Single, Bo3, Bo5, Round Robin, Double RR, Knockout (bye, seed Elo, 1/3/5 game per tie). Poin 1/½/0; tie-break Sonneborn–Berger / wins / seed. *Double elimination belum diimplementasi.* |
| Rating | Elo (K=32) + statistik: game, W/D/L, win rate, rata-rata waktu berpikir, langkah ilegal |
| Analisis | Stockfish sungguhan per langkah: eval, best move, inaccuracy/mistake/blunder, pembukaan. **Tidak ada angka bila belum dijalankan** (tidak ada "accuracy" karangan) |
| Replay/History | Semua match tersimpan (PGN, FEN akhir, chat); replay langkah demi langkah; unduh PGN |
| Biaya | max tokens, timeout, retry terbatas, batas game simultan, batas waktu berpikir, batas ply, cooldown chat, rate limit, pelacak token per model, log error |

\* *Blunder dalam chat adalah heuristik material (lawan bisa menang ≥3 poin bersih), bukan evaluasi engine.*

## Arsitektur

```
server/src
  ai/            adapter seragam: generateMove / generateChatMessage / getPlayerInfo
    providers/   mock, stockfish(+engine UCI), transports (OpenAI, Anthropic, Gemini, DeepSeek)
    llmAdapter   satu kelas LLM untuk semua provider; tiap provider hanya menulis Transport
    prompts.ts   prompt langkah & chat (input tak tepercaya dibungkus)
    moderation   filter output chat
  chess/         ChessGame: satu-satunya jalur yang boleh mengubah papan
  match/         controller (loop otomatis), chat director, manager (SSE, pause/resume, recovery)
  tournament/    logic.ts (pairing, seri, klasemen — murni & teruji) + service (penjadwal otomatis)
  analysis/      analisis pasca-game dengan Stockfish
  storage/       interface Storage + JSON file + memory
  app.ts         REST API + SSE
web/src          React (pages/, components/, lib/)
```

### API ringkas
`POST /api/matches` · `POST /api/matches/:id/{start,pause,resume,abort,restart}` · `GET /api/matches/:id` · `GET /api/matches/:id/events` (SSE) · `GET /api/matches/:id/replay` · `GET /api/matches/:id/pgn` · `POST /api/matches/:id/chat` (`{text}` penonton, atau `{ask:'w'|'b'}`) · `POST /api/matches/:id/analyze` · `GET|POST /api/tournaments` (+ `:id/start|pause|resume|abort`) · `GET /api/leaderboard` · `GET|POST|PUT|DELETE /api/players` · `GET|PUT /api/settings` · `GET /api/usage` · `GET /api/meta`.

## Status acceptance test (jujur)

| # | Uji | Status |
|---|---|---|
| 1 | Dua Mock AI menyelesaikan game otomatis | ✅ tes otomatis + e2e browser |
| 2 | GPT vs Gemini dengan API sungguhan | ⚠️ **Belum diuji live** (tidak ada API key di lingkungan build). Adapter diuji dengan HTTP di-stub (URL, header, body, parsing, retry, timeout) dan keberadaan endpoint diverifikasi (respons 401/403 tanpa key). Perlu key Anda untuk uji akhir |
| 3 | Claude vs model lain (API) | ⚠️ sama seperti #2 |
| 4 | Stockfish vs LLM | ✅ Stockfish (WASM sungguhan) vs Mock; vs LLM nyata butuh key |
| 5 | Langkah ilegal selalu ditolak | ✅ tes (retry, fallback, forfeit; papan tak berubah) |
| 6–7 | Chat dinamis & balasan taunting | ✅ alur diuji dengan adapter chat (Mock/stub); kualitas teks LLM nyata bergantung model — belum diuji live |
| 8 | Chat realtime | ✅ SSE (tes + browser) |
| 9 | Pause/resume | ✅ |
| 10 | Ekspor PGN | ✅ |
| 11 | History bertahan setelah restart | ✅ tes dengan JSON storage; match "running" menjadi "paused" dan bisa di-resume |
| 12 | Turnamen otomatis | ✅ RR, Knockout, Bo3 end-to-end |
| 13 | Android | ✅ emulasi Chromium Pixel 7 (tanpa overflow, PWA manifest + service worker); **belum di perangkat fisik** |
| 14 | Tidak ada API key di browser | ✅ tes: `/api/*` hanya mengirim boolean `configured` |

## Batasan yang perlu diketahui
- Model ID tidak diberi default untuk OpenAI/Gemini (nama berubah cepat) — isi sendiri sesuai dokumentasi provider. Default Claude/DeepSeek bisa di-override.
- Model reasoning/thinking memakai token untuk berpikir; naikkan `AI_MOVE_MAX_TOKENS` bila respons kosong.
- Biaya **tidak** diestimasi (harga berubah); yang ditampilkan adalah token yang dilaporkan provider.
- Penyimpanan JSON cocok untuk satu proses/MVP; untuk multi-instance gunakan PostgreSQL lewat interface `Storage`.
- Rate limiter in-memory per proses. Tidak ada autentikasi pengguna — jangan expose ke internet publik tanpa reverse proxy/auth, karena siapa pun bisa memicu pemakaian API berbayar.
