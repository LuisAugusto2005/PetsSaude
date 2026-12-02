import { describe, expect, it } from 'vitest';
import { DeviceCommand } from '../src/modules/commands/command.model.js';
import { Alert } from '../src/modules/telemetry/alert.model.js';
import { api, createActor } from './helpers.js';
import { frame, post, setupBand } from './band.js';

const panic = (active: boolean, since = 30_000) => ({ id: 'panic', level: 'critical', since_ms: since, active });

describe('ack', () => {
  it('reconhecer panico arma a marca; repete ate a pulseira confirmar', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 42, timestamp_ms: 31_000, alerts: [panic(true)] })).expect(202);
    const alert = await Alert.findOne();
    await api().post(`/api/alerts/${alert!.id}/acknowledge`).set(b.nurse.auth).expect(200);

    const r1 = await post(b, frame({ boot_id: 42, timestamp_ms: 33_000, alerts: [panic(true)] })).expect(202);
    expect(r1.body.descida).toEqual({ band: 12, ack: { boot_id: 42, until_ms: 30_000 } });
    const r2 = await post(b, frame({ boot_id: 42, timestamp_ms: 35_000, alerts: [panic(true)] })).expect(202);
    expect(r2.body.descida.ack).toEqual({ boot_id: 42, until_ms: 30_000 });

    const r3 = await post(b, frame({ boot_id: 42, timestamp_ms: 37_000, alerts: [panic(false)] })).expect(202);
    expect(r3.body.descida).toBeUndefined();
  });

  it('a marca so sobe', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 61_000, alerts: [panic(true, 30_000), panic(true, 60_000)] })).expect(202);
    const [older, newer] = await Alert.find().sort({ sinceUptimeMs: 1 });
    await api().post(`/api/alerts/${newer!.id}/acknowledge`).set(b.nurse.auth).expect(200);
    await api().post(`/api/alerts/${older!.id}/acknowledge`).set(b.nurse.auth).expect(200);
    const r = await post(b, frame({ boot_id: 1, timestamp_ms: 63_000, alerts: [panic(true, 60_000)] })).expect(202);
    expect(r.body.descida.ack.until_ms).toBe(60_000);
  });

  it('alerta de ligada anterior nao arma marca na ligada nova', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 31_000, alerts: [panic(true)] })).expect(202);
    const alert = await Alert.findOne();
    await post(b, frame({ boot_id: 2, timestamp_ms: 1_000 })).expect(202);
    await api().post(`/api/alerts/${alert!.id}/acknowledge`).set(b.nurse.auth).expect(200);
    const r = await post(b, frame({ boot_id: 2, timestamp_ms: 3_000 })).expect(202);
    expect(r.body.descida).toBeUndefined();
  });

  it('familia sem permissao nao reconhece; estranho recebe 404', async () => {
    const b = await setupBand();
    const family = await createActor(['responsavel']);
    const stranger = await createActor(['enfermagem']);
    await api().post(`/api/patients/${b.patientId}/carelinks`).set(b.nurse.auth).send({ caregiverEmail: family.email, relation: 'responsavel' }).expect(201);
    await post(b, frame({ boot_id: 1, alerts: [panic(true)] })).expect(202);
    const alert = await Alert.findOne();
    await api().post(`/api/alerts/${alert!.id}/acknowledge`).set(family.auth).expect(403);
    await api().post(`/api/alerts/${alert!.id}/acknowledge`).set(stranger.auth).expect(404);
    const ok = await api().post(`/api/alerts/${alert!.id}/acknowledge`).set(b.nurse.auth).expect(200);
    expect(ok.body).toMatchObject({ status: 'acknowledged', acknowledgedVia: 'app' });
  });
});

describe('comandos', () => {
  it('entregues uma vez, em ordem, por codigo', async () => {
    const b = await setupBand();
    await api().post(`/api/devices/${b.deviceId}/commands`).set(b.nurse.auth).send({ cmd: 'beep', arg: 2 }).expect(202);
    await api().post(`/api/devices/${b.deviceId}/commands`).set(b.nurse.auth).send({ cmd: 'test_fall' }).expect(202);
    const r1 = await post(b, frame()).expect(202);
    expect(r1.body.descida.commands.map((c: { code: number }) => c.code)).toEqual([4, 3]);
    expect(r1.body.descida.commands[0]).toMatchObject({ cmd: 'beep', code: 4, arg: 2 });
    expect(r1.body.descida.commands[0].nonce).toBeTypeOf('string');
    const r2 = await post(b, frame({ timestamp_ms: 514_400 })).expect(202);
    expect(r2.body.descida).toBeUndefined();
  });

  it('comando expirado nao sai', async () => {
    const b = await setupBand();
    await api().post(`/api/devices/${b.deviceId}/commands`).set(b.nurse.auth).send({ cmd: 'beep' }).expect(202);
    await DeviceCommand.updateMany({}, { $set: { expiresAt: new Date(Date.now() - 1000) } });
    const r = await post(b, frame()).expect(202);
    expect(r.body.descida).toBeUndefined();
  });

  it('dois envios simultaneos nao entregam o mesmo comando duas vezes', async () => {
    const b = await setupBand();
    await api().post(`/api/devices/${b.deviceId}/commands`).set(b.nurse.auth).send({ cmd: 'beep' }).expect(202);
    const [r1, r2] = await Promise.all([post(b, frame()), post(b, frame())]);
    const total = [r1, r2].reduce((n, r) => n + (r.body.descida?.commands?.length ?? 0), 0);
    expect(total).toBe(1);
  });

  it('GET /ingest/commands consulta sem consumir', async () => {
    const b = await setupBand();
    await api().post(`/api/devices/${b.deviceId}/commands`).set(b.nurse.auth).send({ cmd: 'beep' }).expect(202);
    const peek = await api().get('/api/ingest/commands').set(b.auth).expect(200);
    expect(peek.body.descida.commands).toHaveLength(1);
    const r = await post(b, frame()).expect(202);
    expect(r.body.descida.commands).toHaveLength(1);
    await api().get('/api/ingest/commands').set(b.nurse.auth).expect(401);
  });

  it('comando invalido ou sem permissao', async () => {
    const b = await setupBand();
    await api().post(`/api/devices/${b.deviceId}/commands`).set(b.nurse.auth).send({ cmd: 'self_destruct' }).expect(400);
    const stranger = await createActor(['enfermagem']);
    await api().post(`/api/devices/${b.deviceId}/commands`).set(stranger.auth).send({ cmd: 'beep' }).expect(404);
  });
});

describe('config', () => {
  it('reenviada ate a pulseira ecoar a versao', async () => {
    const b = await setupBand();
    await api().patch(`/api/devices/${b.deviceId}/desired-config`).set(b.nurse.auth).send({ fallSensitivity: 3 }).expect(200);
    const r1 = await post(b, frame()).expect(202);
    expect(r1.body.descida.config).toEqual({ version: 1, fall_sensitivity: 3 });
    const r2 = await post(b, frame({ timestamp_ms: 514_400, config_version: 1 })).expect(202);
    expect(r2.body.descida).toBeUndefined();
  });
});
