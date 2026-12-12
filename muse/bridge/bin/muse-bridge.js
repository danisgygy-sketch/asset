#!/usr/bin/env node
// muse-bridge            run the MCP server on stdio (what your AI client launches)
// muse-bridge pair <token> [--port N]   save the pairing token shown in Muse → AI agent
// muse-bridge doctor     check that Muse is reachable with the saved token
import { AppClient, DEFAULT_PORT, loadConfig, saveConfig } from '../lib/app-client.js';
import { runStdio } from '../lib/server.js';

const [cmd, ...rest] = process.argv.slice(2);

async function doctor() {
  const cfg = loadConfig();
  const client = new AppClient({ ...cfg, timeoutMs: 5000 });
  try {
    const w = await client.connect();
    const r = await client.call('projects_list');
    console.log(`OK: connected to Muse on 127.0.0.1:${cfg.port} (session ${w.session}${w.readOnly ? ', read-only' : ''}), ${r.result.length} project(s).`);
  } catch (e) {
    console.error(`Not connected: ${e.message}`);
    process.exitCode = 1;
  } finally {
    client.close();
  }
}

if (cmd === 'pair') {
  const token = rest[0];
  const portIdx = rest.indexOf('--port');
  const port = portIdx >= 0 ? Number(rest[portIdx + 1]) : DEFAULT_PORT;
  if (!/^[0-9a-f]{64}$/.test(token || '') || !(port > 0 && port < 65536)) {
    console.error('Usage: muse-bridge pair <64-character token from Muse> [--port 47615]');
    process.exit(2);
  }
  console.log(`Saved to ${saveConfig({ token, port })}`);
  await doctor();
} else if (cmd === 'doctor') {
  await doctor();
} else if (!cmd) {
  await runStdio();
} else {
  console.error('Usage: muse-bridge [pair <token> [--port N] | doctor]');
  process.exit(2);
}
