# Menambah AI

## A. Player baru dengan provider yang ada (tanpa kode)
Halaman **Players → + Add AI**: nama, provider, model ID, persona, gaya bermain, temperature, max tokens, chat on/off. Atau `POST /api/players`.

## B. Provider LLM baru (satu file)
Implementasikan `LLMTransport` (`server/src/ai/llmAdapter.ts`) — hanya satu fungsi `complete()` yang memanggil API provider:

```ts
export class MistralTransport implements LLMTransport {
  readonly provider = 'mistral' as const; readonly label = 'Mistral';
  hasKey() { return !!process.env.MISTRAL_API_KEY; }
  async complete(r: CompleteRequest): Promise<CompleteResponse> {
    const j = await postJson<any>({ url: 'https://api.mistral.ai/v1/chat/completions',
      headers: { authorization: `Bearer ${process.env.MISTRAL_API_KEY}` },
      body: { model: r.modelId, max_tokens: r.maxTokens, messages: [{ role: 'system', content: r.system }, { role: 'user', content: r.user }] },
      timeoutMs: r.timeoutMs, signal: r.signal, maxRetries: 1 });
    return { text: j.choices?.[0]?.message?.content ?? '', usage: { inputTokens: j.usage?.prompt_tokens, outputTokens: j.usage?.completion_tokens } };
  }
}
```
Lalu:
1. Tambahkan `'mistral'` ke `ProviderId` (`server/src/types.ts`) dan `PROVIDERS` (`players.ts`) / daftar di `app.ts` (`/api/meta`) / `PROVIDER_LABEL` di web.
2. Daftarkan di `createDefaultRegistry` (`ai/registry.ts`): `.register(new LLMAdapter(new MistralTransport(), usage))`.
3. Tambahkan variabel env di `config.ts` dan `.env.example`.

Game controller, chat director, turnamen, dan UI **tidak perlu diubah**: mereka hanya bicara dengan interface `AIAdapter`.

## C. Adapter non-LLM (engine lain)
Implementasikan `AIAdapter` langsung (lihat `providers/stockfish.ts`): `availability()`, `getPlayerInfo()`, `generateMove()` (kembalikan SAN/UCI; controller yang memvalidasi), `generateChatMessage()` (boleh komentar template — beri `source: 'engine-canned'` agar UI melabelinya, jangan berpura-pura sebagai bahasa alami).

## Tes
Tambahkan tes adapter dengan `vi.stubGlobal('fetch', …)` seperti di `server/test/adapters.test.ts`.
