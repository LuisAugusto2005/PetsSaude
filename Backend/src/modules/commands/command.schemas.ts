import { z } from 'zod';
import { NOMES_DE_COMANDO } from '../../shared/types.js';

export const criarComandoSchema = z
  .object({
    cmd: z.enum(NOMES_DE_COMANDO as [string, ...string[]]),
    /** Hoje so o beep usa: nivel 1 a 4. */
    arg: z.number().int().min(1).max(4).optional(),
  })
  .strict();

export const configDesejadaSchema = z
  .object({
    fallSensitivity: z.number().int().min(1).max(5).nullable().optional(),
    tremorSensitivity: z.number().int().min(1).max(5).nullable().optional(),
    sampleIntervalMs: z.number().int().min(500).max(60_000).nullable().optional(),
  })
  .strict()
  .refine((v) => Object.keys(v).length > 0, { message: 'Informe ao menos um limiar' });

export type CriarComandoBody = z.infer<typeof criarComandoSchema>;
export type ConfigDesejadaBody = z.infer<typeof configDesejadaSchema>;
