import { describe, expect, it } from 'vitest';
import { Assignment } from '../src/modules/devices/assignment.model.js';
import { Device } from '../src/modules/devices/device.model.js';
import { api, createActor, createPatient, type Actor } from './helpers.js';

async function createDevice(admin: Actor, bandNumber = 12): Promise<string> {
  const res = await api().post('/api/devices').set(admin.auth).send({ bandNumber }).expect(201);
  return res.body.id as string;
}

describe('devices', () => {
  it('so admin cadastra; numero unico', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    await api().post('/api/devices').set(nurse.auth).send({ bandNumber: 1 }).expect(403);
    await createDevice(admin, 1);
    await api().post('/api/devices').set(admin.auth).send({ bandNumber: 1 }).expect(409);
    await api().post('/api/devices').set(admin.auth).send({ bandNumber: 10000 }).expect(400);
  });

  it('enfermagem ve pulseiras livres e atribui ao seu paciente', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    const deviceId = await createDevice(admin);
    const patientId = await createPatient(nurse);
    const list = await api().get('/api/devices').set(nurse.auth).expect(200);
    expect(list.body.items).toHaveLength(1);
    await api().post(`/api/devices/${deviceId}/assign`).set(nurse.auth).send({ patientId }).expect(201);
    const status = await api().get(`/api/patients/${patientId}/status`).set(nurse.auth).expect(200);
    expect(status.body.device).toMatchObject({ bandNumber: 12, online: false });
    expect((await Device.findById(deviceId))?.status).toBe('assigned');
  });

  it('nao tira a pulseira de paciente de outra enfermeira', async () => {
    const admin = await createActor(['admin']);
    const a = await createActor(['enfermagem']);
    const b = await createActor(['enfermagem']);
    const deviceId = await createDevice(admin);
    const pa = await createPatient(a, 'Paciente A');
    const pb = await createPatient(b, 'Paciente B');
    await api().post(`/api/devices/${deviceId}/assign`).set(a.auth).send({ patientId: pa }).expect(201);
    await api().post(`/api/devices/${deviceId}/assign`).set(b.auth).send({ patientId: pb }).expect(409);
    const open = await Assignment.findOne({ deviceId, releasedAt: null });
    expect(String(open?.patientId)).toBe(pa);
  });

  it('trocar de pulseira fecha o emprestimo anterior e libera a antiga', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    const d1 = await createDevice(admin, 1);
    const d2 = await createDevice(admin, 2);
    const p = await createPatient(nurse);
    await api().post(`/api/devices/${d1}/assign`).set(nurse.auth).send({ patientId: p }).expect(201);
    await api().post(`/api/devices/${d2}/assign`).set(nurse.auth).send({ patientId: p }).expect(201);
    expect((await Device.findById(d1))?.status).toBe('available');
    expect(await Assignment.countDocuments({ patientId: p, releasedAt: null })).toBe(1);
    // Repetir a mesma atribuicao e idempotente.
    await api().post(`/api/devices/${d2}/assign`).set(nurse.auth).send({ patientId: p }).expect(201);
    expect(await Assignment.countDocuments({ patientId: p })).toBe(2);
  });

  it('quem cuidou de um portador anterior nao ve a pulseira nem o novo portador', async () => {
    const admin = await createActor(['admin']);
    const a = await createActor(['enfermagem']);
    const b = await createActor(['enfermagem']);
    const deviceId = await createDevice(admin);
    const pa = await createPatient(a, 'Paciente A');
    const pb = await createPatient(b, 'Paciente B');
    await api().post(`/api/devices/${deviceId}/assign`).set(a.auth).send({ patientId: pa }).expect(201);
    await api().post(`/api/devices/${deviceId}/release`).set(a.auth).send({}).expect(200);
    await api().post(`/api/devices/${deviceId}/assign`).set(b.auth).send({ patientId: pb }).expect(201);
    await api().get(`/api/devices/${deviceId}`).set(a.auth).expect(404);
    await api().get(`/api/devices/${deviceId}/assignments`).set(a.auth).expect(404);
    const asB = await api().get(`/api/devices/${deviceId}/assignments`).set(b.auth).expect(200);
    expect(asB.body.items.map((x: { patient: { name: string } }) => x.patient.name)).toEqual(['Paciente B']);
  });

  it('familia nao gerencia pulseira; liberar pode encerrar o acesso da familia', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    const family = await createActor(['responsavel']);
    const deviceId = await createDevice(admin);
    const p = await createPatient(nurse);
    await api().post(`/api/patients/${p}/carelinks`).set(nurse.auth).send({ caregiverEmail: family.email, relation: 'responsavel' }).expect(201);
    await api().post(`/api/devices/${deviceId}/assign`).set(family.auth).send({ patientId: p }).expect(403);
    await api().post(`/api/devices/${deviceId}/assign`).set(nurse.auth).send({ patientId: p }).expect(201);
    await api().get(`/api/devices/${deviceId}`).set(family.auth).expect(200);
    await api().post(`/api/devices/${deviceId}/commands`).set(family.auth).send({ cmd: 'beep' }).expect(403);
    const rel = await api().post(`/api/devices/${deviceId}/release`).set(nurse.auth).send({ revokeResponsaveis: true }).expect(200);
    expect(rel.body.revokedResponsaveis).toBe(1);
    await api().get(`/api/patients/${p}`).set(family.auth).expect(404);
  });

  it('pulseira em manutencao nao e atribuida; atribuida nao muda de status', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    const deviceId = await createDevice(admin);
    const p = await createPatient(nurse);
    await api().patch(`/api/devices/${deviceId}`).set(admin.auth).send({ status: 'maintenance' }).expect(200);
    await api().post(`/api/devices/${deviceId}/assign`).set(nurse.auth).send({ patientId: p }).expect(409);
    await api().patch(`/api/devices/${deviceId}`).set(admin.auth).send({ status: 'available' }).expect(200);
    await api().post(`/api/devices/${deviceId}/assign`).set(nurse.auth).send({ patientId: p }).expect(201);
    await api().patch(`/api/devices/${deviceId}`).set(admin.auth).send({ status: 'retired' }).expect(409);
  });

  it('token de ingest: mostrado uma vez, rotaciona', async () => {
    const admin = await createActor(['admin']);
    const deviceId = await createDevice(admin);
    const t1 = await api().post(`/api/devices/${deviceId}/ingest-token`).set(admin.auth).expect(201);
    expect(t1.body.ingestToken).toMatch(/^vwd_[A-Za-z0-9_-]{43}$/);
    const read = await api().get(`/api/devices/${deviceId}`).set(admin.auth).expect(200);
    expect(read.body.ingestTokenHash).toBeUndefined();
    const t2 = await api().post(`/api/devices/${deviceId}/ingest-token`).set(admin.auth).expect(201);
    expect(t2.body.ingestToken).not.toBe(t1.body.ingestToken);
  });

  it('config desejada incrementa a versao', async () => {
    const admin = await createActor(['admin']);
    const deviceId = await createDevice(admin);
    const r1 = await api().patch(`/api/devices/${deviceId}/desired-config`).set(admin.auth).send({ fallSensitivity: 3 }).expect(200);
    expect(r1.body.desired.version).toBe(1);
    expect(r1.body.applied).toBe(false);
    const r2 = await api().patch(`/api/devices/${deviceId}/desired-config`).set(admin.auth).send({ sampleIntervalMs: 2000 }).expect(200);
    expect(r2.body.desired).toMatchObject({ version: 2, fallSensitivity: 3, sampleIntervalMs: 2000 });
  });
});
