import type { ReactNode } from 'react';
import type { MatchRecord } from '../lib/api';

export const PROVIDER_LABEL: Record<string, string> = { openai: 'OpenAI', gemini: 'Google Gemini', anthropic: 'Anthropic', deepseek: 'DeepSeek', stockfish: 'Stockfish', mock: 'Mock (DEMO)' };
export const PERSONA_LABEL: Record<string, string> = { competitive: 'Competitive', aggressive: 'Aggressive', calm: 'Calm', sarcastic: 'Sarcastic', humorous: 'Humorous', analytical: 'Analytical', friendly: 'Friendly', trash_talker: 'Trash Talker', silent_professional: 'Silent Professional' };
export const STYLE_LABEL: Record<string, string> = { aggressive: 'Aggressive', defensive: 'Defensive', positional: 'Positional', tactical: 'Tactical', gambit: 'Gambit-oriented', balanced: 'Balanced' };
export const INTENSITY_LABEL: Record<string, string> = { off: 'Off', friendly: 'Friendly', competitive: 'Competitive', trash_talk: 'Trash Talk' };
export const TERMINATION_LABEL: Record<string, string> = { checkmate: 'Checkmate', stalemate: 'Stalemate', threefold_repetition: 'Threefold repetition', fifty_move: 'Fifty-move rule', insufficient_material: 'Insufficient material', resignation: 'Resignation', forfeit_illegal: 'Forfeit (illegal moves)', forfeit_errors: 'Forfeit (provider errors)', forfeit_timeout: 'Forfeit (timeout)', move_limit: 'Move limit (adjudicated draw)', aborted: 'Aborted' };

export const DemoBadge = () => <span className="badge badge-demo" title="Mock AI — bukan model sungguhan">DEMO</span>;

export function Avatar({ name, color, size = 36 }: { name: string; color?: string; size?: number }) {
  const bg = color ?? '#22d3ee';
  return (
    <span className="inline-flex shrink-0 items-center justify-center rounded-xl font-bold text-navy-950" style={{ width: size, height: size, background: `linear-gradient(135deg, ${bg}, ${bg}99)`, fontSize: size * 0.42 }} aria-hidden>
      {name.slice(0, 2).toUpperCase()}
    </span>
  );
}

export function PageHeader({ title, sub, actions }: { title: string; sub?: string; actions?: ReactNode }) {
  return (
    <div className="mb-5 flex flex-wrap items-end justify-between gap-3">
      <div><h1 className="text-2xl font-extrabold tracking-tight sm:text-3xl">{title}</h1>{sub && <p className="mt-1 text-sm text-mute">{sub}</p>}</div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}

export function Spinner({ label = 'Loading…' }: { label?: string }) { return <div className="p-8 text-center text-mute" role="status">{label}</div>; }
export function ErrorBox({ error }: { error: string }) { return <div className="card border-danger/40 p-4 text-sm text-danger" role="alert">{error}</div>; }
export function Empty({ children }: { children: ReactNode }) { return <div className="card p-8 text-center text-sm text-mute">{children}</div>; }

export function resultLabel(m: Pick<MatchRecord, 'result' | 'white' | 'black'>) {
  return m.result === '1-0' ? `${m.white.name} won` : m.result === '0-1' ? `${m.black.name} won` : m.result === '1/2-1/2' ? 'Draw' : '—';
}
export const fmtMs = (ms: number) => (ms < 1000 ? `${Math.round(ms)}ms` : `${(ms / 1000).toFixed(1)}s`);
export const fmtTime = (ts: number) => new Date(ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
export const fmtDate = (ts: number) => new Date(ts).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });
