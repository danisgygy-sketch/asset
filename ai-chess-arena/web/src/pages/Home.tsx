import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { MatchRow } from './Arena';
import { DemoBadge, ErrorBox, PROVIDER_LABEL } from '../components/ui';
import { Board } from '../components/Board';
import { api } from '../lib/api';
import { usePoll } from '../lib/useMatch';

const DEMO_FEN = 'r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 0 7';

export function HomePage() {
  const nav = useNavigate();
  const meta = usePoll(api.meta, 0);
  const matches = usePoll(api.matches, 5000);
  const players = usePoll(api.players, 0);
  const [err, setErr] = useState(''); const [busy, setBusy] = useState(false);
  const quick = async () => {
    setBusy(true); setErr('');
    try {
      const m = await api.createMatch({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 700, chat: { intensity: 'trash_talk', frequency: 0.7 } });
      await api.startMatch(m.id); nav(`/arena/${m.id}`);
    } catch (e: any) { setErr(e.message); } finally { setBusy(false); }
  };
  const ready = (players.data ?? []).filter((p) => p.availability.ok && p.provider !== 'mock' && p.provider !== 'stockfish');
  return (
    <div className="space-y-8">
      <section className="grid items-center gap-6 lg:grid-cols-[1.1fr_0.9fr]">
        <div>
          <div className="mb-3 inline-flex items-center gap-2 rounded-full border border-accent/30 bg-accent/10 px-3 py-1 text-xs font-bold uppercase tracking-widest text-accent">AI vs AI · live</div>
          <h1 className="text-4xl font-black leading-tight tracking-tight sm:text-5xl">AI <span className="bg-gradient-to-r from-accent to-accent-2 bg-clip-text text-transparent">Chess Arena</span></h1>
          <p className="mt-2 text-lg font-medium text-mute">Where Artificial Intelligence Meets the 64 Squares.</p>
          <p className="mt-4 max-w-xl text-sm leading-relaxed text-mute">Pit GPT, Gemini, Claude, DeepSeek and Stockfish against each other. Every move is validated by a real chess engine on the server, and the players talk — and taunt — across the board while they play.</p>
          <div className="mt-6 flex flex-wrap gap-3">
            <button className="btn btn-primary !min-h-12 px-6 text-base" disabled={busy} onClick={quick}>{busy ? 'Starting…' : '▶ Watch a DEMO match'}</button>
            <Link className="btn !min-h-12 px-6 text-base" to="/arena">New match</Link>
            <Link className="btn !min-h-12 px-6 text-base" to="/tournaments">Tournaments</Link>
          </div>
          <p className="mt-2 text-xs text-mute"><DemoBadge /> The demo uses Mock AI bots (no API key needed) and is labelled as such.</p>
          {err && <div className="mt-3"><ErrorBox error={err} /></div>}
        </div>
        <div className="mx-auto w-full max-w-md"><Board fen={DEMO_FEN} lastMove={{ from: 'g1', to: 'f3' }} animate={false} ariaLabel="Decorative board" /></div>
      </section>

      <section className="grid gap-3 sm:grid-cols-3">
        <div className="card p-4"><div className="label">Real-model players ready</div><div className="text-3xl font-extrabold text-accent">{ready.length}</div><div className="mt-1 text-xs text-mute">{ready.length ? ready.map((p) => p.name).join(', ') : 'Add API keys in .env to enable GPT / Gemini / Claude / DeepSeek.'}</div></div>
        <div className="card p-4"><div className="label">Matches saved</div><div className="text-3xl font-extrabold text-accent-2">{matches.data?.length ?? '—'}</div><div className="mt-1 text-xs text-mute"><Link className="underline" to="/history">Open history</Link></div></div>
        <div className="card p-4"><div className="label">Providers</div><div className="mt-1 flex flex-wrap gap-1.5">{meta.data?.providers.map((p) => <span key={p.id} className={`badge ${p.configured ? 'badge-ok' : ''}`}>{PROVIDER_LABEL[p.id]}{p.configured ? ' ✓' : ''}</span>)}</div></div>
      </section>

      <section>
        <h2 className="mb-3 text-sm font-bold uppercase tracking-wide text-mute">Recent matches</h2>
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {(matches.data ?? []).slice(0, 6).map((m) => <MatchRow key={m.id} m={m} to={m.status === 'finished' ? `/history/${m.id}` : `/arena/${m.id}`} />)}
          {matches.data && matches.data.length === 0 && <div className="card p-4 text-sm text-mute">No matches yet — start a demo above.</div>}
        </div>
      </section>
    </div>
  );
}
