import { useEffect, useState } from 'react';
import { Avatar, DemoBadge, ErrorBox, PERSONA_LABEL, PROVIDER_LABEL, PageHeader, STYLE_LABEL, Spinner } from '../components/ui';
import { api, type Meta, type PlayerRow } from '../lib/api';
import { usePoll } from '../lib/useMatch';

const blank = { name: '', provider: 'anthropic', modelId: '', persona: 'competitive', playStyle: 'balanced', temperature: '' as string | number, maxTokens: '' as string | number, chatEnabled: true, chatVoiceId: '', color: '#22d3ee', engine: { skillLevel: 20, moveTimeMs: 400 } };

export function PlayersPage() {
  const players = usePoll(api.players, 0);
  const [meta, setMeta] = useState<Meta | null>(null);
  const [edit, setEdit] = useState<any | null>(null);
  useEffect(() => { api.meta().then(setMeta).catch(() => {}); }, []);
  if (players.error) return <ErrorBox error={players.error} />;
  if (!players.data || !meta) return <Spinner />;
  return (
    <>
      <PageHeader title="AI Player Manager" sub="Add, edit and remove AI players. Model IDs and personas are configurable; API keys live only in the server's .env." actions={<button className="btn btn-primary" onClick={() => setEdit({ ...blank })}>+ Add AI</button>} />
      {edit && <PlayerForm initial={edit} meta={meta} players={players.data} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); players.reload(); }} />}
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
        {players.data.map((p) => (
          <div key={p.id} className="card flex flex-col gap-3 p-4">
            <div className="flex items-start gap-3">
              <Avatar name={p.name} color={p.color} size={44} />
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2"><b className="truncate text-base">{p.name}</b>{p.provider === 'mock' && <DemoBadge />}</div>
                <div className="truncate text-xs text-mute">{PROVIDER_LABEL[p.provider]} · <span className="font-mono">{p.modelId || 'no model set'}</span></div>
              </div>
              <span className={`badge ${p.availability.ok ? 'badge-ok' : 'badge-bad'}`} title={p.availability.reason}>{p.availability.ok ? 'ready' : 'unavailable'}</span>
            </div>
            {!p.availability.ok && <p className="text-xs text-warn">{p.availability.reason}</p>}
            <div className="flex flex-wrap gap-1.5 text-xs">
              <span className="badge">{PERSONA_LABEL[p.persona]}</span><span className="badge">{STYLE_LABEL[p.playStyle]}</span>
              <span className="badge">chat {p.chatEnabled ? 'on' : 'off'}</span>
              {p.temperature !== undefined && <span className="badge">temp {p.temperature}</span>}
              {p.provider === 'stockfish' && <span className="badge">skill {p.engine?.skillLevel ?? 20}</span>}
              <span className="badge">Elo {p.elo}</span>
            </div>
            <div className="mt-auto flex gap-2">
              <button className="btn flex-1" onClick={() => setEdit({ ...blank, ...p, temperature: p.temperature ?? '', maxTokens: p.maxTokens ?? '', chatVoiceId: p.chatVoiceId ?? '', _id: p.id })}>Edit</button>
              <button className="btn btn-danger" onClick={() => confirm(`Delete ${p.name}?`) && api.deletePlayer(p.id).then(players.reload).catch((e) => alert(e.message))}>Delete</button>
            </div>
          </div>
        ))}
      </div>
    </>
  );
}

