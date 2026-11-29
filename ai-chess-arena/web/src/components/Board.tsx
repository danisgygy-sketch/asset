import { Chess } from 'chess.js';
import { memo, useMemo, useState } from 'react';
import { PieceSvg } from './Pieces';

export interface BoardProps {
  fen: string;
  lastMove?: { from: string; to: string } | null;
  /** Aktifkan analisis: ketuk bidak untuk melihat langkah legalnya. */
  showLegal?: boolean;
  animate?: boolean;
  ariaLabel?: string;
}
const FILES = 'abcdefgh';

/** Papan catur: White di bawah, Black di atas. Read-only (AI yang bermain); ketukan hanya untuk analisis. */
function BoardImpl({ fen, lastMove, showLegal, animate = true, ariaLabel }: BoardProps) {
  const [sel, setSel] = useState<string | null>(null);
  const chess = useMemo(() => { try { return new Chess(fen); } catch { return null; } }, [fen]);
  const grid = chess?.board() ?? [];
  const targets = useMemo(() => {
    if (!sel || !chess) return new Map<string, boolean>();
    const m = new Map<string, boolean>();
    for (const mv of chess.moves({ square: sel as any, verbose: true })) m.set(mv.to, !!mv.captured);
    return m;
  }, [sel, chess]);

  const slide = useMemo(() => {
    if (!animate || !lastMove) return null;
    const dx = FILES.indexOf(lastMove.from[0]) - FILES.indexOf(lastMove.to[0]);
    const dy = Number(lastMove.to[1]) - Number(lastMove.from[1]); // rank naik = ke atas di layar
    return { dx, dy };
  }, [lastMove, animate]);

  const squares = [];
  for (let r = 0; r < 8; r++) for (let f = 0; f < 8; f++) {
    const name = FILES[f] + (8 - r);
    const piece = grid[r]?.[f];
    const light = (r + f) % 2 === 0;
    const isLast = lastMove && (lastMove.from === name || lastMove.to === name);
    const isTarget = targets.has(name);
    squares.push(
      <div key={name} role="gridcell" aria-label={name + (piece ? ` ${piece.color === 'w' ? 'white' : 'black'} ${piece.type}` : '')}
        className={`sq ${light ? 'light' : 'dark'} ${isLast ? 'last' : ''} ${sel === name ? 'sel' : ''}`}
        onClick={() => { if (!showLegal) return; setSel(piece && chess?.turn() === piece.color && sel !== name ? name : null); }}>
        {f === 0 && <span className="coord rank">{8 - r}</span>}
        {r === 7 && <span className="coord file">{FILES[f]}</span>}
        {piece && (
          <span key={`${name}-${piece.color}${piece.type}-${lastMove?.to === name ? fen : ''}`}
            className={`piece ${lastMove?.to === name && slide ? 'slide' : ''}`}
            style={lastMove?.to === name && slide ? ({ '--dx': slide.dx, '--dy': slide.dy } as React.CSSProperties) : undefined}>
            <PieceSvg type={piece.type} color={piece.color} />
          </span>
        )}
        {isTarget && (targets.get(name) ? <span className="ring" /> : <span className="dot" />)}
      </div>,
    );
  }
  return <div className="board" role="grid" aria-label={ariaLabel ?? 'Chess board'}>{squares}</div>;
}

export const Board = memo(BoardImpl);
