import { Readable, Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import type { Response } from 'express';
import type { Types } from 'mongoose';
import { Alert } from './alert.model.js';
import { Reading } from './reading.model.js';

export interface ExportOptions {
  format: 'csv' | 'json';
  type: 'readings' | 'alerts';
  from?: Date | undefined;
  to?: Date | undefined;
}

type Doc = Record<string, unknown> & { _id: unknown };
type Column = [name: string, get: (d: Doc) => unknown];

const at = (d: Doc, ...path: string[]): unknown =>
  path.reduce<unknown>((v, k) => (v && typeof v === 'object' ? (v as Record<string, unknown>)[k] : undefined), d);

const READING_COLUMNS: Column[] = [
  ['receivedAt', (d) => at(d, 'receivedAt')],
  ['posture', (d) => at(d, 'posture', 'id')],
  ['inclination', (d) => at(d, 'posture', 'inclination')],
  ['movement', (d) => at(d, 'movement', 'class')],
  ['energy', (d) => at(d, 'movement', 'energy')],
  ['tremor', (d) => at(d, 'movement', 'tremor')],
  ['fallDetected', (d) => at(d, 'fall', 'detected')],
  ['fallSimulated', (d) => at(d, 'fall', 'simulated')],
  ['panicActive', (d) => at(d, 'panic', 'active')],
  ['batteryPct', (d) => at(d, 'batteryPct')],
  ['rssi', (d) => at(d, 'rssi')],
];

const ALERT_COLUMNS: Column[] = [
  'firstSeenAt',
  'lastSeenAt',
  'alertKey',
  'level',
  'status',
  'detail',
  'acknowledgedAt',
  'acknowledgedVia',
].map((name): Column => [name, (d) => at(d, name)]);

const BOM = String.fromCharCode(0xfeff);

/** Celula que comeca com = + - @ vira formula no Excel: o detalhe vem do firmware. */
export function csvCell(value: unknown): string {
  if (value === null || value === undefined) return '';
  let s: string;
  if (value instanceof Date) s = value.toISOString();
  else if (typeof value === 'string') s = value;
  else if (typeof value === 'number' || typeof value === 'boolean') s = value.toString();
  else s = JSON.stringify(value);
  if (/^[=+\-@\t\r]/.test(s)) s = `'${s}`;
  return /[",\n\r;]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
}

export async function streamExport(
  res: Response,
  patientId: Types.ObjectId,
  patientName: string,
  opts: ExportOptions,
): Promise<number> {
  const dateField = opts.type === 'readings' ? 'receivedAt' : 'firstSeenAt';
  const range: Record<string, Date> = {};
  if (opts.from) range.$gte = opts.from;
  if (opts.to) range.$lte = opts.to;
  const filter: Record<string, unknown> = { patientId, ...(opts.from || opts.to ? { [dateField]: range } : {}) };
  const cursor =
    opts.type === 'readings'
      ? Reading.find(filter).sort({ receivedAt: 1 }).lean().cursor()
      : Alert.find(filter).sort({ firstSeenAt: 1 }).lean().cursor();
  const columns = opts.type === 'readings' ? READING_COLUMNS : ALERT_COLUMNS;

  const slug = patientName.normalize('NFD').replace(/[^\w]+/g, '-').toLowerCase().slice(0, 40);
  res.setHeader('Content-Disposition', `attachment; filename="vitalwatch-${slug}-${opts.type}.${opts.format}"`);
  res.setHeader('Cache-Control', 'no-store');
  res.type(opts.format === 'csv' ? 'text/csv; charset=utf-8' : 'application/json; charset=utf-8');

  let count = 0;
  const encode = new Transform({
    objectMode: true,
    transform(doc: Doc, _enc, cb) {
      const first = count === 0;
      count++;
      if (opts.format === 'csv') {
        cb(null, `${columns.map(([, get]) => csvCell(get(doc))).join(',')}\n`);
        return;
      }
      const { _id, __v: _v, ...rest } = doc;
      cb(null, `${first ? '' : ','}\n${JSON.stringify({ id: String(_id), ...rest })}`);
    },
  });

  res.write(
    opts.format === 'csv'
      ? `${BOM}${columns.map(([name]) => name).join(',')}\n`
      : `{"patient":${JSON.stringify(patientName)},"type":"${opts.type}","items":[`,
  );
  // pipeline respeita backpressure e fecha o cursor se o cliente desconectar.
  await pipeline(Readable.from(cursor), encode, res, { end: false });
  res.end(opts.format === 'csv' ? '' : '\n]}\n');
  return count;
}
