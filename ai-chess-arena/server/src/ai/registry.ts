import type { PlayerConfig, ProviderId } from '../types.js';
import type { UsageTracker } from '../util/usage.js';
import { config } from '../config.js';
import { LLMAdapter } from './llmAdapter.js';
import { MockAdapter } from './providers/mock.js';
import { StockfishAdapter } from './providers/stockfish.js';
import { AnthropicTransport, DeepSeekTransport, GeminiTransport, OpenAITransport } from './providers/transports.js';
import type { AIAdapter } from './types.js';

export class AdapterRegistry {
  private map = new Map<ProviderId, AIAdapter>();
  register(a: AIAdapter) { this.map.set(a.provider, a); return this; }
  get(p: ProviderId): AIAdapter {
    const a = this.map.get(p);
    if (!a) throw new Error(`Provider tidak dikenal: ${p}`);
    return a;
  }
  has(p: ProviderId) { return this.map.has(p); }
  providers() { return [...this.map.keys()]; }
  availability(player: PlayerConfig) { return this.get(player.provider).availability(player); }
}

export function createDefaultRegistry(usage?: UsageTracker): AdapterRegistry {
  const P = config.providers;
  return new AdapterRegistry()
    .register(new MockAdapter())
    .register(new StockfishAdapter())
    .register(new LLMAdapter(new OpenAITransport(), usage, P.openai.defaultModel))
    .register(new LLMAdapter(new GeminiTransport(), usage, P.gemini.defaultModel))
    .register(new LLMAdapter(new AnthropicTransport(), usage, P.anthropic.defaultModel))
    .register(new LLMAdapter(new DeepSeekTransport(), usage, P.deepseek.defaultModel));
}
