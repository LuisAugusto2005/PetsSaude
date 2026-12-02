import type { Types } from 'mongoose';
import type { DeviceDoc } from '../modules/devices/device.model.js';
import type { Permissions, Relation, Role } from '../shared/domain.js';

export interface AuthContext {
  userId: Types.ObjectId;
  roles: Role[];
}

export interface PatientAccess {
  patientId: Types.ObjectId;
  isAdmin: boolean;
  isOwner: boolean;
  relation: Relation | null;
  permissions: Permissions;
}

declare global {

  namespace Express {
    interface Request {
      auth?: AuthContext;
      device?: DeviceDoc;
      patientAccess?: PatientAccess;
    }
  }
}
