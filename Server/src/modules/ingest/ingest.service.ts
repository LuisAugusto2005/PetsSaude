import type { AnyBulkWriteOperation, Types } from 'mongoose';
import { badRequest, conflict } from '../../http/errors.js';
import { LATCHED_ALERTS, LINK_MODES } from '../../shared/domain.js';
import { Assignment } from '../devices/assignment.model.js';
import { Device, type DeviceDoc } from '../devices/device.model.js';
import { Alert } from '../telemetry/alert.model.js';
import { Reading } from '../telemetry/reading.model.js';
import { BOOT_MATCH_TOLERANCE_MS, keyFromBootId, keyFromStart, segmentBatch } from './boots.js';
import { buildDownlink, reconcileAck, type Downlink } from './downlink.js';
import type { Frame } from './frame.schema.js';
import { sampleOf, shouldStore, type SampleState } from './sampling.js';

export interface IngestResult {
  deviceId: string;
  bandNumber: number;
  patientId: string | null;
  ligadaAt: string | null;
  source: 'direct';
  recebidos: number;
  gravadas: number;
  duplicadas: number;
  amostradas: number;
  alertas: { criados: number; atualizados: number };
  descida?: Downlink;
}

/** device_id do frame tem de ser o do aparelho dono do token. */
async function checkDeviceIdentity(device: DeviceDoc, frames: Frame[]): Promise<void> {
  const ids = new Set(frames.map((f) => f.device_id).filter((v) => v !== undefined));
  if (ids.size > 1) throw badRequest('Lote com mais de uma pulseira: envie um POST por pulseira');
  const id = [...ids][0];
  if (id === undefined) return;
  if (typeof id === 'number') {
    if (id !== device.bandNumber) throw conflict('device_id do frame nao e o desta pulseira');
    return;
  }
  if (device.deviceId === id) return;
  if (device.deviceId !== null) throw conflict('device_id do frame nao e o desta pulseira');
  // Primeiro identificador em texto que o token apresenta fica amarrado ao aparelho.
  const bound = await Device.updateOne({ _id: device._id, deviceId: null }, { $set: { deviceId: id } });
  if (bound.modifiedCount === 0) throw conflict('device_id do frame nao e o desta pulseira');
  device.deviceId = id;
}

interface LiveBoot {
  key: string;
  isCurrent: boolean;
}

/**
 * Descobre a ligada do trecho mais recente do lote. Abrir uma ligada nova e um
 * update condicional: dois envios simultaneos do mesmo frame convergem na mesma.
 */
async function resolveLiveBoot(device: DeviceDoc, bootId: number | null, estStart: Date, attempt = 0): Promise<LiveBoot> {
  if (bootId !== null) {
    const key = keyFromBootId(bootId);
    if (device.currentBootKey === key) {
      await Device.updateOne({ _id: device._id, currentBootKey: key }, { $min: { currentBootAt: estStart } });
      return { key, isCurrent: true };
    }
    if (device.currentBootId != null && bootId < device.currentBootId) return { key, isCurrent: false };
    await Device.updateOne(
      { _id: device._id, currentBootKey: device.currentBootKey },
      { $set: { currentBootKey: key, currentBootId: bootId, currentBootAt: estStart } },
    );
    return { key, isCurrent: true };
  }

  const known = device.currentBootAt?.getTime();
  if (device.currentBootKey && known !== undefined) {
    const diff = estStart.getTime() - known;
    if (Math.abs(diff) <= BOOT_MATCH_TOLERANCE_MS) {
      await Device.updateOne(
        { _id: device._id, currentBootKey: device.currentBootKey },
        { $min: { currentBootAt: estStart } },
      );
      return { key: device.currentBootKey, isCurrent: true };
    }
    // Comecou antes da ligada atual: dado atrasado de uma ligada anterior.
    if (diff < 0) return { key: keyFromStart(estStart.getTime()), isCurrent: false };
  }

  const key = keyFromStart(estStart.getTime());
  const opened = await Device.updateOne(
    { _id: device._id, currentBootKey: device.currentBootKey },
    { $set: { currentBootKey: key, currentBootId: null, currentBootAt: estStart } },
  );
  if (opened.modifiedCount === 1) return { key, isCurrent: true };
  if (attempt > 0) return { key, isCurrent: false };
  // Outra requisicao abriu a ligada antes: rele e tenta casar com ela.
  const fresh = await Device.findById(device._id);
  device.currentBootKey = fresh?.currentBootKey ?? null;
  device.currentBootId = fresh?.currentBootId ?? null;
  device.currentBootAt = fresh?.currentBootAt ?? null;
  return resolveLiveBoot(device, null, estStart, attempt + 1);
}

