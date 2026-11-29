import type { Storage } from '../storage/storage.js';
import type { ProviderId } from '../types.js';

export interface UsageRow { provider: ProviderId; modelId: string; requests: number; inputTokens: number; outputTokens: number; errors: number; lastError?: string; lastUsedAt?: number }

/** Pelacak pemakaian API (token dilaporkan provider; biaya TIDAK diestimasi karena harga berubah-ubah). */
export class UsageTracker {
  private rows = new Map<string, UsageRow>();
  private dirty = false;
  constructor(private storage?: Storage) {}
  async load() {
    if (!this.storage) return;
    const all = await this.storage.list<UsageRow>('usage');
    for (const r of all) this.rows.set(`${r.provider}:${r.modelId}`, r);
  }
  private row(provider: ProviderId, modelId: string) {
    const k = `${provider}:${modelId}`;
    let r = this.rows.get(k);
    if (!r) this.rows.set(k, (r = { provider, modelId, requests: 0, inputTokens: 0, outputTokens: 0, errors: 0 }));
    return r;
  }
  record(provider: ProviderId, modelId: string, u: { inputTokens?: number; outputTokens?: number }) {
    const r = this.row(provider, modelId);
    r.requests++; r.inputTokens += u.inputTokens ?? 0; r.outputTokens += u.outputTokens ?? 0; r.lastUsedAt = Date.now();
    this.flush(r);
  }
  recordError(provider: ProviderId, modelId: string, msg: string) {
    const r = this.row(provider, modelId); r.errors++; r.lastError = msg.slice(0, 300); this.flush(r);
  }
  private flush(r: UsageRow) {
    this.dirty = true;
    this.storage?.put('usage', `${r.provider}:${r.modelId}`, r).catch(() => {});
  }
  all() { return [...this.rows.values()]; }
}
