export const DEFAULT_ELO = 1200;
export const expectedScore = (ra: number, rb: number) => 1 / (1 + 10 ** ((rb - ra) / 400));
/** Mengembalikan perubahan rating [deltaA, deltaB]; scoreA ∈ {1, .5, 0}. */
export function eloDelta(ra: number, rb: number, scoreA: number, k = 32): [number, number] {
  const da = Math.round(k * (scoreA - expectedScore(ra, rb)));
  return [da, -da];
}