function PlayerForm({ initial, meta, players, onClose, onSaved }: { initial: any; meta: Meta; players: PlayerRow[]; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState(initial);
  const [err, setErr] = useState(''); const [busy, setBusy] = useState(false);
  const isEdit = !!f._id;
  const set = (k: string, v: any) => setF((x: any) => ({ ...x, [k]: v }));
  const prov = meta.providers.find((p) => p.id === f.provider);
  const save = async () => {
    setBusy(true); setErr('');
    const body = { name: f.name, provider: f.provider, modelId: f.modelId, persona: f.persona, playStyle: f.playStyle, chatEnabled: f.chatEnabled, color: f.color, chatVoiceId: f.chatVoiceId,
      temperature: f.temperature === '' ? null : Number(f.temperature), maxTokens: f.maxTokens === '' ? null : Number(f.maxTokens), engine: f.provider === 'stockfish' ? f.engine : undefined };
    try { isEdit ? await api.updatePlayer(f._id, body) : await api.createPlayer(body); onSaved(); } catch (e: any) { setErr(e.message); } finally { setBusy(false); }
  };
  return (
    <div className="card mb-4 space-y-3 border-accent/40 p-4 sm:p-5">
      <h2 className="text-lg font-bold">{isEdit ? `Edit ${initial.name}` : 'Add AI player'}</h2>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <div><label className="label">Name</label><input className="input" value={f.name} maxLength={40} onChange={(e) => set('name', e.target.value)} /></div>
        <div><label className="label">Provider</label>
          <select className="input" value={f.provider} onChange={(e) => set('provider', e.target.value)}>{meta.providers.map((p) => <option key={p.id} value={p.id}>{PROVIDER_LABEL[p.id]}{!p.configured ? ' (no API key)' : ''}</option>)}</select></div>
        <div><label className="label">Model ID</label><input className="input font-mono" value={f.modelId} placeholder={prov?.defaultModel || 'as shown in provider docs'} onChange={(e) => set('modelId', e.target.value)} />
          <p className="mt-1 text-[11px] text-mute">Exact ID from the provider's model list. Not validated here.</p></div>
        <div><label className="label">Persona (chat)</label><select className="input" value={f.persona} onChange={(e) => set('persona', e.target.value)}>{meta.personas.map((p) => <option key={p} value={p}>{PERSONA_LABEL[p]}</option>)}</select></div>
        <div><label className="label">Play style</label><select className="input" value={f.playStyle} onChange={(e) => set('playStyle', e.target.value)}>{meta.playStyles.map((p) => <option key={p} value={p}>{STYLE_LABEL[p]}</option>)}</select>
          <p className="mt-1 text-[11px] text-mute">An instruction to the model, not a guarantee.</p></div>
        <div><label className="label">Avatar color</label><input type="color" className="input !p-1" value={f.color} onChange={(e) => set('color', e.target.value)} /></div>
        {['openai', 'gemini', 'anthropic', 'deepseek'].includes(f.provider) && (<>
          <div><label className="label">Temperature (optional)</label><input className="input" type="number" step="0.1" min={0} max={2} value={f.temperature} placeholder="provider default" onChange={(e) => set('temperature', e.target.value)} />
            <p className="mt-1 text-[11px] text-mute">Some models reject it; the server then retries once without it.</p></div>
          <div><label className="label">Max tokens (optional)</label><input className="input" type="number" min={16} max={4000} value={f.maxTokens} placeholder="server default" onChange={(e) => set('maxTokens', e.target.value)} /></div>
        </>)}
        {f.provider === 'stockfish' && (<>
          <div><label className="label">Skill level (0–20)</label><input className="input" type="number" min={0} max={20} value={f.engine.skillLevel} onChange={(e) => set('engine', { ...f.engine, skillLevel: Number(e.target.value) })} /></div>
          <div><label className="label">Move time (ms)</label><input className="input" type="number" min={20} max={10000} value={f.engine.moveTimeMs} onChange={(e) => set('engine', { ...f.engine, moveTimeMs: Number(e.target.value) })} /></div>
          <div><label className="label">Chat voice</label>
            <select className="input" value={f.chatVoiceId} onChange={(e) => set('chatVoiceId', e.target.value)}>
              <option value="">Built-in engine comments (canned)</option>
              {players.filter((p) => p.provider !== 'stockfish' && p.id !== f._id).map((p) => <option key={p.id} value={p.id}>LLM persona of {p.name}</option>)}
            </select>
            <p className="mt-1 text-[11px] text-mute">Stockfish is an engine, not a language model. Pair it with an LLM voice, or use labelled canned comments.</p></div>
        </>)}
        <label className="flex items-center gap-2 self-end pb-2 text-sm"><input type="checkbox" checked={f.chatEnabled} onChange={(e) => set('chatEnabled', e.target.checked)} /> Chat enabled</label>
      </div>
      {err && <ErrorBox error={err} />}
      <div className="flex gap-2"><button className="btn btn-primary" disabled={busy || !f.name.trim()} onClick={save}>{busy ? 'Saving…' : 'Save'}</button><button className="btn" onClick={onClose}>Cancel</button></div>
    </div>
  );
}
