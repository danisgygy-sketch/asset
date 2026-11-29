export interface LogEntry { ts: number; level: 'info' | 'warn' | 'error'; scope: string; message: string }
const ring: LogEntry[] = [];
const MAX = 300;
const redact = (s: string) => s.replace(/(sk-[A-Za-z0-9_-]{8,}|AIza[0-9A-Za-z_-]{16,}|key=[^&\s]+)/g, '[redacted]');
function log(level: LogEntry['level'], scope: string, message: string) {
  const e = { ts: Date.now(), level, scope, message: redact(String(message)).slice(0, 600) };
  ring.push(e); if (ring.length > MAX) ring.shift();
  if (process.env.VITEST) return;
  (level === 'error' ? console.error : level === 'warn' ? console.warn : console.log)(`[${new Date(e.ts).toISOString()}] ${level.toUpperCase()} ${scope}: ${e.message}`);
}
export const logger = {
  info: (s: string, m: string) => log('info', s, m),
  warn: (s: string, m: string) => log('warn', s, m),
  error: (s: string, m: string) => log('error', s, m),
  recent: (level?: LogEntry['level']) => (level ? ring.filter((e) => e.level === level) : [...ring]).slice().reverse(),
};
