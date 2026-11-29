import { createDefaultRegistry, type AdapterRegistry } from './ai/registry.js';
import { MatchManager } from './match/manager.js';
import { PlayerService } from './players.js';
import { SettingsService } from './settings.js';
import type { Storage } from './storage/storage.js';
import { TournamentService } from './tournament/service.js';
import { UsageTracker } from './util/usage.js';

export interface Context {
  storage: Storage; registry: AdapterRegistry; usage: UsageTracker;
  players: PlayerService; settings: SettingsService; matches: MatchManager; tournaments: TournamentService;
}

export async function createContext(storage: Storage, registry?: AdapterRegistry): Promise<Context> {
  const usage = new UsageTracker(storage);
  await usage.load();
  const reg = registry ?? createDefaultRegistry(usage);
  const players = new PlayerService(storage, reg);
  await players.init();
  const settings = new SettingsService(storage);
  await settings.load();
  const matches = new MatchManager(storage, reg, players, settings);
  await matches.init();
  const tournaments = new TournamentService(storage, matches, players);
  await tournaments.init();
  return { storage, registry: reg, usage, players, settings, matches, tournaments };
}
