import type { AdapterRegistry } from '../ai/registry.js';
import { moderate } from '../ai/moderation.js';
import type { ChatContext } from '../ai/types.js';
import type { ChessGame } from '../chess/game.js';
import { logger } from '../util/logger.js';
import { uid } from '../util/misc.js';
import type { ChatKind, ChatMessage, ChatTrigger, Color, MatchEvent, MatchRecord, PlayerSnapshot } from '../types.js';

const PRIORITY: ChatTrigger[] = ['start', 'checkmate', 'end'];
const NOTABLE: ChatTrigger[] = ['capture', 'check', 'blunder'];

export interface ChatDirectorDeps {
  record: MatchRecord;
  game: ChessGame;
  registry: AdapterRegistry;
  emit: (e: MatchEvent) => void;
  /** Mengambil AbortSignal match saat ini (agar chat berhenti ketika match di-abort). */
  signal: () => AbortSignal;
  rng?: () => number;
  now?: () => number;
  timeoutMs?: number;
  /** Dipanggil setelah pesan baru ditambahkan (untuk menyimpan ke storage). */
  persist?: () => void;
}

/**
 * Mengatur KAPAN dan SIAPA yang bicara. Pembuatan chat terpisah total dari pemilihan langkah:
 * hasil chat tidak pernah dipakai sebagai langkah. Teks lawan diteruskan sebagai konten tidak tepercaya.
 */
export class ChatDirector {
  private lastSpoke: Record<Color, number> = { w: 0, b: 0 };
  private chainDepth = 0;
  private chatErrors: Record<Color, number> = { w: 0, b: 0 };
  private queue: Promise<void> = Promise.resolve();
  private pending = 0;
  private rng: () => number;
  private now: () => number;

  constructor(private d: ChatDirectorDeps) { this.rng = d.rng ?? Math.random; this.now = d.now ?? Date.now; }

  /** Menunggu semua pembuatan chat yang sedang antre (untuk tes & penutupan match). */
  idle() { return this.queue; }

  private count() { return this.d.record.chat.filter((m) => m.source !== 'system' && m.source !== 'spectator').length; }

  private snap(c: Color): PlayerSnapshot { return c === 'w' ? this.d.record.white : this.d.record.black; }

  private enabled(c: Color) {
    const s = this.d.record.settings.chat;
    return s.intensity !== 'off' && this.snap(c).chatEnabled && this.chatErrors[c] < 3;
  }

  /** Dipanggil controller untuk setiap peristiwa. */
  notify(trigger: ChatTrigger, actor: Color, opts: { force?: boolean } = {}) {
    const s = this.d.record.settings.chat;
    if (s.intensity === 'off') return;
    const speaker: Color = trigger === 'blunder' ? (actor === 'w' ? 'b' : 'w') : actor;
    if (!this.shouldSpeak(trigger, speaker, !!opts.force)) return;
    this.enqueue(trigger, speaker);
  }

  /** Permintaan paksa dari API (mis. penonton meminta AI bicara). */
  ask(color: Color, trigger: ChatTrigger = 'move') {
    if (!this.enabled(color)) throw new Error('Chat dinonaktifkan untuk pemain/match ini');
    if (this.count() >= this.d.record.settings.chat.maxMessages) throw new Error('Batas pesan chat match tercapai');
    if (this.now() - this.lastSpoke[color] < 2000) throw new Error('Cooldown chat: coba lagi sebentar');
    this.enqueue(trigger, color, true);
  }

  private shouldSpeak(trigger: ChatTrigger, speaker: Color, force: boolean): boolean {
    const s = this.d.record.settings.chat;
    if (!this.enabled(speaker)) return false;
    if (this.count() >= s.maxMessages) return false;
    if (force) return true;
    const snap = this.snap(speaker);
    // Komentar bawaan engine bersifat template: jangan membanjiri chat pada setiap langkah biasa.
    if (!snap.voiceConfig && snap.config.provider === 'stockfish' && trigger === 'move') return false;
    const priority = PRIORITY.includes(trigger);
    if (!priority && this.now() - this.lastSpoke[speaker] < s.cooldownMs) return false;
    let p = s.frequency;
    if (trigger === 'move') p *= 0.5;
    else if (NOTABLE.includes(trigger)) p = Math.min(1, p * 1.5);
    else if (trigger === 'reply') p = Math.min(1, p * (s.intensity === 'friendly' ? 0.8 : 1.2));
    if (priority) p = Math.max(p, 0.9);
    return this.rng() < p;
  }

  private enqueue(trigger: ChatTrigger, speaker: Color, force = false) {
    if (this.pending >= 3 && !PRIORITY.includes(trigger)) return; // batasi antrean (kendali biaya)
    this.pending++;
    this.queue = this.queue.then(() => this.generate(trigger, speaker, force)).catch(() => {}).finally(() => { this.pending--; });
  }

