import { AccessLog } from '../modules/audit/accessLog.model.js';
import { RefreshToken } from '../modules/auth/refreshToken.model.js';
import { CareLink } from '../modules/carelinks/careLink.model.js';
import { DeviceCommand } from '../modules/commands/command.model.js';
import { Assignment } from '../modules/devices/assignment.model.js';
import { Device } from '../modules/devices/device.model.js';
import { Patient } from '../modules/patients/patient.model.js';
import { Alert } from '../modules/telemetry/alert.model.js';
import { Reading } from '../modules/telemetry/reading.model.js';
import { User } from '../modules/users/user.model.js';

export const allModels = [
  User,
  RefreshToken,
  Patient,
  CareLink,
  Device,
  Assignment,
  DeviceCommand,
  Reading,
  Alert,
  AccessLog,
];

export async function syncAllIndexes(): Promise<Record<string, string[]>> {
  const dropped: Record<string, string[]> = {};
  for (const m of allModels) dropped[m.modelName] = await m.syncIndexes();
  return dropped;
}
