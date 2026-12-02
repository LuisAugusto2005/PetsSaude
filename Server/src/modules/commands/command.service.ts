import type { Types } from 'mongoose';
import type { AuthContext } from '../../http/request.js';
import { randomToken } from '../../shared/crypto.js';
import { COMMAND_TTL_MS, COMMANDS, type CommandName } from '../../shared/domain.js';
import { Device } from '../devices/device.model.js';
import { assertCanControl } from '../devices/device.service.js';
import { DeviceCommand } from './command.model.js';

export async function enqueueCommand(
  deviceId: Types.ObjectId,
  auth: AuthContext,
  cmd: CommandName,
  arg: number | null,
) {
  await assertCanControl(deviceId, auth);
  return DeviceCommand.create({
    deviceId,
    cmd,
    code: COMMANDS[cmd],
    arg,
    nonce: randomToken(9),
    createdBy: auth.userId,
    expiresAt: new Date(Date.now() + COMMAND_TTL_MS),
  });
}

export async function listCommands(deviceId: Types.ObjectId, auth: AuthContext) {
  await assertCanControl(deviceId, auth);
  return DeviceCommand.find({ deviceId }).sort({ createdAt: -1 }).limit(50);
}

export interface ConfigPatch {
  fallSensitivity?: number | null | undefined;
  tremorSensitivity?: number | null | undefined;
  sampleIntervalMs?: number | null | undefined;
}

export async function updateDesiredConfig(deviceId: Types.ObjectId, auth: AuthContext, patch: ConfigPatch) {
  await assertCanControl(deviceId, auth);
  const set: Record<string, unknown> = {
    'desired.config.updatedAt': new Date(),
    'desired.config.updatedBy': auth.userId,
  };
  for (const [k, v] of Object.entries(patch)) if (v !== undefined) set[`desired.config.${k}`] = v;
  const device = await Device.findByIdAndUpdate(
    deviceId,
    { $set: set, $inc: { 'desired.config.version': 1 } },
    { new: true, runValidators: true },
  );
  const config = device!.desired?.config;
  return {
    desired: config,
    reportedConfigVersion: device!.reportedConfigVersion,
    applied: device!.reportedConfigVersion === config?.version,
  };
}
