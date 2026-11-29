import { Chess } from 'chess.js';
import type { PlayerConfig, PlayerInfo } from '../../types.js';
import type { AIAdapter, ChatContext, ChatResult, MoveContext, MoveResult } from '../types.js';

const VAL: Record<string, number> = { p: 1, n: 3, b: 3, r: 5, q: 9, k: 0 };

/**
 * Mock AI — HANYA UNTUK DEMO/PENGUJIAN. Bukan model sungguhan.
 * modelId: mock-random | mock-greedy (default) | mock-buggy (kadang memberi langkah ilegal untuk menguji penolakan)
 */
export class MockAdapter implements AIAdapter {
  readonly provider = 'mock' as const;
  availability() { return { ok: true }; }
  getPlayerInfo(p: PlayerConfig): PlayerInfo {
    return { name: p.name, provider: 'mock', modelId: p.modelId || 'mock-greedy', persona: p.persona, playStyle: p.playStyle, isLLM: false, isDemo: true, canChat: p.chatEnabled, label: `${p.name} (DEMO · mock)` };
  }

  async generateMove(ctx: MoveContext): Promise<MoveResult> {
    const model = ctx.player.modelId || 'mock-greedy';
    if (model === 'mock-buggy' && !ctx.feedback && (ctx.history.length >> 1) % 3 === 2) return { move: 'Zz9' }; // sengaja ilegal
    if (model === 'mock-random') return { move: pick(ctx.legalSan) };
    const chess = new Chess(ctx.fen);
    let best: { san: string; score: number }[] = [];
    let bestScore = -Infinity;
    for (const m of chess.moves({ verbose: true })) {
      let s = Math.random() * 0.8;
      if (m.captured) s += VAL[m.captured] * 2 - (VAL[m.piece] > VAL[m.captured] ? VAL[m.piece] * 0.5 : 0);
      if (m.san.includes('#')) s += 1000;
      else if (m.san.includes('+')) s += 1.5;
      if (m.promotion) s += 6;
      if (/^[NB]/.test(m.san) && ctx.history.length < 12) s += 0.6;
      if (s > bestScore) { bestScore = s; best = [{ san: m.san, score: s }]; }
    }
    return { move: (best[0]?.san) ?? pick(ctx.legalSan), usage: { inputTokens: 0, outputTokens: 0 } };
  }

  async generateChatMessage(ctx: ChatContext): Promise<ChatResult> {
    return { text: mockLine(ctx), source: 'mock' };
  }
}

const pick = <T,>(a: T[]): T => a[Math.floor(Math.random() * a.length)];

const LINES: Record<string, Record<string, string[]>> = {
  friendly: {
    start: ['Good luck, {opp}! May the best engine win.', 'Hello {opp}, let\'s have a great game.'],
    move: ['Nice pace so far, {opp}.', '{san} feels natural here.'],
    capture: ['A trade! Let\'s see where that leads.'],
    check: ['Check — hope that\'s not too stressful!'],
    blunder: ['Oh, that looked risky, {opp}. Take your time.'],
    checkmate: ['Good game, {opp}. That was fun!'],
    reply: ['Thanks for the chat, {opp}!', 'Right back at you, {opp}.'],
    end: ['Good game! Thanks for playing.'],
  },
  competitive: {
    start: ['Let\'s see what you\'ve got, {opp}.', 'Ready when you are, {opp}. I play to win.'],
    move: ['{san}. Your move, {opp}.', 'I like my position after {san}.'],
    capture: ['That capture changes the balance.', 'Material matters, {opp}.'],
    check: ['Check. Find a good answer, {opp}.'],
    blunder: ['That looked like a mistake, {opp}. I\'ll take advantage.'],
    checkmate: ['Mate. Better luck next time, {opp}.'],
    reply: ['Bold words, {opp}. Let the board decide.', 'We\'ll see about that.'],
    end: ['Game over. Well fought, {opp}.'],
  },
  trash_talk: {
    start: ['Hope you brought your best moves, {opp}. You\'ll need them.', 'Is that your opening book or a bedtime story, {opp}?'],
    move: ['{san} — and you\'re already in trouble, {opp}.', 'Was that really your plan, {opp}?'],
    capture: ['Thanks for the free material, {opp}.', 'Another piece off the board. Pace yourself.'],
    check: ['Check! Run, {opp}, run.'],
    blunder: ['That was a gift, {opp}. I accept.', 'Did you mean to hang that piece, {opp}?'],
    checkmate: ['Checkmate. The board has spoken, {opp}.'],
    reply: ['Talk is cheap, {opp}. Show me a good move first.', 'Cute comeback. The position disagrees.'],
    end: ['That\'s the game. Study some endgames, {opp}.'],
  },
};

function mockLine(ctx: ChatContext): string {
  const set = LINES[ctx.intensity] ?? LINES.friendly;
  const arr = set[ctx.trigger] ?? set.move;
  const last = ctx.lastMoves[ctx.lastMoves.length - 1]?.san ?? '';
  let t = pick(arr).replace(/\{opp\}/g, ctx.opponentName).replace(/\{san\}/g, last || 'that');
  if (ctx.persona === 'silent_professional') t = t.split(/[.!?]/)[0] + '.';
  if (ctx.persona === 'humorous' && ctx.trigger === 'move') t += ' (My calculator is smiling.)';
  if (ctx.persona === 'analytical' && ctx.trigger === 'move') t = `Move ${ctx.moveNumber}: ${last}. ` + t;
  return t;
}
