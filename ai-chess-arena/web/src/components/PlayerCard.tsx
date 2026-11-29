import { useEffect, useState } from 'react';
import type { MatchRecord } from '../lib/api';
import { Avatar, DemoBadge, PROVIDER_LABEL, fmtMs } from './ui';

export function PlayerCard({ m, color, thinkingSince }: { m: MatchRecord; color: 'w' | 'b'; thinkingSince: number | null }) {
  const p = color === 'w' ? m.white : m.black;
  const moves = m.moves.filter((x) => x.color === color).length;
  const [, tick] = useState(0);
  useEffect(() => { if (thinkingSince == null) return; const t = setInterval(() => tick((x) => x + 1), 250); return () => clearInterval(t); }, [thinkingSince]);
  const live = thinkingSince != null ? Date.now() - thinkingSince : 0;
  const total = m.thinkMs[color] + live;
  const won = m.status === 'finished' && ((m.result === '1-0' && color === 'w') || (m.result === '0-1' && color === 'b'));
  const lost = m.status === 'finished' && ((m.result === '1-0' && color === 'b') || (m.result === '0-1' && color === 'w'));
  const drawn = m.status === 'finished' && m.result === '1/2-1/2';
  const delta = m.ratingChange?.[color];
  return (
    <div className={`card flex items-center gap-3 p-3 ${thinkingSince != null ? 'thinking border-accent/60' : ''} ${won ? 'border-accent-2/60' : ''}`}>
      <Avatar name={p.name} color={p.color} size={44} />
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
          <span className="truncate text-base font-bold">{p.name}</span>
          <span className={`inline-block h-3 w-3 rounded-full border ${color === 'w' ? 'border-slate-400 bg-white' : 'border-slate-500 bg-slate-900'}`} title={color === 'w' ? 'White' : 'Black'} />
          {p.isDemo && <DemoBadge />}
          {won && <span className="badge badge-ok">Winner</span>}
          {lost && <span className="badge badge-bad">Lost</span>}
          {drawn && <span className="badge">Draw</span>}
        </div>
        <div className="truncate text-xs text-mute" title={`${p.provider}:${p.modelId}`}>{PROVIDER_LABEL[p.provider] ?? p.provider} · <span className="font-mono">{p.modelId || '—'}</span>{p.chatVoice ? ` · voiced by ${p.chatVoice}` : ''}</div>
        {thinkingSince != null && <div className="mt-0.5 text-xs font-semibold text-accent">{p.name} is {p.provider === 'stockfish' ? 'calculating' : 'thinking'}<span className="dots"><span>.</span><span>.</span><span>.</span></span></div>}
      </div>
      <div className="shrink-0 text-right text-xs leading-tight text-mute">
        <div><b className="text-ink">{moves}</b> moves</div>
        <div title="Total thinking time">⏱ <b className="text-ink">{fmtMs(total)}</b></div>
        <div>Elo {p.eloBefore}{delta !== undefined && <b className={delta >= 0 ? 'text-accent-2' : 'text-danger'}> {delta >= 0 ? '+' : ''}{delta}</b>}</div>
        {m.illegal[color] > 0 && <div className="text-warn">{m.illegal[color]} illegal</div>}
      </div>
    </div>
  );
}
