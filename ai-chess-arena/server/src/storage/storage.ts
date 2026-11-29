/**
 * Storage adapter. MVP: file JSON & memory. Ganti ke PostgreSQL dengan
 * mengimplementasikan interface ini (tabel per collection: id TEXT PK, data JSONB).
 */
export interface Storage {
  get<T>(collection: string, id: string): Promise<T | null>;
  put<T>(collection: string, id: string, value: T): Promise<void>;
  delete(collection: string, id: string): Promise<void>;
  list<T>(collection: string): Promise<T[]>;
}

export class MemoryStorage implements Storage {
  private data = new Map<string, Map<string, string>>();
  private col(c: string) { let m = this.data.get(c); if (!m) this.data.set(c, (m = new Map())); return m; }
  async get<T>(c: string, id: string) { const v = this.col(c).get(id); return v ? (JSON.parse(v) as T) : null; }
  async put<T>(c: string, id: string, v: T) { this.col(c).set(id, JSON.stringify(v)); }
  async delete(c: string, id: string) { this.col(c).delete(id); }
  async list<T>(c: string) { return [...this.col(c).values()].map((v) => JSON.parse(v) as T); }
}
