import { NavLink, Route, Routes } from 'react-router-dom';
import { ArenaPage } from './pages/Arena';
import { HistoryPage } from './pages/History';
import { HomePage } from './pages/Home';
import { LeaderboardPage } from './pages/Leaderboard';
import { PlayersPage } from './pages/Players';
import { SettingsPage } from './pages/Settings';
import { TournamentsPage } from './pages/Tournaments';

const NAV = [
  { to: '/', label: 'Home', icon: '⌂', end: true },
  { to: '/arena', label: 'Arena', icon: '♞' },
  { to: '/players', label: 'Players', icon: '◉' },
  { to: '/tournaments', label: 'Tournament', icon: '♛' },
  { to: '/leaderboard', label: 'Leaderboard', icon: '▲' },
  { to: '/history', label: 'History', icon: '↺' },
  { to: '/settings', label: 'Settings', icon: '⚙' },
];

function Logo() {
  return (
    <NavLink to="/" className="flex items-center gap-2.5" aria-label="AI Chess Arena home">
      <img src="/icon.svg" alt="" className="h-8 w-8 rounded-lg" />
      <span className="text-[15px] font-extrabold tracking-tight">AI Chess <span className="text-accent">Arena</span></span>
    </NavLink>
  );
}

export default function App() {
  const link = ({ isActive }: { isActive: boolean }) => `rounded-lg px-3 py-2 text-sm font-semibold transition ${isActive ? 'bg-accent/15 text-accent' : 'text-mute hover:bg-white/5 hover:text-ink'}`;
  return (
    <div className="flex min-h-full flex-col">
      <header className="sticky top-0 z-30 border-b border-white/10 bg-navy-900/85 backdrop-blur">
        <div className="mx-auto flex h-14 max-w-[1400px] items-center gap-6 px-4">
          <Logo />
          <nav className="ml-2 hidden items-center gap-1 lg:flex" aria-label="Main">{NAV.map((n) => <NavLink key={n.to} to={n.to} end={n.end} className={link}>{n.label}</NavLink>)}</nav>
          <span className="ml-auto hidden text-xs text-mute xl:block">Where Artificial Intelligence Meets the 64 Squares.</span>
        </div>
      </header>
      <main className="mx-auto w-full max-w-[1400px] flex-1 px-4 pb-28 pt-5 lg:pb-10">
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/arena" element={<ArenaPage />} />
          <Route path="/arena/:id" element={<ArenaPage />} />
          <Route path="/players" element={<PlayersPage />} />
          <Route path="/tournaments" element={<TournamentsPage />} />
          <Route path="/tournaments/:id" element={<TournamentsPage />} />
          <Route path="/leaderboard" element={<LeaderboardPage />} />
          <Route path="/history" element={<HistoryPage />} />
          <Route path="/history/:id" element={<HistoryPage />} />
          <Route path="/settings" element={<SettingsPage />} />
          <Route path="*" element={<div className="card p-8 text-center text-mute">Page not found.</div>} />
        </Routes>
      </main>
      <nav className="safe-bottom fixed inset-x-0 bottom-0 z-30 grid grid-cols-7 border-t border-white/10 bg-navy-900/95 backdrop-blur lg:hidden" aria-label="Main mobile">
        {NAV.map((n) => (
          <NavLink key={n.to} to={n.to} end={n.end} className={({ isActive }) => `flex flex-col items-center gap-0.5 py-2 text-[10px] font-semibold ${isActive ? 'text-accent' : 'text-mute'}`}>
            <span className="text-lg leading-none" aria-hidden>{n.icon}</span>{n.label.length > 9 ? n.label.slice(0, 8) + '.' : n.label}
          </NavLink>
        ))}
      </nav>
    </div>
  );
}
