import { model, Schema } from 'mongoose';
import { jsonOptions } from '../../db/json.js';
import { MOVEMENT_CLASSES, POSTURES } from '../../shared/domain.js';

export const READING_TTL_DAYS = 30;

const readingSchema = new Schema(
  {
    deviceId: { type: Schema.Types.ObjectId, ref: 'Device', required: true },
    /** Dono do dado no instante do recebimento. Nunca reescrito. */
    patientId: { type: Schema.Types.ObjectId, ref: 'Patient', default: null },
    bootKey: { type: String, required: true },
    uptimeMs: { type: Number, required: true },
    receivedAt: { type: Date, required: true },
    posture: {
      id: { type: String, enum: POSTURES, default: 'unknown' },
      inclination: { type: Number, default: null },
      stable: { type: Boolean, default: null },
    },
    movement: {
      class: { type: String, enum: MOVEMENT_CLASSES, default: 'unknown' },
      energy: { type: Number, default: null },
      tremor: { type: Boolean, default: null },
      tremorFreq: { type: Number, default: null },
      odd: { type: Boolean, default: null },
    },
    fall: {
      detected: { type: Boolean, default: false },
      simulated: { type: Boolean, default: false },
      phase: { type: Number, default: 0 },
      count: { type: Number, default: 0 },
    },
    panic: {
      active: { type: Boolean, default: false },
      count: { type: Number, default: 0 },
    },
    batteryPct: { type: Number, default: null },
    rssi: { type: Number, default: null },
  },
  { toJSON: jsonOptions() },
);

readingSchema.index({ deviceId: 1, bootKey: 1, uptimeMs: 1 }, { unique: true });
readingSchema.index({ patientId: 1, receivedAt: -1 });
readingSchema.index({ receivedAt: 1 }, { expireAfterSeconds: READING_TTL_DAYS * 86_400 });

export const Reading = model('Reading', readingSchema);
