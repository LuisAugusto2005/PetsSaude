import { model, Schema, type InferSchemaType, type HydratedDocument } from 'mongoose';
import { jsonOptions } from '../../db/json.js';
import { ALERT_KEYS, ALERT_LEVELS, ALERT_STATUSES } from '../../shared/domain.js';

const alertSchema = new Schema(
  {
    deviceId: { type: Schema.Types.ObjectId, ref: 'Device', required: true },
    patientId: { type: Schema.Types.ObjectId, ref: 'Patient', default: null },
    bootKey: { type: String, required: true },
    alertKey: { type: String, enum: ALERT_KEYS, required: true },
    level: { type: String, enum: ALERT_LEVELS, required: true },
    detail: { type: String, default: null, maxlength: 300 },
    sinceUptimeMs: { type: Number, required: true },
    firstSeenAt: { type: Date, required: true },
    lastSeenAt: { type: Date, required: true },
    status: { type: String, enum: ALERT_STATUSES, default: 'active' },
    isLatched: { type: Boolean, required: true },
    acknowledgedAt: { type: Date, default: null },
    acknowledgedBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
    acknowledgedVia: { type: String, enum: ['app', 'device', null], default: null },
  },
  { timestamps: true, toJSON: jsonOptions() },
);

alertSchema.index(
  { deviceId: 1, bootKey: 1, alertKey: 1, sinceUptimeMs: 1 },
  { unique: true, name: 'alert_occurrence' },
);
alertSchema.index({ patientId: 1, status: 1, firstSeenAt: -1 });
alertSchema.index({ patientId: 1, firstSeenAt: -1 });

export type AlertDoc = HydratedDocument<InferSchemaType<typeof alertSchema>>;
export const Alert = model('Alert', alertSchema);
