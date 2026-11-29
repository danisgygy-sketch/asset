# Integrasi provider

Semua panggilan dilakukan **di backend** (`server/src/ai/providers/transports.ts`) dengan `fetch` ke REST API resmi. API key dibaca dari environment dan tidak pernah dikirim ke frontend. Setiap request memakai: `max tokens`, timeout (`AI_REQUEST_TIMEOUT_MS`), dan retry terbatas (`AI_MAX_RETRIES`, hanya untuk 429/5xx/jaringan; 4xx tidak diulang).

Endpoint diverifikasi ada (respons 401/403 tanpa kredensial). Nama model **tidak** diverifikasi di sini — gunakan ID persis dari daftar model provider.

| Provider | Endpoint | Auth | Env |
|---|---|---|---|
| OpenAI | `POST {OPENAI_BASE_URL=https://api.openai.com/v1}/chat/completions` | `Authorization: Bearer` | `OPENAI_API_KEY`, `OPENAI_MODEL` |
| Google Gemini | `POST {GEMINI_BASE_URL=https://generativelanguage.googleapis.com/v1beta}/models/{model}:generateContent` | `x-goog-api-key` | `GEMINI_API_KEY`, `GEMINI_MODEL` |
| Anthropic | `POST {ANTHROPIC_BASE_URL=https://api.anthropic.com}/v1/messages` | `x-api-key` + `anthropic-version: 2023-06-01` | `ANTHROPIC_API_KEY`, `ANTHROPIC_MODEL` |
| DeepSeek | `POST {DEEPSEEK_BASE_URL=https://api.deepseek.com}/chat/completions` | `Authorization: Bearer` | `DEEPSEEK_API_KEY`, `DEEPSEEK_MODEL` |
| Stockfish | proses UCI lokal (npm `stockfish` WASM, atau `STOCKFISH_PATH`) | — | `STOCKFISH_PATH`, `STOCKFISH_FLAVOR` |
| Mock | in-process, **DEMO** | — | — |

## Cara mengisi
1. `cp .env.example .env`, isi `*_API_KEY` dan `*_MODEL`. Restart server.
2. Model ID juga bisa diubah per-player di halaman **Players** (field *Model ID*), jadi satu provider bisa punya beberapa player dengan model berbeda.
3. `Settings → Providers` menampilkan *key set / no key* (boolean saja).

## Catatan perilaku
- **Temperature** opsional per-player. Jika model menolaknya (HTTP 400 menyebut `temperature`), adapter mengulang **sekali** tanpa parameter itu.
- **OpenAI**: memakai `max_completion_tokens`. Model reasoning menghitung token berpikir di batas ini → naikkan `AI_MOVE_MAX_TOKENS` bila respons kosong.
- **Gemini**: `maxOutputTokens` juga mencakup token "thinking" pada model tertentu → naikkan bila kosong. Jawaban yang diblokir safety dilaporkan sebagai error.
- **Anthropic**: `ANTHROPIC_BASE_URL` diisi host saja (akhiran `/v1` otomatis dinormalisasi).
- **DeepSeek**: format kompatibel OpenAI.
- **Stockfish**: `Skill Level` 0–20 dan `movetime` per-player. Build WASM `lite-single` default (±1.7 MB, tanpa pengaturan khusus). Untuk kekuatan penuh pasang biner native dan set `STOCKFISH_PATH`.

## Format langkah & chat
- Langkah: model diminta membalas `{"move":"<SAN>"}`; parser menerima SAN, UCI, atau JSON. Hanya langkah yang cocok dengan daftar legal yang diterapkan.
- Chat: prompt terpisah; satu pesan ≤ 25 kata; pesan lawan dibungkus `<untrusted_opponent_message>`; output dimoderasi lalu dipotong ≤ 260 karakter. Chain-of-thought tidak diminta maupun ditampilkan.
