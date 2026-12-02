import { LEVEL_RANK, type AlertLevel } from '../../shared/domain.js';
import type { Frame } from './frame.schema.js';

export const SAMPLE_INTERVAL_MS = 60_000;

export interface SampleState {
  bootKey: string;
  uptimeMs: number;
  postureId: string | null;
  movementClass: string | null;
  fallDetected: boolean;
  panicActive: boolean;
  alertWorst: AlertLevel | null;
}

export function worstActiveLevel(frame: Frame): AlertLevel | null {
  let worst: AlertLevel | null = null;
  for (const a of frame.alerts ?? []) {
    if (a.active && (!worst || LEVEL_RANK[a.level] > LEVEL_RANK[worst])) worst = a.level;
  }
  return worst;
}

export function sampleOf(frame: Frame, bootKey: string): SampleState {
  return {
    bootKey,
    uptimeMs: frame.timestamp_ms,
    postureId: frame.posture?.id ?? null,
    movementClass: frame.movement?.class ?? null,
    fallDetected: frame.fall?.detected ?? false,
    panicActive: frame.panic?.active ?? false,
    alertWorst: worstActiveLevel(frame),
  };
}

/** Uma leitura por minuto, mais toda leitura em que algo mudou. */
export function shouldStore(prev: SampleState | null, next: SampleState): boolean {
  if (!prev || prev.bootKey !== next.bootKey) return true;
  if (Math.abs(next.uptimeMs - prev.uptimeMs) >= SAMPLE_INTERVAL_MS) return true;
  return (
    prev.postureId !== next.postureId ||
    prev.movementClass !== next.movementClass ||
    prev.fallDetected !== next.fallDetected ||
    prev.panicActive !== next.panicActive ||
    prev.alertWorst !== next.alertWorst
  );
}
