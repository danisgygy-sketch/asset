import { useEffect, useState } from 'react';
import { ErrorBox, INTENSITY_LABEL, PROVIDER_LABEL, PageHeader, Spinner, fmtTime } from '../components/ui';
import { api, type AppSettings, type Meta } from '../lib/api';
import { usePoll } from '../lib/useMatch';

export function SettingsPage() {
  const [meta, setMeta] = useState<Meta | null>(null);
  const [s, setS] = useState<AppSettings | null>(null);
  const [msg, setMsg] = useState(''); const [err, setErr] = useState('');
  const usage = usePoll(api.usage, 5000);
  useEffect(() => { api.meta().then(setMeta).catch((e) => setErr(e.message)); api.settings().then(setS).catch((e) => setErr(e.message)); }, []);
  if (!meta || !s) return err ? <ErrorBox error={err} /> : <Spinner />;
  const save = () => api.saveSettings(s).then((x) => { setS(x); setErr(''); setMsg('Saved'); setTimeout(() => setMsg(''), 2000); }).catch((e) => setErr(e.message));
  const num = (k: keyof AppSettings, label: string, min: number, max: number, help?: string) => (
    <div><label className="label">{label}</label><input className="input" type="number" min={min} max={max} value={s[k] as number} onChange={(e) => setS({ ...s, [k]: Number(e.target.value) })} />{help && <p className="mt-1 text-[11px] text-mute">{help}</p>}</div>
  );
  return (
    <>
      <PageHeader title="Settings" sub="Cost controls, defaults, provider status and API usage." />
      <div className="grid gap-4 lg:grid-cols-2">
        <div className="card space-y-3 p-4">
          <h2 className="font-bold">Cost &amp; safety limits</h2>
          <div className="grid gap-3 sm:grid-cols-2">
            {num('maxConcurrentGames', 'Max simultaneous games', 1, 10)}
            {num('maxThinkMs', 'Max thinking time / move (ms)', 1000, 120000, 'A move exceeding this counts as a provider error.')}
            {num('maxPlies', 'Max plies / game', 20, 1000, 'Games hitting this are adjudicated as a draw.')}
            {num('defaultSpeedMs', 'Default speed (ms between moves)', 0, 10000)}
            {num('maxIllegalIncidents', 'Forfeit after N failed moves', 1, 20, 'Consecutive illegal/failed moves per player.')}
            <div><label className="label">Illegal move policy</label><select className="input" value={s.illegalPolicy} onChange={(e) => setS({ ...s, illegalPolicy: e.target.value as any })}><option value="fallback">Retry once, then random legal move</option><option value="forfeit">Retry once, then forfeit</option></select></div>
          </div>
          <h2 className="pt-2 font-bold">Chat defaults</h2>
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="label">Intensity</label><select className="input" value={s.chat.intensity} onChange={(e) => setS({ ...s, chat: { ...s.chat, intensity: e.target.value } })}>{Object.entries(INTENSITY_LABEL).map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
            <div><label className="label">Frequency: {Math.round(s.chat.frequency * 100)}%</label><input type="range" className="w-full accent-cyan-400" min={0} max={1} step={0.05} value={s.chat.frequency} onChange={(e) => setS({ ...s, chat: { ...s.chat, frequency: Number(e.target.value) } })} /></div>
            <div><label className="label">Cooldown per player (ms)</label><input className="input" type="number" min={0} max={120000} value={s.chat.cooldownMs} onChange={(e) => setS({ ...s, chat: { ...s.chat, cooldownMs: Number(e.target.value) } })} /></div>
            <div><label className="label">Max messages / match</label><input className="input" type="number" min={0} max={500} value={s.chat.maxMessages} onChange={(e) => setS({ ...s, chat: { ...s.chat, maxMessages: Number(e.target.value) } })} /></div>
          </div>
          {err && <ErrorBox error={err} />}
          <div className="flex items-center gap-3"><button className="btn btn-primary" onClick={save}>Save settings</button>{msg && <span className="text-sm text-accent-2">{msg}</span>}</div>
        </div>

        <div className="space-y-4">
          <div className="card p-4">
            <h2 className="mb-2 font-bold">Providers</h2>
            <p className="mb-3 text-xs text-mute">Keys are read from the server's <code>.env</code> and never sent to the browser — only configured yes/no is shown. Edit <code>.env</code> and restart the server to change them.</p>
            <ul className="space-y-1.5">{meta.providers.map((p) => (
              <li key={p.id} className="flex items-center gap-2 rounded-lg bg-white/[.04] px-3 py-2 text-sm"><b>{PROVIDER_LABEL[p.id]}</b>
                {p.defaultModel && <span className="truncate font-mono text-xs text-mute">{p.defaultModel}</span>}
                <span className={`badge ml-auto ${p.configured ? 'badge-ok' : 'badge-bad'}`}>{p.id === 'mock' ? 'demo' : p.id === 'stockfish' ? 'built-in' : p.configured ? 'key set' : 'no key'}</span></li>))}</ul>
          </div>
          <div className="card p-4">
            <h2 className="mb-2 font-bold">API usage</h2>
            {!usage.data || usage.data.usage.length === 0 ? <p className="text-sm text-mute">No API calls yet.</p> : (
              <div className="overflow-x-auto"><table className="w-full text-xs"><thead><tr><th className="th">Model</th><th className="th">Req</th><th className="th">In tok</th><th className="th">Out tok</th><th className="th">Err</th></tr></thead>
                <tbody>{usage.data.usage.map((u) => <tr key={u.provider + u.modelId}><td className="td">{PROVIDER_LABEL[u.provider]} <span className="font-mono text-mute">{u.modelId}</span></td><td className="td">{u.requests}</td><td className="td">{u.inputTokens}</td><td className="td">{u.outputTokens}</td><td className="td">{u.errors}</td></tr>)}</tbody></table></div>
            )}
            <p className="mt-2 text-[11px] text-mute">{usage.data?.note ?? 'Tokens are reported by providers. Cost is not estimated because prices change.'}</p>
            {usage.data && usage.data.errors.length > 0 && (<details className="mt-3"><summary className="cursor-pointer text-sm font-semibold text-warn">Recent errors ({usage.data.errors.length})</summary>
              <ul className="scroll-thin mt-2 max-h-48 space-y-1 overflow-y-auto text-xs">{usage.data.errors.map((e, i) => <li key={i} className="rounded bg-black/30 p-2"><span className="text-mute">{fmtTime(e.ts)} · {e.scope}</span><br />{e.message}</li>)}</ul></details>)}
          </div>
        </div>
      </div>
    </>
  );
}
