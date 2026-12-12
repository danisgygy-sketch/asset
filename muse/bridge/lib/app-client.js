// Connection to the Muse app's MCP Adapter (ADR-004): loopback TCP, newline-delimited JSON, token handshake.
import net from 'node:net';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

export const DEFAULT_PORT = 47615;
export const configPath = () => path.join(process.env.MUSE_CONFIG_DIR || path.join(os.homedir(), '.config', 'muse'), 'bridge.json');

/** Token and port: env vars win, then the file written by `muse-bridge pair`. */
export function loadConfig() {
  let file = {};
  try { file = JSON.parse(fs.readFileSync(configPath(), 'utf8')); } catch { /* not paired yet */ }
  return {
    token: process.env.MUSE_TOKEN || file.token || null,
    port: Number(process.env.MUSE_PORT || file.port || DEFAULT_PORT),
  };
}

export function saveConfig({ token, port }) {
  const p = configPath();
  fs.mkdirSync(path.dirname(p), { recursive: true });
  fs.writeFileSync(p, JSON.stringify({ token, port }, null, 2) + '\n', { mode: 0o600 });
  fs.chmodSync(p, 0o600); // the token lets anyone on this phone edit your projects
  return p;
}

export class AppClient {
  constructor({ token, port, timeoutMs = 30000 }) {
    this.token = token;
    this.port = port;
    this.timeoutMs = timeoutMs;
    this.socket = null;
    this.ready = null;
    this.pending = new Map();
    this.seq = 0;
    this.welcome = null;
  }

  /** Connects and authenticates once; later calls reuse the socket until it drops. */
  connect() {
    if (this.ready) return this.ready;
    if (!this.token) return Promise.reject(new Error('Not paired. In Muse open "AI agent", copy the pairing command and run it here (muse-bridge pair <token>).'));
    this.ready = new Promise((resolve, reject) => {
      const s = net.createConnection({ host: '127.0.0.1', port: this.port });
      let buf = '';
      let greeted = false;
      const fail = (err) => {
        this.ready = null;
        this.socket = null;
        for (const p of this.pending.values()) p.reject(err);
        this.pending.clear();
        if (!greeted) reject(err);
      };
      s.setEncoding('utf8');
      s.on('connect', () => s.write(JSON.stringify({ type: 'hello', token: this.token }) + '\n'));
      s.on('data', (d) => {
        buf += d;
        let i;
        while ((i = buf.indexOf('\n')) >= 0) {
          const line = buf.slice(0, i);
          buf = buf.slice(i + 1);
          let msg;
          try { msg = JSON.parse(line); } catch { continue; }
          if (!greeted) {
            if (msg.type === 'welcome') { greeted = true; this.socket = s; this.welcome = msg; resolve(msg); }
            else { s.destroy(); fail(new Error(msg.error || 'Muse refused the connection.')); }
            continue;
          }
          const p = this.pending.get(msg.id);
          if (p) { this.pending.delete(msg.id); p.resolve(msg); }
        }
      });
      s.on('error', (e) => fail(new Error(e.code === 'ECONNREFUSED'
        ? `Muse is not listening on 127.0.0.1:${this.port}. Open the Muse app and turn on "Allow AI agent".`
        : `Connection to Muse failed: ${e.message}`)));
      s.on('close', () => fail(new Error('Muse closed the connection (app stopped, agent access turned off, or token rotated).')));
    });
    return this.ready;
  }

  /** Calls a Muse tool; resolves to the adapter's reply {ok, result, changed} or {ok:false, error}. */
  async call(tool, args = {}) {
    await this.connect();
    const id = ++this.seq;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => { this.pending.delete(id); reject(new Error(`Muse did not answer '${tool}' within ${this.timeoutMs / 1000} s.`)); }, this.timeoutMs);
      this.pending.set(id, {
        resolve: (v) => { clearTimeout(timer); resolve(v); },
        reject: (e) => { clearTimeout(timer); reject(e); },
      });
      this.socket.write(JSON.stringify({ id, tool, args }) + '\n');
    });
  }

  close() { this.socket?.destroy(); }
}
