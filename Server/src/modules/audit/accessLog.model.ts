import { model, Schema } from 'mongoose';
import { jsonOptions } from '../../db/json.js';

export const ACCESS_ACTIONS = [
  'read_readings',
  'read_alerts',
  'read_history',
  'export_patient',
  'read_access_log',
  'export_self',
] as const;
export type AccessAction = (typeof ACCESS_ACTIONS)[number];

const accessLogSchema = new Schema(
  {
    userId: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    patientId: { type: Schema.Types.ObjectId, ref: 'Patient', default: null },
    action: { type: String, enum: ACCESS_ACTIONS, required: true },
    detail: { type: String, default: null, maxlength: 300 },
    resultCount: { type: Number, default: null },
    ip: { type: String, default: null, maxlength: 64 },
    at: { type: Date, required: true },
  },
  { toJSON: jsonOptions() },
);

accessLogSchema.index({ patientId: 1, at: -1 });
accessLogSchema.index({ userId: 1, at: -1 });
accessLogSchema.index({ at: 1 }, { expireAfterSeconds: 2 * 365 * 86_400 });

export const AccessLog = model('AccessLog', accessLogSchema);
