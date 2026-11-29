import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Avatar, DemoBadge, Empty, ErrorBox, INTENSITY_LABEL, PageHeader, Spinner, fmtDate } from '../components/ui';
import { api, type Meta, type PlayerRow, type Tournament } from '../lib/api';
import { usePoll } from '../lib/useMatch';

const FORMAT_LABEL: Record<string, string> = { single: 'Single Match', bo3: 'Best of 3', bo5: 'Best of 5', round_robin: 'Round Robin', double_round_robin: 'Double Round Robin', knockout: 'Knockout' };
const FORMAT_HELP: Record<string, string> = {
  single: 'Exactly 2 players, one game.', bo3: 'Exactly 2 players; first to 2 points (alternating colors, up to 2 tiebreak games).', bo5: 'Exactly 2 players; first to 3 points.',
  round_robin: '3–12 players; everyone plays everyone once (bye if odd).', double_round_robin: '3–12 players; two games per pair with colors swapped.',
  knockout: '3–16 players; seeded by Elo with byes, 1/3/5 games per tie, higher seed advances if still tied. (Double elimination: not implemented.)',
};

export function TournamentsPage() {
  const { id } = useParams();
  return id ? <TournamentDetail id={id} /> : <TournamentList />;
}

function TournamentList() {
  const { data, error, reload } = usePoll(api.tournaments, 4000);
  const [creating, setCreating] = useState(false);
  if (error) return <ErrorBox error={error} />;
  if (!data) return <Spinner />;
  return (
    <>
      <PageHeader title="Tournaments" sub="Automatic pairings, scheduling, standings and tie-breaks." actions={<button className="btn btn-primary" onClick={() => setCreating(true)}>+ New tournament</button>} />
      {creating && <TournamentForm onClose={() => setCreating(false)} onCreated={() => { setCreating(false); reload(); }} />}
      {data.length === 0 && !creating ? <Empty>No tournaments yet.</Empty> : (
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {data.map((t) => (
            <Link key={t.id} to={`/tournaments/${t.id}`} className="card p-4 transition hover:border-accent/50">
              <div className="flex items-center gap-2"><b className="truncate text-base">{t.name}</b>{t.demo && <DemoBadge />}<span className="badge ml-auto">{t.status}</span></div>
              <div className="mt-1 text-xs text-mute">{FORMAT_LABEL[t.format]} · {t.playerIds.length} players · {fmtDate(t.createdAt)}</div>
              {t.standings[0] && t.status !== 'created' && <div className="mt-2 text-sm">Leader: <b>{t.standings[0].playerId}</b> · {t.standings[0].points} pts</div>}
            </Link>
          ))}
        </div>
      )}
    </>
  );
}

