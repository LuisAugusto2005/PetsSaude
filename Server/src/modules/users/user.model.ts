import { model, Schema, type InferSchemaType, type HydratedDocument } from 'mongoose';
import { jsonOptions } from '../../db/json.js';
import { ROLES, USER_STATUSES } from '../../shared/domain.js';

const userSchema = new Schema(
  {
    email: { type: String, required: true, unique: true, lowercase: true, trim: true, maxlength: 254 },
    passwordHash: { type: String, required: true, select: false },
    name: { type: String, required: true, trim: true, maxlength: 120 },
    phone: { type: String, default: null, maxlength: 20 },
    roles: {
      type: [{ type: String, enum: ROLES }],
      required: true,
      validate: {
        validator: (r: string[]) => r.length > 0 && new Set(r).size === r.length,
        message: 'roles precisa ter ao menos um papel, sem repeticao',
      },
    },
    status: { type: String, enum: USER_STATUSES, default: 'active' },
  },
  { timestamps: true, toJSON: jsonOptions(['passwordHash']) },
);

userSchema.index({ status: 1, roles: 1 });

export type UserData = InferSchemaType<typeof userSchema>;
export type UserDoc = HydratedDocument<UserData>;
export const User = model('User', userSchema);
