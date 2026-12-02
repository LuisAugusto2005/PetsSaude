import { model, Schema } from 'mongoose';
import { jsonOptions } from '../../db/json.js';

const assignmentSchema = new Schema(
  {
    deviceId: { type: Schema.Types.ObjectId, ref: 'Device', required: true },
    patientId: { type: Schema.Types.ObjectId, ref: 'Patient', required: true },
    assignedAt: { type: Date, required: true },
    releasedAt: { type: Date, default: null },
    assignedBy: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    releasedBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
    notes: { type: String, default: null, maxlength: 500 },
  },
  { timestamps: true, toJSON: jsonOptions() },
);

// No maximo um emprestimo aberto por pulseira e um por paciente.
assignmentSchema.index(
  { deviceId: 1 },
  { unique: true, partialFilterExpression: { releasedAt: null }, name: 'one_open_per_device' },
);
assignmentSchema.index(
  { patientId: 1 },
  { unique: true, partialFilterExpression: { releasedAt: null }, name: 'one_open_per_patient' },
);
assignmentSchema.index({ deviceId: 1, assignedAt: -1 });
assignmentSchema.index({ patientId: 1, assignedAt: -1 });

export const Assignment = model('DeviceAssignment', assignmentSchema);