  private lastOpponentMessage(speaker: Color): ChatMessage | undefined {
    for (let i = this.d.record.chat.length - 1; i >= 0; i--) {
      const m = this.d.record.chat[i];
      if (m.color && m.color !== speaker && m.source !== 'system') return m;
    }
    return undefined;
  }

  private async generate(trigger: ChatTrigger, speaker: Color, force: boolean) {
    const rec = this.d.record;
    const signal = this.d.signal();
    if (signal.aborted && trigger !== 'end' && trigger !== 'checkmate') return;
    if (this.count() >= rec.settings.chat.maxMessages) return; // cek ulang: antrean bisa menumpuk
    const snap = this.snap(speaker);
    const opp = this.snap(speaker === 'w' ? 'b' : 'w');
    // Stockfish: pakai "suara" LLM bila dikonfigurasi, jika tidak komentar bawaan (engine-canned).
    const speakerCfg = snap.voiceConfig ?? snap.config;
    const adapter = this.d.registry.get(speakerCfg.provider);
    const avail = adapter.availability(speakerCfg);
    if (!avail.ok) { this.chatErrors[speaker]++; logger.warn('chat', `${snap.name}: ${avail.reason}`); return; }
    const lastOpp = trigger === 'reply' ? this.lastOpponentMessage(speaker) : undefined;
    if (trigger === 'reply' && !lastOpp) return;

    const game = this.d.game;
    const hist = game.sanHistory;
    const lastMoves = rec.moves.slice(-4).map((m) => ({ color: m.color, san: m.san }));
    const mat = game.material();
    const ctx: ChatContext = {
      speaker: speakerCfg, speakerName: snap.name, speakerColor: speaker, opponentName: opp.name,
      persona: snap.persona, intensity: rec.settings.chat.intensity as Exclude<typeof rec.settings.chat.intensity, 'off'>,
      trigger, fen: game.fen, moveNumber: Math.ceil(hist.length / 2) || 1, lastMoves, materialDiff: mat.w - mat.b,
      recentChat: rec.chat.slice(-8), opponentMessage: lastOpp?.text,
      signal, timeoutMs: this.d.timeoutMs ?? 20_000,
    };
    this.d.emit({ type: 'chat_typing', color: speaker, name: snap.name });
    try {
      const r = await adapter.generateChatMessage(ctx);
      const mod = moderate(r.text);
      if (!mod.ok) { logger.warn('chat', `${snap.name}: pesan ditolak moderasi (${mod.reason})`); return; }
      const msg: ChatMessage = {
        id: uid('c-'), ts: this.now(), ply: hist.length, kind: this.kindFor(trigger, rec.settings.chat.intensity),
        color: speaker, senderName: snap.name, text: mod.text, trigger, source: r.source,
        voicedBy: snap.voiceConfig ? snap.voiceConfig.name : undefined, replyTo: lastOpp?.id,
      };
      this.lastSpoke[speaker] = this.now();
      this.chatErrors[speaker] = 0;
      rec.chat.push(msg);
      this.d.emit({ type: 'chat', message: msg });
      this.d.persist?.();
      // Lawan boleh membalas (rantai dibatasi agar tidak ada ping-pong tanpa akhir).
      if (trigger === 'reply') this.chainDepth++; else this.chainDepth = 0;
      if (this.chainDepth < 2 && r.source !== 'engine-canned') {
        const other: Color = speaker === 'w' ? 'b' : 'w';
        if (this.shouldSpeak('reply', other, false)) this.enqueue('reply', other);
      }
    } catch (e: any) {
      this.chatErrors[speaker]++;
      logger.warn('chat', `${snap.name}: gagal membuat pesan — ${e?.message ?? e}`);
      this.d.emit({ type: 'error', color: speaker, message: `Chat ${snap.name} gagal: ${String(e?.message ?? e).slice(0, 160)}` });
    }
  }

  private kindFor(trigger: ChatTrigger, intensity: string): ChatKind {
    if (trigger === 'reply') return intensity === 'trash_talk' || intensity === 'competitive' ? 'TAUNT' : 'COMMENT';
    if (trigger === 'blunder') return intensity === 'trash_talk' || intensity === 'competitive' ? 'TAUNT' : 'REACTION';
    if (trigger === 'capture' || trigger === 'check' || trigger === 'checkmate') return 'REACTION';
    return 'COMMENT';
  }

  /** Pesan penonton (tidak tepercaya, tidak pernah menjadi instruksi). */
  addSpectator(text: string): ChatMessage | null {
    const mod = moderate(text, 200);
    if (!mod.ok) return null;
    const msg: ChatMessage = { id: uid('c-'), ts: this.now(), ply: this.d.game.plyCount, kind: 'COMMENT', color: null, senderName: 'Spectator', text: mod.text, trigger: 'spectator', source: 'spectator' };
    this.d.record.chat.push(msg);
    this.d.emit({ type: 'chat', message: msg });
    this.d.persist?.();
    return msg;
  }
}
