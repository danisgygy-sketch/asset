import { useCallback, useEffect, useReducer, useRef, useState } from 'react';
import { api, type MatchEvent, type MatchRecord } from './api';

export interface Toast { id: number; kind: 'warn' | 'error' | 'info'; text: string }
export interface LiveState {
  match: MatchRecord | null;
  thinking: { color: 'w' | 'b'; name: string; since: number } | null;
  typing: { color: 'w' | 'b'; name: string } | null;
  toasts: Toast[];
  connected: boolean;
  statusText: string;
}
type Action = { type: 'event'; e: MatchEvent } | { type: 'conn'; v: boolean } | { type: 'load'; m: MatchRecord } | { type: 'dismiss'; id: number };
let toastId = 1;
const init: LiveState = { match: null, thinking: null, typing: null, toasts: [], connected: false, statusText: '' };

function reduce(s: LiveState, a: Action): LiveState {
  switch (a.type) {
    case 'conn': return { ...s, connected: a.v };
    case 'load': return { ...s, match: a.m };
    case 'dismiss': return { ...s, toasts: s.toasts.filter((t) => t.id !== a.id) };
    case 'event': {
      const e = a.e; const m = s.match;
      switch (e.type) {
        case 'snapshot': return { ...s, match: e.match, thinking: null, typing: null, statusText: '' };
        case 'status': return { ...s, match: m ? { ...m, status: e.status } : m, statusText: e.text ?? '', thinking: e.status === 'running' ? s.thinking : null };
        case 'thinking': return { ...s, thinking: { color: e.color, name: e.name, since: Date.now() } };
        case 'move': {
          if (!m || m.moves.some((x) => x.ply === e.move.ply)) return s;
          return { ...s, thinking: null, match: { ...m, moves: [...m.moves, e.move], fen: e.move.fen, thinkMs: e.totals } };
        }
        case 'chat': {
          if (!m || m.chat.some((x) => x.id === e.message.id)) return s;
          return { ...s, typing: s.typing && s.typing.color === e.message.color ? null : s.typing, match: { ...m, chat: [...m.chat, e.message] } };
        }
        case 'chat_typing': return { ...s, typing: { color: e.color, name: e.name } };
        case 'illegal': {
          const name = m ? (e.color === 'w' ? m.white.name : m.black.name) : '';
          return { ...s, match: m ? { ...m, illegal: { ...m.illegal, [e.color]: m.illegal[e.color] + 1 } } : m, toasts: [...s.toasts.slice(-3), { id: toastId++, kind: 'warn', text: `${name}: illegal move "${e.attempted}" rejected${e.policy === 'retry' ? ' — retrying once with legal-move list' : ` — policy: ${e.policy}`}` }] };
        }
        case 'error': return { ...s, toasts: [...s.toasts.slice(-3), { id: toastId++, kind: 'error', text: e.message }] };
        case 'settings': return { ...s, match: m ? { ...m, settings: e.settings } : m };
        case 'finished': return { ...s, thinking: null, typing: null, match: m ? { ...m, status: 'finished', result: e.result, termination: e.termination, ratingChange: e.ratingChange } : m };
      }
    }
  }
  return s;
}

/** Berlangganan event match lewat SSE (real-time). Match yang sudah selesai hanya di-load sekali. */
export function useMatch(id: string | undefined) {
  const [state, dispatch] = useReducer(reduce, init);
  const [error, setError] = useState<string | null>(null);
  const esRef = useRef<EventSource | null>(null);

  useEffect(() => {
    if (!id) return;
    let closed = false;
    setError(null);
    api.match(id).then((m) => { if (!closed) dispatch({ type: 'load', m }); }).catch((e) => !closed && setError(e.message));
    const es = new EventSource(`/api/matches/${id}/events`);
    esRef.current = es;
    es.onopen = () => dispatch({ type: 'conn', v: true });
    es.onerror = () => dispatch({ type: 'conn', v: false }); // EventSource menyambung ulang otomatis; snapshot baru menyinkronkan state
    es.onmessage = (ev) => { try { dispatch({ type: 'event', e: JSON.parse(ev.data) }); } catch { /* abaikan */ } };
    return () => { closed = true; es.close(); };
  }, [id]);

  const dismiss = useCallback((tid: number) => dispatch({ type: 'dismiss', id: tid }), []);
  return { ...state, error, dismiss, reload: () => id && api.match(id).then((m) => dispatch({ type: 'load', m })) };
}

export function usePoll<T>(fn: () => Promise<T>, ms: number, deps: unknown[] = []): { data: T | null; error: string | null; reload: () => void } {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  useEffect(() => {
    let off = false;
    const run = () => fn().then((d) => { if (!off) { setData(d); setError(null); } }).catch((e) => !off && setError(e.message));
    run();
    const t = ms > 0 ? setInterval(run, ms) : undefined;
    return () => { off = true; if (t) clearInterval(t); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick, ms]);
  return { data, error, reload: () => setTick((x) => x + 1) };
}
