import type { PlayerConfig, PlayerInfo } from '../../types.js';
import type { AIAdapter, ChatContext, ChatResult, MoveContext, MoveResult } from '../types.js';
import { enginePool } from './stockfishEngine.js';

/** Stockfish = engine UCI, BUKAN model bahasa. Komentar bawaan di bawah adalah teks template engine-canned. */
export class StockfishAdapter implements AIAdapter {
  readonly provider = 'stockfish' as const;
  availability() { return { ok: true }; }
  getPlayerInfo(p: PlayerConfig): PlayerInfo {
    return { name: p.name, provider: 'stockfish', modelId: p.modelId || 'stockfish-19', persona: p.persona, playStyle: p.playStyle, isLLM: false, isDemo: false, canChat: p.chatEnabled, label: `${p.name} (Stockfish engine)` };
  }
  async generateMove(ctx: MoveContext): Promise<MoveResult> {
    const e = ctx.player.engine ?? {};
    const moveTimeMs = e.depth ? undefined : Math.min(e.moveTimeMs ?? 500, ctx.timeoutMs - 2000 > 200 ? ctx.timeoutMs - 2000 : 200);
    const r = await enginePool.use((eng) => eng.search(ctx.fen, { depth: e.depth, moveTimeMs, skill: e.skillLevel }, ctx.timeoutMs, ctx.signal));
    return { move: r.bestMove, meta: { depth: r.depth, cp: r.cp } };
  }
  async generateChatMessage(ctx: ChatContext): Promise<ChatResult> {
    const last = ctx.lastMoves[ctx.lastMoves.length - 1]?.san ?? '-';
    const T: Record<string, string> = {
      start: '[engine] Ready. UCI handshake complete.',
      move: `[engine] Move played: ${last}.`,
      capture: `[engine] Capture on board (${last}).`,
      check: `[engine] Check delivered (${last}).`,
      blunder: '[engine] Opponent move leaves material en prise.',
      checkmate: '[engine] Checkmate detected.',
      reply: '[engine] Message received. Engines do not converse; continuing search.',
      end: '[engine] Game finished.',
    };
    return { text: T[ctx.trigger] ?? T.move, source: 'engine-canned' };
  }
}
