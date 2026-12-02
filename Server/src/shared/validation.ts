import { isValidObjectId, Types } from 'mongoose';
import { z } from 'zod';

export const objectId = z
  .string()
  .refine((s) => isValidObjectId(s) && /^[a-f\d]{24}$/i.test(s), 'Identificador invalido')
  .transform((s) => new Types.ObjectId(s));

export const idParams = z.object({ id: objectId });

export const email = z.string().trim().toLowerCase().pipe(z.email().max(254));

export const password = z.string().min(10).max(128);

export const personName = z.string().trim().min(2).max(120);

/** Telefone brasileiro normalizado para E.164 (+55...). */
export const phone = z
  .string()
  .transform((s, ctx) => {
    const digits = s.replace(/\D/g, '').replace(/^0+/, '');
    if (digits.length === 10 || digits.length === 11) return `+55${digits}`;
    if ((digits.length === 12 || digits.length === 13) && digits.startsWith('55')) return `+${digits}`;
    ctx.addIssue({ code: 'custom', message: 'Telefone invalido' });
    return z.NEVER;
  });

export const queryBool = z.stringbool();

export const isoDate = z.iso.datetime({ offset: true }).transform((s) => new Date(s));

export const pagination = z.object({
  page: z.coerce.number().int().min(1).default(1),
  pageSize: z.coerce.number().int().min(1).max(100).default(20),
});

export interface Page<T> {
  items: T[];
  page: number;
  pageSize: number;
  total: number;
}

export function escapeRegex(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}
