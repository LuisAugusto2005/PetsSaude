import type { Request } from 'express';
import type { Types } from 'mongoose';
import { logger } from '../../shared/logger.js';
import { AccessLog, type AccessAction } from './accessLog.model.js';

/** Registro de quem leu dado de paciente (LGPD). Nunca derruba a requisicao. */
export async function logAccess(
  req: Request,
  action: AccessAction,
  patientId: Types.ObjectId | null,
  detail: string | null,
  resultCount: number | null = null,
): Promise<void> {
  try {
    await AccessLog.create({
      userId: req.auth!.userId,
      patientId,
      action,
      detail: detail?.slice(0, 300) ?? null,
      resultCount,
      ip: req.ip?.slice(0, 64) ?? null,
      at: new Date(),
    });
  } catch (err) {
    logger.error({ err, action }, 'falha ao gravar access log');
  }
}

export function rangeDetail(from?: Date, to?: Date): string {
  if (!from && !to) return 'intervalo completo';
  return `${from?.toISOString() ?? '...'}..${to?.toISOString() ?? '...'}`;
}
