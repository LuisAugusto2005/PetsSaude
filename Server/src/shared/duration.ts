const UNITS: Record<string, number> = { s: 1_000, m: 60_000, h: 3_600_000, d: 86_400_000 };

/** "15m", "30d" -> milissegundos. */
export function durationMs(spec: string): number {
  const m = /^(\d+)([smhd])$/.exec(spec);
  if (!m) throw new Error(`Duracao invalida: ${spec}`);
  return Number(m[1]) * UNITS[m[2]!]!;
}
