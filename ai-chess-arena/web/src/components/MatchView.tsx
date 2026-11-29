import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, pgnUrl, type MatchRecord } from '../lib/api';
import { useMatch } from '../lib/useMatch';
import { Board } from './Board';
import { ChatPanel } from './ChatPanel';
import { PlayerCard } from './PlayerCard';
import { DemoBadge, ErrorBox, INTENSITY_LABEL, PROVIDER_LABEL, Spinner, TERMINATION_LABEL, fmtDate, fmtMs, resultLabel } from './ui';

type Tab = 'chat' | 'moves' | 'analysis' | 'info';
const SPEEDS = [[0, 'Instant'], [300, 'Fast'], [800, 'Normal'], [1500, 'Relaxed'], [3000, 'Slow']] as const;
const CLS_COLOR: Record<string, string> = { best: 'text-accent-2', good: 'text-ink', inaccuracy: 'text-warn', mistake: 'text-orange-400', blunder: 'text-danger' };

export function MatchView({ id }: { id: string }) {
  const live = useMatch(id);
  const nav = useNavigate();
  const m = live.match;
  const [tab, setTab] = useState<Tab>('chat');
  const [viewPly, setViewPly] = useState<number | null>(null);
  const [showLegal, setShowLegal] = useState(false);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const [notice, setNotice] = useState('');
  const [auto, setAuto] = useState(false);
  const prevPly = useRef(0);

  const total = m?.moves.length ?? 0;
  const shown = viewPly ?? total;
  useEffect(() => { // ikuti live bila sedang di ujung
    if (viewPly !== null && viewPly >= total) setViewPly(null);
  }, [total, viewPly]);
  useEffect(() => { // autoplay replay
    if (!auto) return;
    if (shown >= total) { setAuto(false); setViewPly(null); return; }
    const t = setTimeout(() => setViewPly(shown + 1), 800);
    return () => clearTimeout(t);
  }, [auto, shown, total]);

  const lastChatId = m?.chat[m.chat.length - 1]?.id;
  const chatCount = useRef(0);
  useEffect(() => {
    if (!m) return;
    if (m.chat.length > chatCount.current && chatCount.current > 0) {
      const c = m.chat[m.chat.length - 1];
      if (c.color) { setNotice(`${c.senderName} sent a message.`); const t = setTimeout(() => setNotice(''), 3500); chatCount.current = m.chat.length; return () => clearTimeout(t); }
    }
    chatCount.current = m.chat.length;
  }, [lastChatId]); // eslint-disable-line react-hooks/exhaustive-deps

  const fen = useMemo(() => (!m ? '' : shown === 0 ? m.startFen : m.moves[shown - 1].fen), [m, shown]);
  const last = m && shown > 0 ? m.moves[shown - 1] : null;
  const animate = Math.abs(shown - prevPly.current) === 1;
  useEffect(() => { prevPly.current = shown; }, [shown]);

  if (live.error) return <ErrorBox error={live.error} />;
  if (!m) return <Spinner label="Loading match…" />;

  const run = async (fn: () => Promise<unknown>) => { setBusy(true); setErr(''); try { await fn(); } catch (e: any) { setErr(e.message); } finally { setBusy(false); } };
  const active = m.status === 'running' || m.status === 'paused';
  const done = m.status === 'finished' || m.status === 'aborted';
  const sf = (c: 'w' | 'b') => (c === 'w' ? m.white : m.black).provider === 'stockfish' ? 'calculating' : 'thinking';
  const status =
    live.thinking && m.status === 'running' ? `${live.thinking.name} is ${sf(live.thinking.color)}…`
    : live.typing ? `${live.typing.name} is typing…`
    : notice ? notice
    : m.status === 'created' ? 'Ready — press Start'
    : m.status === 'paused' ? 'Paused'
    : done ? `${resultLabel(m)} — ${TERMINATION_LABEL[m.termination ?? ''] ?? m.termination ?? ''}`
    : live.statusText || 'Running';

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_390px]">
      <div className="min-w-0 space-y-3">
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <span className={`badge ${m.status === 'running' ? 'badge-ok' : ''}`}>{m.status}</span>
          {m.demo && <DemoBadge />}
          {m.tournamentId && <Link className="badge badge-comment" to={`/tournaments/${m.tournamentId}`}>Tournament</Link>}
          <span aria-live="polite" className="min-w-0 flex-1 truncate font-medium text-accent" role="status">{status}</span>
          {!live.connected && active && <span className="badge badge-bad">reconnecting…</span>}
        </div>
        {m.demo && <div className="rounded-lg border border-warn/30 bg-warn/10 px-3 py-2 text-xs text-warn">DEMO MODE — at least one player is a Mock AI (random/greedy bot with template chat). This is not a match between real AI models.</div>}

        <PlayerCard m={m} color="b" thinkingSince={live.thinking?.color === 'b' && m.status === 'running' ? live.thinking.since : null} />
        <div className="mx-auto w-full" style={{ maxWidth: 'min(100%, max(320px, calc(100vh - 390px)))' }}>
          <Board fen={fen} lastMove={last ? { from: last.uci.slice(0, 2), to: last.uci.slice(2, 4) } : null} showLegal={showLegal} animate={animate} />
        </div>
        <PlayerCard m={m} color="w" thinkingSince={live.thinking?.color === 'w' && m.status === 'running' ? live.thinking.since : null} />

        {done && (
          <div className="card border-accent/40 p-3 text-center">
            <div className="text-lg font-extrabold">{m.result === '1/2-1/2' ? 'Draw' : `${resultLabel(m)} 🏆`}<span className="ml-2 font-mono text-sm text-mute">{m.result}</span></div>
            <div className="text-xs text-mute">{TERMINATION_LABEL[m.termination ?? ''] ?? m.termination} · {m.moves.length} plies</div>
          </div>
        )}

        {/* Replay */}
        {total > 0 && (
          <div className="card flex items-center gap-2 p-2">
            <button className="btn px-2" aria-label="First" onClick={() => { setAuto(false); setViewPly(0); }}>⏮</button>
            <button className="btn px-2" aria-label="Previous" onClick={() => { setAuto(false); setViewPly(Math.max(0, shown - 1)); }}>◀</button>
            <input type="range" min={0} max={total} value={shown} className="min-w-0 flex-1 accent-cyan-400" aria-label="Replay position" onChange={(e) => { setAuto(false); const v = Number(e.target.value); setViewPly(v >= total ? null : v); }} />
            <button className="btn px-2" aria-label="Next" onClick={() => { setAuto(false); const v = shown + 1; setViewPly(v >= total ? null : v); }}>▶</button>
            <button className="btn px-2" aria-label="Live / last" onClick={() => { setAuto(false); setViewPly(null); }} title="Go to latest">⏭</button>
            <button className={`btn ${auto ? 'btn-primary' : ''}`} onClick={() => { if (!auto && shown >= total) setViewPly(0); setAuto(!auto); }}>{auto ? 'Stop' : 'Replay'}</button>
          </div>
        )}

        {/* Match controls */}
        <div className="card space-y-3 p-3">
          <div className="flex flex-wrap gap-2">
            {m.status === 'created' && <button className="btn btn-primary" disabled={busy} onClick={() => run(() => api.startMatch(m.id))}>▶ Start</button>}
            {m.status === 'running' && <button className="btn" disabled={busy} onClick={() => run(() => api.pauseMatch(m.id))}>⏸ Pause</button>}
            {m.status === 'paused' && <button className="btn btn-primary" disabled={busy} onClick={() => run(() => api.resumeMatch(m.id))}>▶ Resume</button>}
            {active && <button className="btn btn-danger" disabled={busy} onClick={() => confirm('Abort this match?') && run(() => api.abortMatch(m.id))}>■ Abort</button>}
            <button className="btn" disabled={busy} onClick={() => run(async () => { const n = await api.restartMatch(m.id); nav(`/arena/${n.id}`); })}>↻ Restart</button>
            {total > 0 && <a className="btn" href={pgnUrl(m.id)} download>⬇ PGN</a>}
            <label className="btn cursor-pointer gap-2"><input type="checkbox" checked={showLegal} onChange={(e) => setShowLegal(e.target.checked)} /> Legal moves</label>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="label" htmlFor="spd">Game speed</label>
              <select id="spd" className="input" value={SPEEDS.some(([v]) => v === m.settings.speedMs) ? m.settings.speedMs : 800} disabled={done} onChange={(e) => run(() => api.matchSettings(m.id, { speedMs: Number(e.target.value) }))}>
                {SPEEDS.map(([v, l]) => <option key={v} value={v}>{l}{v ? ` (${v / 1000}s)` : ''}</option>)}
              </select>
            </div>
            <div>
              <label className="label" htmlFor="chatint">Chat</label>
              <select id="chatint" className="input" value={m.settings.chat.intensity} disabled={done} onChange={(e) => run(() => api.matchSettings(m.id, { chat: { intensity: e.target.value } }))}>
                {Object.entries(INTENSITY_LABEL).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
              </select>
            </div>
          </div>
          {err && <p className="text-sm text-danger" role="alert">{err}</p>}
        </div>

        {live.toasts.length > 0 && (
          <div className="space-y-1.5" aria-live="polite">
            {live.toasts.map((t) => (
              <div key={t.id} className={`flex items-start gap-2 rounded-lg border px-3 py-2 text-xs ${t.kind === 'error' ? 'border-danger/40 bg-danger/10 text-red-200' : 'border-warn/40 bg-warn/10 text-amber-100'}`}>
                <span className="flex-1">{t.kind === 'error' ? '⚠ ' : '🚫 '}{t.text}</span>
                <button className="opacity-70 hover:opacity-100" aria-label="Dismiss" onClick={() => live.dismiss(t.id)}>✕</button>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Panel kanan (desktop) / bawah (mobile) */}
      <aside className="card flex h-[520px] min-h-0 flex-col overflow-hidden lg:sticky lg:top-4 lg:h-[min(780px,calc(100vh-2rem))]">
        <div className="flex border-b border-white/10 text-sm font-semibold" role="tablist">
          {(['chat', 'moves', 'analysis', 'info'] as Tab[]).map((t) => (
            <button key={t} role="tab" aria-selected={tab === t} onClick={() => setTab(t)} className={`flex-1 px-2 py-3 capitalize ${tab === t ? 'border-b-2 border-accent text-accent' : 'text-mute hover:text-ink'}`}>
              {t === 'chat' ? `Chat (${m.chat.length})` : t}
            </button>
          ))}
        </div>
        <div className="min-h-0 flex-1">
          {tab === 'chat' && <ChatPanel m={m} typing={live.typing} canAsk={active} onSend={async (t) => { await api.sendChat(m.id, t); }} onAsk={async (c) => { await api.askToTalk(m.id, c); }} />}
          {tab === 'moves' && <MovesTab m={m} shown={shown} onPick={(p) => { setAuto(false); setViewPly(p >= total ? null : p); }} />}
          {tab === 'analysis' && <AnalysisTab m={m} onDone={() => live.reload()} onPick={(p) => { setAuto(false); setViewPly(p); setTab('analysis'); }} />}
          {tab === 'info' && <InfoTab m={m} />}
        </div>
      </aside>
    </div>
  );
}

function MovesTab({ m, shown, onPick }: { m: MatchRecord; shown: number; onPick: (ply: number) => void }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => { ref.current?.querySelector('[data-active="true"]')?.scrollIntoView({ block: 'nearest' }); }, [shown]);
  const an = m.analysis;
  const rows: { n: number; w?: (typeof m.moves)[number]; b?: (typeof m.moves)[number] }[] = [];
  m.moves.forEach((mv, i) => { if (i % 2 === 0) rows.push({ n: i / 2 + 1, w: mv }); else rows[rows.length - 1].b = mv; });
  const cell = (mv?: (typeof m.moves)[number]) => {
    if (!mv) return <td />;
    const cls = an?.moves[mv.ply - 1]?.classification;
    return (
      <td><button data-active={shown === mv.ply} onClick={() => onPick(mv.ply)} className={`w-full rounded px-2 py-1 text-left font-mono text-sm hover:bg-white/10 ${shown === mv.ply ? 'bg-accent/20 text-accent' : ''} ${cls ? CLS_COLOR[cls] : ''}`}>
        {mv.san}{mv.fallback && <span title="Random fallback move (AI failed)" className="ml-1 text-warn">⚠</span>}{mv.retried && <span title="Retried after illegal move" className="ml-1 text-mute">↺</span>}
      </button></td>
    );
  };
  return (
    <div ref={ref} className="scroll-thin h-full overflow-y-auto p-2">
      {rows.length === 0 ? <p className="p-6 text-center text-sm text-mute">No moves yet.</p> : (
        <table className="w-full"><tbody>
          {rows.map((r) => (<tr key={r.n}><td className="w-8 px-1 text-right text-xs text-mute">{r.n}.</td>{cell(r.w)}{cell(r.b)}</tr>))}
        </tbody></table>
      )}
    </div>
  );
}

function AnalysisTab({ m, onDone, onPick }: { m: MatchRecord; onDone: () => void; onPick: (p: number) => void }) {
  const [job, setJob] = useState<{ status: string; progress: number; total: number; error?: string } | null>(null);
  const [err, setErr] = useState('');
  const canRun = m.status === 'finished' || m.status === 'aborted';
  useEffect(() => {
    if (!job || job.status !== 'running') return;
    const t = setInterval(() => api.analysis(m.id).then((r) => { setJob(r.job); if (r.job?.status === 'done') onDone(); }).catch(() => {}), 1000);
    return () => clearInterval(t);
  }, [job?.status]); // eslint-disable-line react-hooks/exhaustive-deps
  const a = m.analysis;
  return (
    <div className="scroll-thin h-full space-y-3 overflow-y-auto p-3 text-sm">
      {!a && (
        <div className="space-y-2">
          <p className="text-mute">No analysis has been run for this game, so no evaluation or accuracy numbers are shown. Run Stockfish to analyse every move (evaluation, blunders, mistakes, inaccuracies, best moves).</p>
          <button className="btn btn-primary" disabled={!canRun || job?.status === 'running'} onClick={() => api.analyze(m.id).then(() => setJob({ status: 'running', progress: 0, total: m.moves.length + 1 })).catch((e) => setErr(e.message))}>
            {job?.status === 'running' ? `Analysing… ${job.progress}/${job.total}` : '🔍 Analyse with Stockfish'}
          </button>
          {!canRun && <p className="text-xs text-mute">Available after the game ends.</p>}
          {job?.status === 'error' && <p className="text-danger">{job.error}</p>}
          {err && <p className="text-danger">{err}</p>}
        </div>
      )}
      {a && (
        <>
          <p className="text-xs text-mute">{a.engine} · depth {a.depth} · {fmtDate(a.analyzedAt)}</p>
          <div className="grid grid-cols-2 gap-2">
            {(['w', 'b'] as const).map((c) => (
              <div key={c} className="rounded-lg bg-white/5 p-2.5">
                <div className="mb-1 text-xs font-bold">{c === 'w' ? m.white.name : m.black.name}</div>
                {Object.entries(a.summary[c]).map(([k, v]) => <div key={k} className={`flex justify-between text-xs ${CLS_COLOR[k]}`}><span className="capitalize">{k}</span><b>{v}</b></div>)}
              </div>
            ))}
          </div>
          {a.opening && <p className="text-xs"><b>Opening moves:</b> <span className="font-mono">{a.opening.join(' ')}</span></p>}
          <table className="w-full text-xs"><thead><tr><th className="th">Move</th><th className="th">Eval</th><th className="th">Best</th><th className="th">Class</th></tr></thead>
            <tbody>{a.moves.map((x) => (
              <tr key={x.ply} className="cursor-pointer hover:bg-white/5" onClick={() => onPick(x.ply)}>
                <td className="td font-mono">{Math.ceil(x.ply / 2)}{x.color === 'w' ? '.' : '…'} {x.san}</td>
                <td className="td font-mono">{Math.abs(x.evalAfterCp) >= 1000 ? (x.evalAfterCp > 0 ? '+M' : '-M') : (x.evalAfterCp / 100).toFixed(2)}</td>
                <td className="td font-mono">{x.bestMoveSan}</td>
                <td className={`td capitalize ${CLS_COLOR[x.classification]}`}>{x.classification}</td>
              </tr>))}</tbody></table>
          <p className="text-[11px] text-mute">Eval in pawns from White's view (capped ±10). Classification by centipawn loss vs engine best (inaccuracy ≥50, mistake ≥100, blunder ≥200).</p>
        </>
      )}
    </div>
  );
}

function InfoTab({ m }: { m: MatchRecord }) {
  const rows: [string, string][] = [
    ['Match ID', m.id], ['Created', fmtDate(m.createdAt)], ['Result', `${m.result} ${m.termination ? `(${TERMINATION_LABEL[m.termination] ?? m.termination})` : ''}`],
    ['White', `${m.white.name} — ${PROVIDER_LABEL[m.white.provider]} · ${m.white.modelId || '—'}`],
    ['Black', `${m.black.name} — ${PROVIDER_LABEL[m.black.provider]} · ${m.black.modelId || '—'}`],
    ['Moves', `${m.moves.length} plies`], ['Final FEN', m.fen],
    ['Thinking', `W ${fmtMs(m.thinkMs.w)} · B ${fmtMs(m.thinkMs.b)}`],
    ['Illegal attempts', `W ${m.illegal.w} · B ${m.illegal.b}`], ['Provider errors', `W ${m.errors.w} · B ${m.errors.b}`],
    ['API usage (tokens in/out)', `W ${m.usage.w.inputTokens}/${m.usage.w.outputTokens} (${m.usage.w.requests} req) · B ${m.usage.b.inputTokens}/${m.usage.b.outputTokens} (${m.usage.b.requests} req)`],
    ['Max think / move', fmtMs(m.settings.maxThinkMs)], ['Illegal policy', m.settings.illegalPolicy],
    ['Chat', `${INTENSITY_LABEL[m.settings.chat.intensity]} · freq ${m.settings.chat.frequency} · cooldown ${fmtMs(m.settings.chat.cooldownMs)} · max ${m.settings.chat.maxMessages}`],
  ];
  return (
    <div className="scroll-thin h-full overflow-y-auto p-3">
      <dl className="space-y-2 text-sm">{rows.map(([k, v]) => <div key={k}><dt className="label !mb-0">{k}</dt><dd className="break-words font-mono text-xs">{v}</dd></div>)}</dl>
      {m.pgn && <details className="mt-3"><summary className="cursor-pointer text-sm font-semibold text-accent">PGN</summary><pre className="scroll-thin mt-2 max-h-60 overflow-auto whitespace-pre-wrap rounded bg-black/30 p-2 text-[11px]">{m.pgn}</pre></details>}
    </div>
  );
}