export async function ingestFrames(device: DeviceDoc, frames: Frame[]): Promise<IngestResult> {
  await checkDeviceIdentity(device, frames);
  const now = Date.now();
  const prior = {
    key: device.currentBootKey,
    startMs: device.currentBootAt?.getTime() ?? null,
    lastStored: device.lastStored,
  };

  const segments = segmentBatch(frames);
  const live = segments.at(-1)!;
  const liveLast = frames[live.indices.at(-1)!]!;
  const liveBoot = await resolveLiveBoot(device, live.bootId, new Date(now - liveLast.timestamp_ms));
  if (liveBoot.isCurrent && prior.key && prior.key !== liveBoot.key) {
    // Depois de um reboot a pulseira nao fala mais dos alertas da ligada anterior: sem
    // isso eles ficariam "ativos" para sempre. Queda e panico continuam pendentes de
    // atendimento no app, porque so "acknowledged" encerra um alerta travado.
    await Alert.updateMany(
      { deviceId: device._id, bootKey: { $ne: liveBoot.key }, status: 'active' },
      { $set: { status: 'normalized' } },
    );
  }

  // Ligada e instante de chegada de cada frame. Do mais novo para o mais antigo:
  // o trecho vivo ancora no relogio do servidor; os anteriores, na ligada conhecida
  // ou logo antes do trecho seguinte.
  const keys: string[] = new Array<string>(frames.length);
  const receivedAt: Date[] = new Array<Date>(frames.length);
  let nextSegmentStart = now - liveLast.timestamp_ms;
  for (let s = segments.length - 1; s >= 0; s--) {
    const seg = segments[s]!;
    const segLast = frames[seg.indices.at(-1)!]!;
    let key: string;
    let at: (f: Frame) => number;
    if (s === segments.length - 1) {
      key = liveBoot.key;
      at = (f) => now - (liveLast.timestamp_ms - f.timestamp_ms);
    } else if (seg.bootId !== null) {
      key = keyFromBootId(seg.bootId);
      const end = nextSegmentStart - 1_000;
      at = (f) => end - (segLast.timestamp_ms - f.timestamp_ms);
    } else if (s === 0 && prior.key && prior.key !== liveBoot.key && prior.startMs !== null) {
      key = prior.key;
      const start = prior.startMs;
      at = (f) => start + f.timestamp_ms;
    } else {
      const end = nextSegmentStart - 1_000;
      key = keyFromStart(end - segLast.timestamp_ms);
      at = (f) => end - (segLast.timestamp_ms - f.timestamp_ms);
    }
    for (const i of seg.indices) {
      keys[i] = key;
      receivedAt[i] = new Date(at(frames[i]!));
    }
    nextSegmentStart = receivedAt[seg.indices[0]!]!.getTime() - frames[seg.indices[0]!]!.timestamp_ms;
  }

  const assignment = await Assignment.findOne({ deviceId: device._id, releasedAt: null }).lean();
  const patientId: Types.ObjectId | null = assignment?.patientId ?? null;

  // Leituras: amostradas, com upsert pela chave natural (primeira entrega vence).
  let prev = toSampleState(prior.lastStored);
  let lastStored: { sample: SampleState; at: Date } | null = null;
  const readingOps: AnyBulkWriteOperation[] = [];
  frames.forEach((f, i) => {
    const sample = sampleOf(f, keys[i]!);
    if (!shouldStore(prev, sample)) return;
    readingOps.push({
      updateOne: {
        filter: { deviceId: device._id, bootKey: keys[i]!, uptimeMs: f.timestamp_ms },
        update: { $setOnInsert: readingDoc(device._id, patientId, f, keys[i]!, receivedAt[i]!) },
        upsert: true,
      },
    });
    prev = sample;
    if (keys[i] === liveBoot.key) lastStored = { sample, at: receivedAt[i]! };
  });
  let gravadas = 0;
  let duplicadas = 0;
  if (readingOps.length) {
    const r = await Reading.bulkWrite(readingOps, { ordered: false });
    gravadas = r.upsertedCount;
    duplicadas = r.matchedCount;
  }

  // Alertas: processados em todo frame, inclusive nos descartados pela amostragem.
  const alertOps: AnyBulkWriteOperation[] = [];
  frames.forEach((f, i) => {
    for (const a of f.alerts ?? []) {
      const filter = { deviceId: device._id, bootKey: keys[i]!, alertKey: a.id, sinceUptimeMs: a.since_ms };
      const onInsert = {
        patientId,
        level: a.level,
        isLatched: LATCHED_ALERTS.includes(a.id),
        firstSeenAt: receivedAt[i]!,
      };
      if (a.active) {
        alertOps.push({
          updateOne: {
            filter,
            update: {
              $setOnInsert: { ...onInsert, status: 'active' },
              $max: { lastSeenAt: receivedAt[i]! },
              ...(a.detail !== undefined ? { $set: { detail: a.detail } } : {}),
            },
            upsert: true,
          },
        });
      } else {
        // Ja passou: nasce normalizado se nao existia, e um ativo vira normalizado.
        // Alerta reconhecido nao volta atras.
        alertOps.push({
          updateOne: {
            filter,
            update: { $setOnInsert: { ...onInsert, status: 'normalized', lastSeenAt: receivedAt[i]! } },
            upsert: true,
          },
        });
        alertOps.push({
          updateOne: {
            filter: { ...filter, status: 'active' },
            update: { $set: { status: 'normalized' }, $max: { lastSeenAt: receivedAt[i]! } },
          },
        });
      }
    }
  });
  let criados = 0;
  let atualizados = 0;
  if (alertOps.length) {
    const r = await Alert.bulkWrite(alertOps, { ordered: true });
    criados = r.upsertedCount;
    atualizados = r.modifiedCount;
  }

  await updateDeviceState(device, liveLast, liveBoot, receivedAt[live.indices.at(-1)!]!, lastStored);
  const fresh = (await Device.findById(device._id))!;
  if (liveBoot.isCurrent) await reconcileAck(fresh, liveLast, liveBoot.key);
  const descida = await buildDownlink(fresh, { consume: true });

  return {
    deviceId: String(device._id),
    bandNumber: device.bandNumber,
    patientId: patientId ? String(patientId) : null,
    ligadaAt: fresh.currentBootAt?.toISOString() ?? null,
    source: 'direct',
    recebidos: frames.length,
    gravadas,
    duplicadas,
    amostradas: frames.length - readingOps.length,
    alertas: { criados, atualizados },
    ...(descida ? { descida } : {}),
  };
}

