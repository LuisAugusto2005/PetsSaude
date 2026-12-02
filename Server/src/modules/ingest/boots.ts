import type { Frame } from './frame.schema.js';

/**
 * Tolerancia para dizer que dois frames sao da mesma ligada pela estimativa
 * "chegada - uptime". Cobre latencia de rede e o cold start de ~50 s do Render.
 */
export const BOOT_MATCH_TOLERANCE_MS = 120_000;

export interface Segment {
  /** Indices no lote, em ordem. */
  indices: number[];
  bootId: number | null;
}

/**
 * Corta o lote em trechos de uma mesma ligada: muda o boot_id, ou (sem boot_id)
 * o uptime volta para tras entre dois frames vizinhos.
 */
export function segmentBatch(frames: Frame[]): Segment[] {
  const segments: Segment[] = [];
  let current: Segment | null = null;
  frames.forEach((f, i) => {
    const bootId = f.boot_id ?? null;
    const prev = current ? frames[current.indices.at(-1)!]! : null;
    const newBoot =
      !current ||
      bootId !== current.bootId ||
      (bootId === null && prev !== null && f.timestamp_ms < prev.timestamp_ms);
    if (newBoot) {
      current = { indices: [i], bootId };
      segments.push(current);
    } else {
      current!.indices.push(i);
    }
  });
  return segments;
}

export const keyFromBootId = (bootId: number) => `b:${bootId}`;
export const keyFromStart = (startMs: number) => `t:${startMs}`;
