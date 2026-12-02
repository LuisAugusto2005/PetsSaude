import { model, Schema, type InferSchemaType, type HydratedDocument } from 'mongoose';
import { jsonOptions } from '../../db/json.js';

const patientSchema = new Schema(
  {
    name: { type: String, required: true, trim: true, maxlength: 120 },
    isActive: { type: Boolean, default: true },
    createdBy: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    /** Topico ntfy em que o gateway desse paciente publica os alertas. */
    ntfyTopic: { type: String, default: null, maxlength: 64 },
  },
  { timestamps: true, toJSON: jsonOptions() },
);

patientSchema.index({ name: 1 });

export type PatientDoc = HydratedDocument<InferSchemaType<typeof patientSchema>>;
export const Patient = model('Patient', patientSchema);
