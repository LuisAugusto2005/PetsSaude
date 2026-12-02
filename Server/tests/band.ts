import { api, createActor, createPatient, type Actor } from './helpers.js';

export interface Band {
  admin: Actor;
  nurse: Actor;
  deviceId: string;
  patientId: string;
  token: string;
  auth: { Authorization: string };
}

export async function setupBand(bandNumber = 12, assign = true): Promise<Band> {
  const admin = await createActor(['admin']);
  const nurse = await createActor(['enfermagem']);
  const dev = await api().post('/api/devices').set(admin.auth).send({ bandNumber }).expect(201);
  const tok = await api().post(`/api/devices/${dev.body.id}/ingest-token`).set(admin.auth).expect(201);
  const patientId = await createPatient(nurse);
  if (assign) await api().post(`/api/devices/${dev.body.id}/assign`).set(nurse.auth).send({ patientId }).expect(201);
  return {
    admin,
    nurse,
    deviceId: dev.body.id,
    patientId,
    token: tok.body.ingestToken,
    auth: { Authorization: `Bearer ${tok.body.ingestToken}` },
  };
}

/** Exemplo da secao 4 do contrato-firmware.md. */
export function frame(over: Record<string, unknown> = {}) {
  return {
    device_id: 12,
    timestamp_ms: 512400,
    posture: { id: 'lying', label: 'deitado', inclination: 85, stable: true },
    movement: { class: 'rest', energy: 0.012, tremor: false, odd: false },
    fall: { detected: false, simulated: false, phase: 0, count: 0 },
    panic: { active: false, count: 0 },
    network: { link: 'espnow', mode: 'STA', ip: '192.168.0.13' },
    gateway: { name: 'vitalwatchgateway', channel: 10, rssi: -58 },
    alerts: [],
    ...over,
  };
}

export const post = (b: Band, body: unknown) => api().post('/api/ingest/telemetry').set(b.auth).send(body as object);
