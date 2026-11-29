import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { MatchView } from '../components/MatchView';
import { Empty, ErrorBox, PageHeader, Spinner, TERMINATION_LABEL, fmtDate, resultLabel, DemoBadge } from '../components/ui';
import { api, pgnUrl } from '../lib/api';
import { usePoll } from '../lib/useMatch';

export function HistoryPage() {
  const { id } = useParams();
  if (id) return (<><PageHeader title="Match replay" sub="Step through every move, read the AI chat, and run Stockfish analysis." actions={<Link className="btn" to="/history">← History</Link>} /><MatchView id={id} /></>);
  return <HistoryList />;
}

function HistoryList() {
  const { data, error, reload } = usePoll(api.matches, 5000);
  const [q, setQ] = useState('');
  if (error) return <ErrorBox error={error} />;
  if (!data) return <Spinner />;
  const rows = data.filter((m) => `${m.white.name} ${m.black.name}`.toLowerCase().includes(q.toLowerCase()));
  return (
    <>
      <PageHeader title="Match History" sub="Every match is saved (moves, PGN, final FEN and chat) and survives server restarts." actions={<input className="input !w-56" placeholder="Filter by player…" value={q} onChange={(e) => setQ(e.target.value)} />} />
      {rows.length === 0 ? <Empty>No matches yet. <Link className="text-accent underline" to="/arena">Start one</Link>.</Empty> : (
        <div className="card overflow-x-auto">
          <table className="w-full min-w-[640px]">
            <thead><tr><th className="th">Date</th><th className="th">White</th><th className="th">Black</th><th className="th">Result</th><th className="th">Plies</th><th className="th"></th></tr></thead>
            <tbody>
              {rows.map((m) => (
                <tr key={m.id} className="hover:bg-white/[.03]">
                  <td className="td whitespace-nowrap text-xs text-mute">{fmtDate(m.createdAt)}</td>
                  <td className="td font-semibold"><Link to={`/history/${m.id}`}>{m.white.name}</Link> {m.demo && <DemoBadge />}</td>
                  <td className="td font-semibold"><Link to={`/history/${m.id}`}>{m.black.name}</Link></td>
                  <td className="td">{m.status === 'finished' ? <><b className="font-mono">{m.result}</b> <span className="text-xs text-mute">{TERMINATION_LABEL[m.termination ?? ''] ?? ''}</span></> : <span className="badge">{m.status}</span>}</td>
                  <td className="td">{m.moveCount}</td>
                  <td className="td whitespace-nowrap text-right">
                    <Link className="btn mr-1.5 !min-h-8" to={`/history/${m.id}`}>Replay</Link>
                    {m.moveCount > 0 && <a className="btn !min-h-8" href={pgnUrl(m.id)} download>PGN</a>}
                    {m.status !== 'running' && <button className="btn btn-ghost !min-h-8" aria-label="Delete" onClick={() => confirm(`Delete match ${resultLabel(m)}?`) && api.deleteMatch(m.id).then(reload).catch((e) => alert(e.message))}>🗑</button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}
