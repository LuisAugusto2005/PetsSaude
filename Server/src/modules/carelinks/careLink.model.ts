import { model, Schema, type InferSchemaType, type HydratedDocument } from 'mongoose';
import { jsonOptions } from '../../db/json.js';
import { RELATIONS } from '../../shared/domain.js';

const permissionsSchema = new Schema(
  {
    viewHistory: { type: Boolean, required: true },
    receiveAlerts: { type: Boolean, required: true },
    manageDevice: { type: Boolean, required: true },
    acknowledgeAlerts: { type: Boolean, required: true },
  },
  { _id: false },
);

const careLinkSchema = new Schema(
  {
    patientId: { type: Schema.Types.ObjectId, ref: 'Patient', required: true },
    caregiverId: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    relation: { type: String, enum: RELATIONS, required: true },
    permissions: { type: permissionsSchema, required: true },
    isOwner: { type: Boolean, default: false },
    status: { type: String, enum: ['active', 'revoked'], default: 'active' },
    createdBy: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    revokedAt: { type: Date, default: null },
    revokedBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
  },
  { timestamps: true, toJSON: jsonOptions() },
);

// Um vinculo ativo por par: sem isso, quem tem dois vinculos ganha permissoes arbitrarias.
careLinkSchema.index(
  { patientId: 1, caregiverId: 1 },
  { unique: true, partialFilterExpression: { status: 'active' }, name: 'carelink_active_pair' },
);
careLinkSchema.index({ caregiverId: 1, status: 1 });
careLinkSchema.index({ patientId: 1, status: 1 });

export type CareLinkDoc = HydratedDocument<InferSchemaType<typeof careLinkSchema>>;
export const CareLink = model('CareLink', careLinkSchema);
