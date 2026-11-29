// Set bidak orisinal (SVG sederhana, dibuat khusus untuk proyek ini).
const W = { fill: '#f6f8fb', stroke: '#0f172a' };
const B = { fill: '#141b2b', stroke: '#e2e8f0' };

function Base({ c }: { c: typeof W }) { return <rect x="9" y="35" width="27" height="5" rx="2.5" fill={c.fill} stroke={c.stroke} strokeWidth="1.6" />; }

export function PieceSvg({ type, color }: { type: string; color: 'w' | 'b' }) {
  const c = color === 'w' ? W : B;
  const p = { fill: c.fill, stroke: c.stroke, strokeWidth: 1.6, strokeLinejoin: 'round' as const, strokeLinecap: 'round' as const };
  const accent = color === 'w' ? '#0f172a' : '#e2e8f0';
  let body;
  switch (type) {
    case 'p': body = (<><circle cx="22.5" cy="14" r="5.5" {...p} /><path d="M15.5 35 C16 27 19 24 22.5 21 C26 24 29 27 29.5 35 Z" {...p} /></>); break;
    case 'r': body = (<path d="M12 35 V30 H15 V19 H12 V9 H17 V13 H20.5 V9 H24.5 V13 H28 V9 H33 V19 H30 V30 H33 V35 Z" {...p} />); break;
    case 'n': body = (<><path d="M13 35 C13 27 15 22 20 18 C17 18 14 20 12 24 C10.5 22 12 17 16 13.5 L15.5 8 L20 11.5 C28 9 34 15 33 25 L32 35 Z" {...p} /><circle cx="22" cy="15.5" r="1.4" fill={accent} /><path d="M12.5 24 L16 22.5" stroke={accent} strokeWidth="1.2" fill="none" strokeLinecap="round" /></>); break;
    case 'b': body = (<><path d="M22.5 11 C29 16 30.5 22 28 28 L31 33 H14 L17 28 C14.5 22 16 16 22.5 11 Z" {...p} /><circle cx="22.5" cy="8.5" r="2.6" {...p} /><path d="M19.5 20 L25.5 14.5" stroke={accent} strokeWidth="1.5" strokeLinecap="round" fill="none" /></>); break;
    case 'q': body = (<><path d="M10 34 L7 14 L15.5 23 L18.5 10 L22.5 22 L26.5 10 L29.5 23 L38 14 L35 34 Z" {...p} /><circle cx="7" cy="13" r="2.2" {...p} /><circle cx="18.5" cy="9" r="2.2" {...p} /><circle cx="26.5" cy="9" r="2.2" {...p} /><circle cx="38" cy="13" r="2.2" {...p} /></>); break;
    case 'k': body = (<><path d="M13 35 C11 27 13 21 22.5 19 C32 21 34 27 32 35 Z" {...p} /><path d="M22.5 19 V7 M18.5 10.5 H26.5" stroke={c.stroke} strokeWidth="3.4" strokeLinecap="round" fill="none" /><path d="M22.5 19 V7 M18.5 10.5 H26.5" stroke={c.fill} strokeWidth="1.4" strokeLinecap="round" fill="none" /></>); break;
    default: body = null;
  }
  return (<svg viewBox="0 0 45 45" style={{ width: "100%", height: "100%", display: "block" }} aria-hidden="true">{body}<Base c={c} /></svg>);
}
