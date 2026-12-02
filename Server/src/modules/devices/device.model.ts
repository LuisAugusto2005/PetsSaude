import { model, Schema, type InferSchemaType, type HydratedDocument } from 'mongoose';
import { jsonOptions } from '../../db/json.js';
import {
  ALERT_LEVELS,
  DEVICE_STATUSES,
  LINK_MODES,
  MOVEMENT_CLASSES,
  POSTURES,
} from '../../shared/domain.js';

const lastSampleSchema = new Schema(
  {
    at: Date,
    bootKey: String,
    uptimeMs: Number,
    postureId: { type: String, enum: [...POSTURES, null] },
    movementClass: { type: String, enum: [...MOVEMENT_CLASSES, null] },
    fallDetected: Boolean,
    panicActive: Boolean,
    alertWorst: { type: String, enum: [...ALERT_LEVELS, null] },
  },
  { _id: false },
);

const deviceSchema = new Schema(
  {
    /** Numero gravado no firmware (device_id no frame). */
    bandNumber: { type: Number, required: true, unique: true, min: 1, max: 9999 },
    /** Identificador alfanumerico, se um dia o firmware mandar device_id em texto. */
    deviceId: { type: String, default: null, maxlength: 64 },
    deviceName: { type: String, default: null, maxlength: 64 },
    firmware: { type: String, default: null, maxlength: 64 },
    linkMode: { type: String, enum: LINK_MODES, default: 'espnow' },
    status: { type: String, enum: DEVICE_STATUSES, default: 'available' },
    notes: { type: String, default: null, maxlength: 1000 },

    batteryPct: { type: Number, default: null },
    rssi: { type: Number, default: null },
    lastSeenAt: { type: Date, default: null },

    // Ligada atual. bootKey "b:<boot_id>" quando o firmware manda boot_id; senao
    // "t:<ms>", do instante estimado em que a pulseira ligou (chegada - uptime).
    currentBootKey: { type: String, default: null },
    currentBootId: { type: Number, default: null },
    /** Estimativa do instante em que a ligada atual comecou (o menor chegada - uptime visto). */
    currentBootAt: { type: Date, default: null },
    /** Estado do frame mais recente (tela ao vivo). */
    lastSample: { type: lastSampleSchema, default: null },
    /** Estado da ultima leitura GRAVADA: base da regra de uma leitura por minuto. */
    lastStored: { type: lastSampleSchema, default: null },

    desired: {
      ack: {
        type: new Schema(
          {
            bootKey: { type: String, required: true },
            bootId: { type: Number, default: null },
            untilUptimeMs: { type: Number, required: true },
            setAt: { type: Date, required: true },
            setBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
          },
          { _id: false },
        ),
        default: null,
      },
      config: {
        version: { type: Number, default: 0 },
        fallSensitivity: { type: Number, min: 1, max: 5, default: null },
        tremorSensitivity: { type: Number, min: 1, max: 5, default: null },
        sampleIntervalMs: { type: Number, min: 500, max: 60_000, default: null },
        updatedAt: { type: Date, default: null },
        updatedBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
      },
    },
    reportedConfigVersion: { type: Number, default: null },

    ingestTokenHash: { type: String, default: null, select: false },
    ingestTokenCreatedAt: { type: Date, default: null },
  },
  { timestamps: true, toJSON: jsonOptions(['ingestTokenHash']) },
);

deviceSchema.index(
  { deviceId: 1 },
  { unique: true, partialFilterExpression: { deviceId: { $type: 'string' } } },
);
deviceSchema.index(
  { ingestTokenHash: 1 },
  { unique: true, partialFilterExpression: { ingestTokenHash: { $type: 'string' } } },
);
deviceSchema.index({ status: 1 });

export type DeviceData = InferSchemaType<typeof deviceSchema>;
export type DeviceDoc = HydratedDocument<DeviceData>;
export const Device = model('Device', deviceSchema);
