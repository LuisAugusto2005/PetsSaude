import { z } from 'zod';
import { ALERT_KEYS, ALERT_LEVELS, MOVEMENT_CLASSES, POSTURES } from '../../shared/domain.js';

export const MAX_FRAMES_PER_BATCH = 200;

// Contrato com o firmware (docs/contrato-firmware.md). Campo desconhecido e ignorado;
// tipo errado nos campos documentados da 400 no frame inteiro.
export const frameSchema = z.looseObject({
  device_id: z.union([z.number().int().min(1).max(9999), z.string().min(1).max(64)]).optional(),
  device_name: z.string().max(64).optional(),
  firmware: z.string().max(64).optional(),
  timestamp_ms: z.number().int().min(0),
  boot_id: z.number().int().min(0).optional(),
  config_version: z.number().int().min(0).optional(),

  posture: z
    .looseObject({
      id: z.enum(POSTURES).catch('unknown').optional(),
      inclination: z.number().optional(),
      stable: z.boolean().optional(),
    })
    .optional(),
  movement: z
    .looseObject({
      class: z.enum(MOVEMENT_CLASSES).catch('unknown').optional(),
      energy: z.number().optional(),
      tremor: z.boolean().optional(),
      tremor_freq: z.number().optional(),
      odd: z.boolean().optional(),
    })
    .optional(),
  fall: z
    .looseObject({
      detected: z.boolean().optional(),
      simulated: z.boolean().optional(),
      phase: z.number().int().min(0).optional(),
      count: z.number().int().min(0).optional(),
    })
    .optional(),
  panic: z
    .looseObject({
      active: z.boolean().optional(),
      count: z.number().int().min(0).optional(),
    })
    .optional(),
  alerts: z
    .array(
      z.looseObject({
        id: z.enum(ALERT_KEYS),
        level: z.enum(ALERT_LEVELS),
        detail: z.string().max(300).optional(),
        since_ms: z.number().int().min(0),
        active: z.boolean(),
      }),
    )
    .max(16)
    .optional(),
  battery: z.looseObject({ percent: z.number().min(0).max(100).optional() }).optional(),
  network: z.looseObject({ link: z.string().max(16).optional(), rssi: z.number().optional() }).optional(),
  gateway: z.looseObject({ rssi: z.number().optional() }).optional(),
});

export type Frame = z.infer<typeof frameSchema>;

export const ingestBodySchema = z
  .union([z.array(frameSchema).min(1).max(MAX_FRAMES_PER_BATCH), frameSchema])
  .transform((v) => (Array.isArray(v) ? v : [v]));
