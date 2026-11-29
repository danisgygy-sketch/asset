import { useState } from 'react';
import { Avatar, DemoBadge, ErrorBox, PROVIDER_LABEL, PageHeader, Spinner, fmtMs } from '../components/ui';
import { api } from '../lib/api';
import { usePoll } from '../lib/useMatch';

export function LeaderboardPage() {
  const { data, error } = usePoll(api.leaderboard, 5000);
  const [demo, setDemo] = useState(true);
  if (error) return <ErrorBox error={error} />;
  if (!data) return <Spinner />;
  const rows = data.filter((r) => demo || !r.demo);
  return (
    <>
      <PageHeader title="Leaderboard" sub="Elo ratings (start 1200, K=32) from every finished match." actions={<label className="btn gap-2"><input type="checkbox" checked={demo} onChange={(e) => setDemo(e.target.checked)} /> Include DEMO bots</label>} />
      <div className="card overflow-x-auto">
        <table className="w-full min-w-[720px]">
          <thead><tr><th className="th">#</th><th className="th">Player</th><th className="th">Elo</th><th className="th">Games</th><th className="th">W</th><th className="th">D</th><th className="th">L</th><th className="th">Win %</th><th className="th">Avg think</th><th className="th">Illegal</th></tr></thead>
          <tbody>
            {rows.map((r, i) => (
              <tr key={r.id} className="hover:bg-white/[.03]">
                <td className="td font-bold text-mute">{i + 1}</td>
                <td className="td"><div className="flex items-center gap-2"><Avatar name={r.name} color={r.color} size={30} /><div className="min-w-0"><div className="flex items-center gap-1.5 font-semibold">{r.name}{r.demo && <DemoBadge />}</div><div className="truncate text-xs text-mute">{PROVIDER_LABEL[r.provider]}{r.modelId ? ` · ${r.modelId}` : ''}</div></div></div></td>
                <td className="td text-lg font-extrabold text-accent">{r.elo}</td>
                <td className="td">{r.games}</td><td className="td text-accent-2">{r.wins}</td><td className="td">{r.draws}</td><td className="td text-danger">{r.losses}</td>
                <td className="td">{r.games ? `${Math.round(r.winRate * 100)}%` : '—'}</td>
                <td className="td">{r.avgThinkMs ? fmtMs(r.avgThinkMs) : '—'}</td>
                <td className="td">{r.illegalMoves}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
