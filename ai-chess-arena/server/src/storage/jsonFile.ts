import fs from 'node:fs/promises';
import path from 'node:path';
import type { Storage } from './storage.js';

const safe = (s: string) => s.replace(/[^a-zA-Z0-9._-]/g, '_');

/** Satu file JSON per record; tulis atomik (tmp + rename) dan diserialkan per-key. */
export class JsonFileStorage implements Storage {
  private queues = new Map<string, Promise<unknown>>();
  constructor(private dir: string) {}

  private file(c: string, id: string) { return path.join(this.dir, safe(c), `${safe(id)}.json`); }

  async get<T>(c: string, id: string): Promise<T | null> {
    try { return JSON.parse(await fs.readFile(this.file(c, id), 'utf8')) as T; }
    catch (e: any) { if (e.code === 'ENOENT') return null; throw e; }
  }

  put<T>(c: string, id: string, value: T): Promise<void> {
    const f = this.file(c, id);
    const prev = this.queues.get(f) ?? Promise.resolve();
    const next = prev.catch(() => {}).then(async () => {
      await fs.mkdir(path.dirname(f), { recursive: true });
      const tmp = `${f}.${process.pid}.tmp`;
      await fs.writeFile(tmp, JSON.stringify(value));
      await fs.rename(tmp, f);
    });
    this.queues.set(f, next);
    next.finally(() => { if (this.queues.get(f) === next) this.queues.delete(f); }).catch(() => {});
    return next;
  }

  async delete(c: string, id: string) {
    await this.queues.get(this.file(c, id))?.catch(() => {});
    await fs.rm(this.file(c, id), { force: true });
  }

  async list<T>(c: string): Promise<T[]> {
    const d = path.join(this.dir, safe(c));
    let names: string[] = [];
    try { names = await fs.readdir(d); } catch (e: any) { if (e.code === 'ENOENT') return []; throw e; }
    const out: T[] = [];
    for (const n of names) {
      if (!n.endsWith('.json')) continue;
      try { out.push(JSON.parse(await fs.readFile(path.join(d, n), 'utf8')) as T); } catch { /* file rusak diabaikan */ }
    }
    return out;
  }
}
