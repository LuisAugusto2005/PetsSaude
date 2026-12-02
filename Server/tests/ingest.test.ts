import { describe, expect, it } from 'vitest';
import { Device } from '../src/modules/devices/device.model.js';
import { Alert } from '../src/modules/telemetry/alert.model.js';
import { Reading } from '../src/modules/telemetry/reading.model.js';
import { frame, post, setupBand } from './band.js';
import { api } from './helpers.js';

describe('contrato', () => {
  it('aceita o frame do contrato e responde 202 no formato combinado', async () => {
    const b = await setupBand();
    const res = await post(b, { ...frame(), boot_id: 42, motion: { ax: 1 }, free_heap: 1000 }).expect(202);
    expect(res.body).toMatchObject({
      bandNumber: 12,
      patientId: b.patientId,
      source: 'direct',
      recebidos: 1,
      gravadas: 1,
      duplicadas: 0,
      amostradas: 0,
      alertas: { criados: 0, atualizados: 0 },
    });
    expect(res.body.ligadaAt).toBeTypeOf('string');
    expect(res.body.descida).toBeUndefined();
    const r = await Reading.findOne().lean();
    expect(r).toMatchObject({ posture: { id: 'lying', inclination: 85 }, rssi: -58, bootKey: 'b:42' });
  });

  it('lote de frames, ate 200', async () => {
    const b = await setupBand();
    const lote = Array.from({ length: 30 }, (_, i) => frame({ timestamp_ms: 1000 + i * 2000 }));
    const res = await post(b, lote).expect(202);
    expect(res.body.recebidos).toBe(30);
    expect(res.body.gravadas + res.body.duplicadas + res.body.amostradas).toBe(30);
    await post(b, Array.from({ length: 201 }, () => frame())).expect(400);
  });

  it('erros: sem token 401, token de usuario 401, tipo errado 400, banda errada 409, lote misturado 400, baixada 403', async () => {
    const b = await setupBand();
    await api().post('/api/ingest/telemetry').send(frame()).expect(401);
    await api().post('/api/ingest/telemetry').set(b.nurse.auth).send(frame()).expect(401);
    await post(b, frame({ fall: { phase: 'confirmada' } })).expect(400);
    await post(b, frame({ device_id: 7 })).expect(409);
    await post(b, [frame(), frame({ device_id: 7 })]).expect(400);
    await post(b, { device_id: 12 }).expect(400);
    await api().post(`/api/devices/${b.deviceId}/release`).set(b.nurse.auth).send({}).expect(200);
    await api().patch(`/api/devices/${b.deviceId}`).set(b.admin.auth).send({ status: 'retired' }).expect(200);
    await post(b, frame()).expect(403);
  });

  it('token revogado ou rotacionado para de funcionar', async () => {
    const b = await setupBand();
    await api().post(`/api/devices/${b.deviceId}/ingest-token`).set(b.admin.auth).expect(201);
    await post(b, frame()).expect(401);
  });

  it('device_id em texto amarra no primeiro uso', async () => {
    const b = await setupBand();
    await post(b, frame({ device_id: 'vitalwatch-0012' })).expect(202);
    expect((await Device.findById(b.deviceId))?.deviceId).toBe('vitalwatch-0012');
    await post(b, frame({ device_id: 'outra-coisa', timestamp_ms: 600000 })).expect(409);
  });

  it('postura desconhecida vira unknown, sem derrubar o frame', async () => {
    const b = await setupBand();
    await post(b, frame({ posture: { id: 'handstand' } })).expect(202);
    expect((await Reading.findOne().lean())?.posture?.id).toBe('unknown');
  });

  it('pulseira sem emprestimo grava sem paciente', async () => {
    const b = await setupBand(12, false);
    const res = await post(b, frame()).expect(202);
    expect(res.body.patientId).toBeNull();
  });
});

