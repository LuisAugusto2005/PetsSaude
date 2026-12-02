import { model, Schema } from 'mongoose';
import { jsonOptions } from '../../db/json.js';
import { COMMANDS } from '../../shared/domain.js';

const commandSchema = new Schema(
  {
    deviceId: { type: Schema.Types.ObjectId, ref: 'Device', required: true },
    cmd: { type: String, enum: Object.keys(COMMANDS), required: true },
    code: { type: Number, required: true },
    arg: { type: Number, default: null, min: 0, max: 255 },
    nonce: { type: String, required: true, unique: true },
    status: { type: String, enum: ['pending', 'sent'], default: 'pending' },
    createdBy: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    sentAt: { type: Date, default: null },
    expiresAt: { type: Date, required: true },
  },
  { timestamps: true, toJSON: jsonOptions() },
);

commandSchema.index({ deviceId: 1, status: 1, createdAt: 1 });
commandSchema.index({ expiresAt: 1 }, { expireAfterSeconds: 0 });

export const DeviceCommand = model('DeviceCommand', commandSchema);
