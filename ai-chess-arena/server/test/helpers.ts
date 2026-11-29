import { createContext, type Context } from '../src/context.js';
import { createDefaultRegistry, AdapterRegistry } from '../src/ai/registry.js';
import { MemoryStorage, type Storage } from '../src/storage/storage.js';
import type { AIAdapter } from '../src/ai/types.js';

export async function makeCtx(opts: { storage?: Storage; registry?: AdapterRegistry; override?: AIAdapter[] } = {}): Promise<Context> {
  const registry = opts.registry ?? createDefaultRegistry();
  for (const a of opts.override ?? []) registry.register(a);
  const ctx = await createContext(opts.storage ?? new MemoryStorage(), registry);
  ctx.matches.chatRng = () => 0;     // selalu bicara bila diizinkan
  await ctx.settings.update({ defaultSpeedMs: 0, maxPlies: 60, chat: { intensity: 'competitive', frequency: 1, cooldownMs: 0, maxMessages: 40 } });
  return ctx;
}
export const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));