function readingDoc(deviceId: Types.ObjectId, patientId: Types.ObjectId | null, f: Frame, bootKey: string, at: Date) {
  return {
    deviceId,
    patientId,
    bootKey,
    uptimeMs: f.timestamp_ms,
    receivedAt: at,
    posture: {
      id: f.posture?.id ?? 'unknown',
      inclination: f.posture?.inclination ?? null,
      stable: f.posture?.stable ?? null,
    },
    movement: {
      class: f.movement?.class ?? 'unknown',
      energy: f.movement?.energy ?? null,
      tremor: f.movement?.tremor ?? null,
      tremorFreq: f.movement?.tremor_freq ?? null,
      odd: f.movement?.odd ?? null,
    },
    fall: {
      detected: f.fall?.detected ?? false,
      simulated: f.fall?.simulated ?? false,
      phase: f.fall?.phase ?? 0,
      count: f.fall?.count ?? 0,
    },
    panic: { active: f.panic?.active ?? false, count: f.panic?.count ?? 0 },
    batteryPct: f.battery?.percent ?? null,
    rssi: rssiOf(f),
  };
}

/** gateway.rssi e o enlace ESP-NOW, que e o que diz se a pulseira esta sendo ouvida. */
const rssiOf = (f: Frame) => f.gateway?.rssi ?? f.network?.rssi ?? null;

type StoredSample = DeviceDoc['lastStored'];

function toSampleState(s: StoredSample): SampleState | null {
  if (!s?.bootKey) return null;
  return {
    bootKey: s.bootKey,
    uptimeMs: s.uptimeMs ?? 0,
    postureId: s.postureId ?? null,
    movementClass: s.movementClass ?? null,
    fallDetected: s.fallDetected ?? false,
    panicActive: s.panicActive ?? false,
    alertWorst: (s.alertWorst as SampleState['alertWorst']) ?? null,
  };
}

/** Grava o estado so se ele for mais novo: um envio atrasado nao recua o que ja se viu. */
async function advance(deviceId: Types.ObjectId, field: 'lastSample' | 'lastStored', sample: SampleState, at: Date) {
  await Device.updateOne(
    {
      _id: deviceId,
      $or: [
        { [field]: null },
        { [`${field}.bootKey`]: { $ne: sample.bootKey } },
        { [`${field}.uptimeMs`]: { $lt: sample.uptimeMs } },
      ],
    },
    { $set: { [field]: { ...sample, at } } },
  );
}

async function updateDeviceState(
  device: DeviceDoc,
  last: Frame,
  boot: LiveBoot,
  lastAt: Date,
  lastStored: { sample: SampleState; at: Date } | null,
) {
  const set: Record<string, unknown> = { lastSeenAt: new Date() };
  if (last.device_name !== undefined) set.deviceName = last.device_name;
  if (last.firmware !== undefined) set.firmware = last.firmware;
  const link = last.network?.link;
  if (link && (LINK_MODES as readonly string[]).includes(link)) set.linkMode = link;
  if (last.battery?.percent !== undefined) set.batteryPct = last.battery.percent;
  const rssi = rssiOf(last);
  if (rssi !== null) set.rssi = rssi;
  if (last.config_version !== undefined) set.reportedConfigVersion = last.config_version;
  await Device.updateOne({ _id: device._id }, { $set: set });

  if (!boot.isCurrent) return;
  await advance(device._id, 'lastSample', sampleOf(last, boot.key), lastAt);
  if (lastStored) await advance(device._id, 'lastStored', lastStored.sample, lastStored.at);
}
