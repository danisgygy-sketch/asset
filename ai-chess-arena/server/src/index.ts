import { config } from './config.js';
import { createContext } from './context.js';
import { createApp } from './app.js';
import { JsonFileStorage } from './storage/jsonFile.js';
import { enginePool } from './ai/providers/stockfishEngine.js';
import { logger } from './util/logger.js';

const storage = new JsonFileStorage(config.dataDir);
const ctx = await createContext(storage);
const app = createApp(ctx);
const server = app.listen(config.port, () => {
  logger.info('server', `AI Chess Arena berjalan di http://localhost:${config.port} (data: ${config.dataDir})`);
  const configured = (['openai', 'gemini', 'anthropic', 'deepseek'] as const).filter((p) => config.providers[p].apiKey);
  logger.info('server', `Provider API aktif: ${configured.join(', ') || 'tidak ada (mode DEMO/Stockfish saja)'}`);
});

async function shutdown() {
  logger.info('server', 'shutting down…');
  await ctx.matches.shutdown().catch(() => {});
  enginePool.shutdown();
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 3000).unref();
}
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