describe('ligadas e duplicatas', () => {
  it('com boot_id, reentregar o lote inteiro sai como duplicada', async () => {
    const b = await setupBand();
    const lote = [0, 60_000, 120_000].map((t) => frame({ boot_id: 3, timestamp_ms: 10_000 + t }));
    await post(b, lote).expect(202);
    const again = await post(b, lote).expect(202);
    expect(again.body).toMatchObject({ gravadas: 0, duplicadas: 3 });
    expect(await Reading.countDocuments()).toBe(3);
  });

  it('sem boot_id, reentregar um lote recente nao abre ligada nova', async () => {
    const b = await setupBand();
    const lote = [0, 60_000, 120_000].map((t) => frame({ timestamp_ms: 500_000 + t }));
    await post(b, lote).expect(202);
    await post(b, frame({ timestamp_ms: 700_000 })).expect(202);
    const again = await post(b, lote).expect(202);
    expect(again.body.gravadas).toBe(0);
    expect(await Reading.countDocuments()).toBe(4);
    expect(new Set((await Reading.find().lean()).map((r) => r.bootKey)).size).toBe(1);
  });

  it('sem boot_id, reboot real abre ligada nova', async () => {
    const b = await setupBand();
    await post(b, frame({ timestamp_ms: 3_600_000 })).expect(202);
    const before = await Device.findById(b.deviceId);
    await post(b, frame({ timestamp_ms: 5_000 })).expect(202);
    const after = await Device.findById(b.deviceId);
    expect(after?.currentBootKey).not.toBe(before?.currentBootKey);
  });

  it('reboot no meio do lote separa as ligadas e mantem o espacamento', async () => {
    const b = await setupBand();
    const lote = [
      frame({ timestamp_ms: 900_000 }),
      frame({ timestamp_ms: 960_000 }),
      frame({ timestamp_ms: 2_000 }),
      frame({ timestamp_ms: 62_000 }),
    ];
    await post(b, lote).expect(202);
    const rs = await Reading.find().sort({ receivedAt: 1 }).lean();
    expect(new Set(rs.map((r) => r.bootKey)).size).toBe(2);
    expect(rs.map((r) => r.uptimeMs)).toEqual([900_000, 960_000, 2_000, 62_000]);
    expect(rs[1]!.receivedAt.getTime() - rs[0]!.receivedAt.getTime()).toBe(60_000);
    expect(rs[3]!.receivedAt.getTime() - rs[2]!.receivedAt.getTime()).toBe(60_000);
  });

  it('o mesmo frame enviado duas vezes ao mesmo tempo vira um documento so', async () => {
    const b = await setupBand();
    await post(b, frame({ timestamp_ms: 100_000 })).expect(202);
    const f = frame({
      timestamp_ms: 5_000,
      alerts: [{ id: 'fall', level: 'critical', since_ms: 4_000, active: true }],
    });
    const [r1, r2] = await Promise.all([post(b, f), post(b, f)]);
    expect(r1.status).toBe(202);
    expect(r2.status).toBe(202);
    expect(await Alert.countDocuments()).toBe(1);
    expect(await Reading.countDocuments({ uptimeMs: 5_000 })).toBe(1);
  });
});

describe('amostragem', () => {
  it('uma leitura por minuto parado, mais toda mudanca', async () => {
    const b = await setupBand();
    const parado = Array.from({ length: 60 }, (_, i) => frame({ boot_id: 1, timestamp_ms: i * 2_000 }));
    const res = await post(b, parado).expect(202);
    expect(res.body.gravadas).toBe(2);
    const caiu = frame({
      boot_id: 1,
      timestamp_ms: 121_000,
      fall: { detected: true, phase: 3, count: 1 },
      alerts: [{ id: 'fall', level: 'critical', since_ms: 121_000, active: true }],
    });
    const r2 = await post(b, caiu).expect(202);
    expect(r2.body.gravadas).toBe(1);
  });
});

describe('alertas', () => {
  const fall = (active: boolean, t = 50_000) => ({ id: 'fall', level: 'critical', since_ms: 40_000, active, t });

  it('cria uma ocorrencia, atualiza e normaliza', async () => {
    const b = await setupBand();
    const r1 = await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, alerts: [fall(true)] })).expect(202);
    expect(r1.body.alertas.criados).toBe(1);
    await post(b, frame({ boot_id: 1, timestamp_ms: 52_000, alerts: [fall(true)] })).expect(202);
    expect(await Alert.countDocuments()).toBe(1);
    await post(b, frame({ boot_id: 1, timestamp_ms: 54_000, alerts: [fall(false)] })).expect(202);
    const a = await Alert.findOne().lean();
    expect(a).toMatchObject({ status: 'normalized', isLatched: true, patientId: expect.anything() });
  });

  it('alerta visto so depois de passar nasce normalizado', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, alerts: [{ id: 'tremor', level: 'warn', since_ms: 1_000, active: false }] })).expect(202);
    expect((await Alert.findOne().lean())?.status).toBe('normalized');
  });

  it('reconhecido nao volta a ativo nem a normalizado', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, alerts: [fall(true)] })).expect(202);
    const a = await Alert.findOne();
    await api().post(`/api/alerts/${a!.id}/acknowledge`).set(b.nurse.auth).expect(200);
    await post(b, frame({ boot_id: 1, timestamp_ms: 52_000, alerts: [fall(true)] })).expect(202);
    await post(b, frame({ boot_id: 1, timestamp_ms: 54_000, alerts: [fall(false)] })).expect(202);
    expect((await Alert.findById(a!.id))?.status).toBe('acknowledged');
  });

  it('reboot encerra os alertas ativos da ligada anterior', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, alerts: [fall(true)] })).expect(202);
    await post(b, frame({ boot_id: 2, timestamp_ms: 3_000 })).expect(202);
    const a = await Alert.findOne().lean();
    expect(a?.status).toBe('normalized');
    const st = await api().get(`/api/patients/${b.patientId}/status`).set(b.nurse.auth).expect(200);
    expect(st.body.activeAlerts).toHaveLength(0);
  });

  it('id de alerta fora do contrato da 400', async () => {
    const b = await setupBand();
    await post(b, frame({ alerts: [{ id: 'fire', level: 'critical', since_ms: 1, active: true }] })).expect(400);
  });
});
