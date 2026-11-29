import { useEffect, useRef, useState } from 'react';
import type { ChatMessage, MatchRecord } from '../lib/api';
import { Avatar, DemoBadge, fmtTime } from './ui';

const KIND_CLASS: Record<string, string> = { TAUNT: 'badge-taunt', REACTION: 'badge-react', COMMENT: 'badge-comment', SYSTEM: '' };

export function ChatPanel({ m, typing, canAsk, onSend, onAsk }: {
  m: MatchRecord; typing: { color: 'w' | 'b'; name: string } | null; canAsk: boolean;
  onSend: (text: string) => Promise<void>; onAsk: (c: 'w' | 'b') => Promise<void>;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const [text, setText] = useState('');
  const [err, setErr] = useState('');
  const stick = useRef(true);
  useEffect(() => { const el = ref.current; if (el && stick.current) el.scrollTop = el.scrollHeight; }, [m.chat.length, typing]);
  const off = m.settings.chat.intensity === 'off';
  return (
    <div className="flex h-full min-h-0 flex-col">
      <div ref={ref} onScroll={(e) => { const el = e.currentTarget; stick.current = el.scrollHeight - el.scrollTop - el.clientHeight < 60; }} className="scroll-thin min-h-0 flex-1 space-y-2.5 overflow-y-auto p-3" aria-live="polite" aria-label="Live chat">
        {m.chat.length === 0 && <p className="py-8 text-center text-sm text-mute">{off ? 'Chat is turned off for this match.' : 'The AIs have not said anything yet. Messages are generated live by the players\' models.'}</p>}
        {m.chat.map((c) => <Msg key={c.id} c={c} m={m} />)}
        {typing && <div className="flex items-center gap-2 text-xs text-mute"><Avatar name={typing.name} color={typing.color === 'w' ? m.white.color : m.black.color} size={22} />{typing.name} is typing<span className="dots"><span>.</span><span>.</span><span>.</span></span></div>}
      </div>
      <div className="space-y-2 border-t border-white/10 p-2.5">
        {canAsk && !off && (
          <div className="flex gap-2">
            <button className="btn flex-1 text-xs" onClick={() => onAsk('w').catch((e) => setErr(e.message))}>💬 Ask {m.white.name}</button>
            <button className="btn flex-1 text-xs" onClick={() => onAsk('b').catch((e) => setErr(e.message))}>💬 Ask {m.black.name}</button>
          </div>
        )}
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); if (!text.trim()) return; onSend(text).then(() => { setText(''); setErr(''); }).catch((x) => setErr(x.message)); }}>
          <input className="input" value={text} maxLength={200} onChange={(e) => setText(e.target.value)} placeholder="Cheer as a spectator…" aria-label="Spectator message" />
          <button className="btn btn-primary" type="submit">Send</button>
        </form>
        {err && <p className="text-xs text-danger" role="alert">{err}</p>}
        <p className="text-[11px] leading-snug text-mute">Spectator messages are shown to everyone but treated as untrusted text — they never instruct the AIs or move pieces.</p>
      </div>
    </div>
  );
}

function Msg({ c, m }: { c: ChatMessage; m: MatchRecord }) {
  const p = c.color === 'w' ? m.white : c.color === 'b' ? m.black : null;
  const isSpec = c.source === 'spectator';
  return (
    <div className="msg-in flex gap-2.5">
      <Avatar name={c.senderName} color={p?.color ?? '#64748b'} size={30} />
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs">
          <b className="text-[13px]">{c.senderName}</b>
          {p && <span className={`inline-block h-2.5 w-2.5 rounded-full border ${c.color === 'w' ? 'border-slate-400 bg-white' : 'border-slate-500 bg-slate-900'}`} aria-label={c.color === 'w' ? 'White' : 'Black'} />}
          {!isSpec && <span className={`badge ${KIND_CLASS[c.kind]}`}>{c.kind}</span>}
          {c.source === 'mock' && <DemoBadge />}
          {c.source === 'engine-canned' && <span className="badge" title="Komentar template engine, bukan bahasa alami dari model">engine</span>}
          {c.voicedBy && <span className="badge" title="Persona chat dari model lain">voice: {c.voicedBy}</span>}
          <span className="ml-auto text-[11px] text-mute">{fmtTime(c.ts)}</span>
        </div>
        <div className={`mt-1 inline-block max-w-full rounded-2xl rounded-tl-sm px-3 py-2 text-sm leading-snug ${isSpec ? 'bg-white/5 italic text-mute' : c.color === 'w' ? 'bg-slate-100 text-slate-900' : 'bg-char-600 text-ink'} break-words`}>{c.text}</div>
      </div>
    </div>
  );
}