function TournamentForm({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const nav = useNavigate();
  const [meta, setMeta] = useState<Meta | null>(null);
  const [players, setPlayers] = useState<PlayerRow[]>([]);
  const [f, setF] = useState({ name: 'AI Championship', format: 'round_robin', gamesPerTie: 1, tieBreak: 'sonneborn_berger', parallel: 1, speedMs: 300, maxPlies: 120, intensity: 'competitive', frequency: 0.3 });
  const [sel, setSel] = useState<string[]>([]);
  const [err, setErr] = useState(''); const [busy, setBusy] = useState(false);
  useEffect(() => { api.meta().then(setMeta); api.players().then((l) => { setPlayers(l); setSel(l.filter((p) => p.availability.ok).slice(0, 3).map((p) => p.id)); }); }, []);
  if (!meta) return <Spinner />;
  const set = (k: string, v: any) => setF((x) => ({ ...x, [k]: v }));
  const toggle = (id: string) => setSel((s) => (s.includes(id) ? s.filter((x) => x !== id) : [...s, id]));
  const create = async (start: boolean) => {
    setBusy(true); setErr('');
    try {
      const t = await api.createTournament({ name: f.name, format: f.format, playerIds: sel, gamesPerTie: f.gamesPerTie, tieBreak: f.tieBreak, parallel: f.parallel,
        matchSettings: { speedMs: f.speedMs, maxPlies: f.maxPlies, chat: { intensity: f.intensity, frequency: f.frequency } } });
      if (start) await api.tAction(t.id, 'start');
      onCreated(); nav(`/tournaments/${t.id}`);
    } catch (e: any) { setErr(e.message); } finally { setBusy(false); }
  };
  return (
    <div className="card mb-4 space-y-4 border-accent/40 p-4 sm:p-5">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="lg:col-span-2"><label className="label">Name</label><input className="input" value={f.name} onChange={(e) => set('name', e.target.value)} /></div>
        <div><label className="label">Format</label><select className="input" value={f.format} onChange={(e) => set('format', e.target.value)}>{meta.formats.map((x) => <option key={x} value={x}>{FORMAT_LABEL[x]}</option>)}</select></div>
        {f.format === 'knockout' && <div><label className="label">Games per tie</label><select className="input" value={f.gamesPerTie} onChange={(e) => set('gamesPerTie', Number(e.target.value))}><option value={1}>1</option><option value={3}>Best of 3</option><option value={5}>Best of 5</option></select></div>}
        <div><label className="label">Tie-break</label><select className="input" value={f.tieBreak} onChange={(e) => set('tieBreak', e.target.value)}><option value="sonneborn_berger">Sonneborn–Berger</option><option value="wins">Most wins</option><option value="seed">Seed (Elo)</option></select></div>
        <div><label className="label">Parallel games</label><select className="input" value={f.parallel} onChange={(e) => set('parallel', Number(e.target.value))}>{[1, 2, 3, 4].map((n) => <option key={n}>{n}</option>)}</select></div>
        <div><label className="label">Speed (ms between moves)</label><input className="input" type="number" min={0} max={10000} value={f.speedMs} onChange={(e) => set('speedMs', Number(e.target.value))} /></div>
        <div><label className="label">Max plies / game</label><input className="input" type="number" min={20} max={1000} value={f.maxPlies} onChange={(e) => set('maxPlies', Number(e.target.value))} /></div>
        <div><label className="label">Chat</label><select className="input" value={f.intensity} onChange={(e) => set('intensity', e.target.value)}>{Object.entries(INTENSITY_LABEL).map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
      </div>
      <p className="text-xs text-mute">{FORMAT_HELP[f.format]} Scoring: win 1 · draw ½ · loss 0.</p>
      <div>
        <label className="label">Participants ({sel.length})</label>
        <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          {players.map((p) => (
            <label key={p.id} className={`card flex cursor-pointer items-center gap-2 p-2 text-sm ${sel.includes(p.id) ? 'border-accent' : ''} ${!p.availability.ok ? 'opacity-50' : ''}`}>
              <input type="checkbox" disabled={!p.availability.ok} checked={sel.includes(p.id)} onChange={() => toggle(p.id)} />
              <Avatar name={p.name} color={p.color} size={24} /><span className="truncate font-semibold">{p.name}</span>{p.provider === 'mock' && <DemoBadge />}<span className="ml-auto text-xs text-mute">{p.elo}</span>
            </label>
          ))}
        </div>
      </div>
      {err && <ErrorBox error={err} />}
      <div className="flex flex-wrap gap-2"><button className="btn btn-primary" disabled={busy} onClick={() => create(true)}>Create &amp; start</button><button className="btn" disabled={busy} onClick={() => create(false)}>Create only</button><button className="btn btn-ghost" onClick={onClose}>Cancel</button></div>
    </div>
  );
}

function TournamentDetail({ id }: { id: string }) {
  const { data: t, error, reload } = usePoll(() => api.tournament(id), 2000, [id]);
  const players = usePoll(api.players, 0);
  const [err, setErr] = useState('');
  if (error) return <ErrorBox error={error} />;
  if (!t || !players.data) return <Spinner />;
  const name = (pid: string | null | undefined) => (pid ? players.data!.find((p) => p.id === pid)?.name ?? pid : 'BYE');
  const act = (a: 'start' | 'pause' | 'resume' | 'abort') => api.tAction(t.id, a).then(reload).catch((e) => setErr(e.message));
  return (
    <>
      <PageHeader title={t.name} sub={`${FORMAT_LABEL[t.format]} · ${t.playerIds.length} players · tie-break: ${t.settings.tieBreak.replace('_', '–')}`}
        actions={<>
          <Link className="btn" to="/tournaments">← All</Link>
          {t.status === 'created' && <button className="btn btn-primary" onClick={() => act('start')}>▶ Start</button>}
          {t.status === 'running' && <button className="btn" onClick={() => act('pause')}>⏸ Pause</button>}
          {t.status === 'paused' && <button className="btn btn-primary" onClick={() => act('resume')}>▶ Resume</button>}
          {(t.status === 'running' || t.status === 'paused') && <button className="btn btn-danger" onClick={() => confirm('Abort tournament and running games?') && act('abort')}>■ Abort</button>}
          {t.status !== 'running' && <button className="btn btn-ghost" onClick={() => confirm('Delete tournament?') && api.deleteTournament(t.id).then(() => (location.href = '/tournaments')).catch((e) => setErr(e.message))}>🗑</button>}
        </>} />
      <div className="mb-3 flex flex-wrap items-center gap-2"><span className="badge badge-ok">{t.status}</span>{t.demo && <DemoBadge />}{t.note && <span className="text-sm text-warn">{t.note}</span>}</div>
      {err && <ErrorBox error={err} />}
      {t.status === 'finished' && t.winnerId && <div className="card mb-4 border-accent-2/50 p-4 text-center text-xl font-extrabold">🏆 {name(t.winnerId)} wins the tournament</div>}
      {t.status === 'finished' && !t.winnerId && <div className="card mb-4 p-4 text-center font-bold">Tournament ended without a single winner (drawn series).</div>}
      <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)]">
        <div className="card overflow-x-auto">
          <h2 className="p-3 pb-0 text-sm font-bold uppercase tracking-wide text-mute">Standings</h2>
          <table className="w-full min-w-[420px]"><thead><tr><th className="th">#</th><th className="th">Player</th><th className="th">P</th><th className="th">W</th><th className="th">D</th><th className="th">L</th><th className="th">Pts</th><th className="th" title="Sonneborn–Berger">SB</th></tr></thead>
            <tbody>{t.standings.map((r) => (<tr key={r.playerId}><td className="td text-mute">{r.rank}</td><td className="td font-semibold">{name(r.playerId)}</td><td className="td">{r.played}</td><td className="td">{r.wins}</td><td className="td">{r.draws}</td><td className="td">{r.losses}</td><td className="td text-lg font-extrabold text-accent">{r.points}</td><td className="td text-mute">{r.sonnebornBerger.toFixed(2)}</td></tr>))}</tbody></table>
        </div>
        <div className="space-y-3">
          {t.rounds.map((r) => (
            <div key={r.round} className="card p-3">
              <h3 className="mb-2 text-sm font-bold uppercase tracking-wide text-mute">Round {r.round}</h3>
              <div className="space-y-1.5">
                {r.pairings.map((p) => (
                  <div key={p.id} className="flex flex-wrap items-center gap-x-2 gap-y-1 rounded-lg bg-white/[.04] px-3 py-2 text-sm">
                    <b className={p.winnerId === p.a ? 'text-accent-2' : ''}>{name(p.a)}</b><span className="text-mute">vs</span><b className={p.winnerId === p.b ? 'text-accent-2' : ''}>{name(p.b)}</b>
                    {p.bye && <span className="badge">bye</span>}
                    <span className="ml-auto flex flex-wrap gap-1">
                      {p.games.map((g) => (g.matchId ? <Link key={g.index} to={g.status === 'running' ? `/arena/${g.matchId}` : `/history/${g.matchId}`} className={`badge ${g.status === 'running' ? 'badge-ok' : 'badge-comment'}`}>{g.status === 'running' ? 'LIVE' : g.result}</Link> : null))}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      </div>
    </>
  );
}
export type { Tournament };
