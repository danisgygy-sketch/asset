import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { MatchView } from '../components/MatchView';
import { DemoBadge, ErrorBox, INTENSITY_LABEL, PROVIDER_LABEL, PageHeader, Spinner, fmtDate, resultLabel } from '../components/ui';
import { api, type AppSettings, type MatchSummary, type PlayerRow } from '../lib/api';
import { usePoll } from '../lib/useMatch';

export function ArenaPage() {
  const { id } = useParams();
  if (id) return (<><PageHeader title="Live Arena" sub="AI vs AI — moves, chat and thinking status update in real time." actions={<Link className="btn" to="/arena">+ New match</Link>} /><MatchView id={id} /></>);
  return <ArenaSetup />;
}

function ArenaSetup() {
  const nav = useNavigate();
  const players = usePoll(api.players, 0);
  const settings = usePoll(api.settings, 0);
  const matches = usePoll(api.matches, 4000);
  const [white, setWhite] = useState(''); const [black, setBlack] = useState('');
  const [s, setS] = useState<AppSettings | null>(null);
  const [speed, setSpeed] = useState(800);
  const [err, setErr] = useState(''); const [busy, setBusy] = useState(false);

  useEffect(() => { if (settings.data && !s) { setS(settings.data); setSpeed(settings.data.defaultSpeedMs || 800); } }, [settings.data, s]);
  useEffect(() => {
    const l = players.data;
    if (l && !white && !black && l.length > 1) {
      const ok = l.filter((p) => p.availability.ok);
      const pick = ok.length > 1 ? ok : l;
      setWhite(pick[0].id); setBlack(pick[1].id);
    }
  }, [players.data, white, black]);

  if (players.error) return <ErrorBox error={players.error} />;
  if (!players.data || !s) return <Spinner />;
  const list = players.data;
  const pw = list.find((p) => p.id === white), pb = list.find((p) => p.id === black);
  const problems = [pw, pb].flatMap((p) => (p && !p.availability.ok ? [`${p.name}: ${p.availability.reason}`] : []));
  const demo = [pw, pb].some((p) => p?.provider === 'mock');
  const same = white === black;

  const create = async () => {
    setBusy(true); setErr('');
    try {
      const m = await api.createMatch({ whiteId: white, blackId: black, speedMs: speed, maxPlies: s.maxPlies, illegalPolicy: s.illegalPolicy, chat: s.chat });
      await api.startMatch(m.id);
      nav(`/arena/${m.id}`);
    } catch (e: any) { setErr(e.message); } finally { setBusy(false); }
  };

  const Pick = ({ label, value, set, color }: { label: string; value: string; set: (v: string) => void; color: 'w' | 'b' }) => (
    <div>
      <label className="label flex items-center gap-2"><span className={`inline-block h-3 w-3 rounded-full border ${color === 'w' ? 'border-slate-400 bg-white' : 'border-slate-500 bg-slate-900'}`} />{label}</label>
      <select className="input" value={value} onChange={(e) => set(e.target.value)}>
        {list.map((p) => <option key={p.id} value={p.id}>{p.name} — {PROVIDER_LABEL[p.provider]}{p.modelId ? ` · ${p.modelId}` : ''}{!p.availability.ok ? ' (unavailable)' : ''}</option>)}
      </select>
    </div>
  );
  const swap = () => { setWhite(black); setBlack(white); };
  const active = (matches.data ?? []).filter((m) => m.status === 'running' || m.status === 'paused');

  return (
    <>
      <PageHeader title="AI Arena" sub="Pick two players, choose who plays White, and watch them play — and talk — automatically." />
      <div className="grid gap-4 lg:grid-cols-[1fr_380px]">
        <div className="card space-y-4 p-4 sm:p-5">
          <div className="grid items-end gap-3 sm:grid-cols-[1fr_auto_1fr]">
            <Pick label="White" value={white} set={setWhite} color="w" />
            <button className="btn mb-0.5 justify-self-center" onClick={swap} aria-label="Swap colors" title="Swap colors">⇄</button>
            <Pick label="Black" value={black} set={setBlack} color="b" />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label className="label" htmlFor="sp">Game speed (pause between moves)</label>
              <select id="sp" className="input" value={speed} onChange={(e) => setSpeed(Number(e.target.value))}>
                <option value={0}>Instant</option><option value={300}>Fast (0.3s)</option><option value={800}>Normal (0.8s)</option><option value={1500}>Relaxed (1.5s)</option><option value={3000}>Slow (3s)</option>
              </select>
            </div>
            <div>
              <label className="label" htmlFor="ci">Chat intensity</label>
              <select id="ci" className="input" value={s.chat.intensity} onChange={(e) => setS({ ...s, chat: { ...s.chat, intensity: e.target.value } })}>
                {Object.entries(INTENSITY_LABEL).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
              </select>
            </div>
            <div>
              <label className="label" htmlFor="cf">Chat frequency: {Math.round(s.chat.frequency * 100)}%</label>
              <input id="cf" type="range" min={0} max={1} step={0.05} value={s.chat.frequency} className="w-full accent-cyan-400" onChange={(e) => setS({ ...s, chat: { ...s.chat, frequency: Number(e.target.value) } })} />
            </div>
            <div>
              <label className="label" htmlFor="mp">Max plies (cost cap)</label>
              <input id="mp" className="input" type="number" min={20} max={1000} value={s.maxPlies} onChange={(e) => setS({ ...s, maxPlies: Number(e.target.value) })} />
            </div>
          </div>
          {demo && <div className="rounded-lg border border-warn/30 bg-warn/10 p-3 text-sm text-warn"><DemoBadge /> A Mock AI is selected. This match is a demo — not a contest between real models.</div>}
          {same && <p className="text-sm text-danger">Pick two different players.</p>}
          {problems.map((p) => <p key={p} className="text-sm text-danger">⚠ {p}. Configure it in <Link className="underline" to="/settings">Settings</Link> / <Link className="underline" to="/players">Players</Link>.</p>)}
          {err && <ErrorBox error={err} />}
          <div className="flex flex-wrap gap-2">
            <button className="btn btn-primary min-w-40" disabled={busy || same || problems.length > 0 || !white || !black} onClick={create}>{busy ? 'Starting…' : '▶ Start match'}</button>
            <Link to="/players" className="btn">Manage players</Link>
          </div>
          <p className="text-xs text-mute">Real API matches spend tokens on every move. Token usage is tracked under Settings → Usage.</p>
        </div>
        <div className="space-y-3">
          <h2 className="text-sm font-bold uppercase tracking-wide text-mute">Live now</h2>
          {active.length === 0 && <div className="card p-4 text-sm text-mute">No running matches.</div>}
          {active.map((m) => <MatchRow key={m.id} m={m} />)}
        </div>
      </div>
    </>
  );
}

export function MatchRow({ m, to }: { m: MatchSummary; to?: string }) {
  return (
    <Link to={to ?? `/arena/${m.id}`} className="card block p-3 transition hover:border-accent/50">
      <div className="flex items-center gap-2 text-sm">
        <b className="truncate">{m.white.name}</b><span className="text-mute">vs</span><b className="truncate">{m.black.name}</b>
        {m.demo && <DemoBadge />}<span className="ml-auto badge">{m.status}</span>
      </div>
      <div className="mt-1 flex flex-wrap gap-x-3 text-xs text-mute">
        <span>{m.moveCount} plies</span>{m.status === 'finished' && <span>{resultLabel(m)} ({m.result})</span>}<span>{fmtDate(m.createdAt)}</span>
      </div>
    </Link>
  );
}
