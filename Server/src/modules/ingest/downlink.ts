import { LATCHED_ALERTS } from '../../shared/domain.js';
import { DeviceCommand } from '../commands/command.model.js';
import { Device, type DeviceDoc } from '../devices/device.model.js';
import type { Frame } from './frame.schema.js';

export const MAX_COMMANDS_PER_RESPONSE = 10;

/** Bloco "descida" do contrato: snake_case, omitido quando nao ha nada. */
export interface Downlink {
  band: number;
  ack?: { boot_id: number | null; until_ms: number };
  config?: {
    version: number;
    fall_sensitivity?: number;
    tremor_sensitivity?: number;
    sample_interval_ms?: number;
  };
  commands?: { nonce: string; cmd: string; code: number; arg?: number }[];
}

export async function buildDownlink(device: DeviceDoc, opts: { consume: boolean }): Promise<Downlink | null> {
  const out: Downlink = { band: device.bandNumber };

  const ack = device.desired?.ack;
  if (ack && ack.bootKey === device.currentBootKey) {
    out.ack = { boot_id: ack.bootId ?? null, until_ms: ack.untilUptimeMs };
  }

  const cfg = device.desired?.config;
  if (cfg && cfg.version > 0 && device.reportedConfigVersion !== cfg.version) {
    out.config = {
      version: cfg.version,
      ...(cfg.fallSensitivity != null ? { fall_sensitivity: cfg.fallSensitivity } : {}),
      ...(cfg.tremorSensitivity != null ? { tremor_sensitivity: cfg.tremorSensitivity } : {}),
      ...(cfg.sampleIntervalMs != null ? { sample_interval_ms: cfg.sampleIntervalMs } : {}),
    };
  }

  const pending = await DeviceCommand.find({
    deviceId: device._id,
    status: 'pending',
    expiresAt: { $gt: new Date() },
  })
    .sort({ createdAt: 1 })
    .limit(MAX_COMMANDS_PER_RESPONSE);
  const commands: NonNullable<Downlink['commands']> = [];
  for (const c of pending) {
    if (opts.consume) {
      // Reivindicacao atomica: cada comando sai em uma resposta so.
      const claimed = await DeviceCommand.updateOne(
        { _id: c._id, status: 'pending' },
        { $set: { status: 'sent', sentAt: new Date() } },
      );
      if (claimed.modifiedCount === 0) continue;
    }
    commands.push({ nonce: c.nonce, cmd: c.cmd, code: c.code, ...(c.arg !== null ? { arg: c.arg } : {}) });
  }
  if (commands.length) out.commands = commands;

  return out.ack || out.config || out.commands ? out : null;
}

/**
 * A marca de ack e estado: repetida a cada resposta ate o frame mostrar que nenhum
 * alerta travado (panico, queda) com since_ms <= until continua ativo.
 */
export async function reconcileAck(device: DeviceDoc, last: Frame, bootKey: string): Promise<void> {
  const ack = device.desired?.ack;
  if (!ack || ack.bootKey !== bootKey) return;
  const stillLatched = (last.alerts ?? []).some(
    (a) => a.active && LATCHED_ALERTS.includes(a.id) && a.since_ms <= ack.untilUptimeMs,
  );
  if (stillLatched) return;
  await Device.updateOne(
    { _id: device._id, 'desired.ack.setAt': ack.setAt },
    { $set: { 'desired.ack': null } },
  );
  device.desired!.ack = null;
}
