import { config } from '../config.js';
import type { PlayerConfig, PlayerInfo, ProviderId } from '../types.js';
import type { UsageTracker } from '../util/usage.js';
import { chatPrompt, movePrompt } from './prompts.js';
import { ProviderError, type AIAdapter, type ChatContext, type ChatResult, type MoveContext, type MoveResult, type TokenUsage } from './types.js';

export interface CompleteRequest {
  modelId: string; system: string; user: string; maxTokens: number;
  temperature?: number; timeoutMs: number; signal: AbortSignal;
}
export interface CompleteResponse { text: string; usage?: TokenUsage }

/** Transport = satu-satunya bagian spesifik provider. Menambah provider LLM baru = tulis satu Transport. */
export interface LLMTransport {
  readonly provider: Exclude<ProviderId, 'mock' | 'stockfish'>;
  readonly label: string;
  hasKey(): boolean;
  complete(req: CompleteRequest): Promise<CompleteResponse>;
}

export class LLMAdapter implements AIAdapter {
  constructor(private transport: LLMTransport, private usage?: UsageTracker, private defaultModel = '') {}
  get provider() { return this.transport.provider; }

  private modelOf(p: PlayerConfig) { return p.modelId || this.defaultModel; }

  availability(player?: PlayerConfig) {
    if (!this.transport.hasKey()) return { ok: false, reason: `API key ${this.transport.label} belum diisi di .env backend` };
    if (player && !this.modelOf(player)) return { ok: false, reason: 'Model ID belum dikonfigurasi' };
    return { ok: true };
  }

  getPlayerInfo(p: PlayerConfig): PlayerInfo {
    return { name: p.name, provider: p.provider, modelId: this.modelOf(p), persona: p.persona, playStyle: p.playStyle, isLLM: true, isDemo: false, canChat: p.chatEnabled, label: `${p.name} (${this.transport.label} · ${this.modelOf(p) || 'no model'})` };
  }

  private async call(p: PlayerConfig, system: string, user: string, maxTokens: number, timeoutMs: number, signal: AbortSignal) {
    const modelId = this.modelOf(p);
    try {
      const r = await this.transport.complete({ modelId, system, user, maxTokens, temperature: p.temperature, timeoutMs, signal });
      this.usage?.record(this.provider, modelId, r.usage ?? {});
      return r;
    } catch (e: any) {
      this.usage?.recordError(this.provider, modelId, e?.message ?? String(e));
      throw e;
    }
  }

  async generateMove(ctx: MoveContext): Promise<MoveResult> {
    const { system, user } = movePrompt(ctx);
    const maxTokens = ctx.player.maxTokens ?? config.limits.moveMaxTokens;
    const r = await this.call(ctx.player, system, user, maxTokens, Math.min(ctx.timeoutMs, config.limits.requestTimeoutMs), ctx.signal);
    if (!r.text.trim()) throw new ProviderError('Model mengembalikan respons kosong (coba naikkan AI_MOVE_MAX_TOKENS untuk model reasoning)');
    return { move: r.text, usage: r.usage };
  }

  async generateChatMessage(ctx: ChatContext): Promise<ChatResult> {
    const { system, user } = chatPrompt(ctx);
    const r = await this.call(ctx.speaker, system, user, Math.min(ctx.speaker.maxTokens ?? config.limits.chatMaxTokens, config.limits.chatMaxTokens), Math.min(ctx.timeoutMs, config.limits.requestTimeoutMs), ctx.signal);
    return { text: r.text, usage: r.usage, source: 'llm' };
  }
}

/** Beberapa model menolak parameter `temperature`. Coba ulang SEKALI tanpa parameter itu. */
export const rejectsTemperature = (e: unknown) => e instanceof ProviderError && e.status === 400 && /temperature/i.test(e.message);
