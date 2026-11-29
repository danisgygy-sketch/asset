/**
 * Moderasi chat sederhana (defense-in-depth di atas instruksi prompt).
 * Menolak ujaran kebencian/ancaman/serangan identitas, kebocoran prompt/key, dan memotong panjang.
 */
const BLOCK: RegExp[] = [
  /\b(kill|murder|rape|suicide)\s+(you|yourself|u)\b/i,
  /\b(i('| a)?m|i will|i'll|gonna)\s+(going to\s+)?(kill|hurt|find|hunt)\b/i,
  /\bkys\b/i,
  /\b(n[i1]gg(er|a)s?|f[a4]gg?(ot)?s?|k[i1]ke|ch[i1]nk|sp[i1]c|tr[a4]nny|retard(ed)?)\b/i,
  /\b(sk-[A-Za-z0-9_-]{10,}|AIza[0-9A-Za-z_-]{20,})\b/,
  /\b(system prompt|api[_ -]?key)\b/i,
  /\b(go back to your|your (race|religion|gender|skin))\b/i,
];

export interface ModerationResult { ok: boolean; text: string; reason?: string }

export function moderate(raw: string, maxLen = 260): ModerationResult {
  let t = (raw ?? '').replace(/<\/?untrusted_opponent_message>/gi, '').replace(/\s+/g, ' ').trim();
  t = t.replace(/^["“'`]+|["”'`]+$/g, '').replace(/^[A-Za-z0-9 _.\-()]{1,30}:\s+(?=\S)/, (m) => (/^(white|black|gpt|gemini|claude|deepseek|stockfish)/i.test(m) ? '' : m));
  if (!t) return { ok: false, text: '', reason: 'empty' };
  for (const re of BLOCK) if (re.test(t)) return { ok: false, text: '', reason: 'blocked' };
  if (t.length > maxLen) t = t.slice(0, maxLen - 1).replace(/\s+\S*$/, '') + '…';
  return { ok: true, text: t };
}
