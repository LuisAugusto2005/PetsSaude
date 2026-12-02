import { describe, expect, it } from 'vitest';
import { AccessLog } from '../src/modules/audit/accessLog.model.js';
import { csvCell } from '../src/modules/telemetry/export.service.js';
import { frame, post, setupBand } from './band.js';
import { api, createActor } from './helpers.js';

const fall = { id: 'fall', level: 'critical', since_ms: 40_000, active: true, detail: '=HYPERLINK("x")' };

describe('status ao vivo', () => {
  it('mostra pulseira online, ultimo estado e alertas ativos', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, battery: { percent: 77 }, alerts: [fall] })).expect(202);
    const res = await api().get(`/api/patients/${b.patientId}/status`).set(b.nurse.auth).expect(200);
    expect(res.body.device).toMatchObject({
      bandNumber: 12,
      online: true,
      batteryPct: 77,
      rssi: -58,
      lastSample: { posture: 'lying', movement: 'rest', alertWorst: 'critical' },
    });
    expect(res.body.activeAlerts).toHaveLength(1);
    expect(res.body.activeAlerts[0]).toMatchObject({ alertKey: 'fall', level: 'critical', status: 'active' });
  });
});

describe('historico', () => {
  it('leituras e alertas paginados, com filtro e registro de acesso', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, alerts: [fall] })).expect(202);
    const r = await api().get(`/api/patients/${b.patientId}/readings`).set(b.nurse.auth).expect(200);
    expect(r.body).toMatchObject({ total: 1, page: 1 });
    const a = await api().get(`/api/patients/${b.patientId}/alerts?status=active`).set(b.nurse.auth).expect(200);
    expect(a.body.total).toBe(1);
    const none = await api().get(`/api/patients/${b.patientId}/alerts?status=acknowledged`).set(b.nurse.auth).expect(200);
    expect(none.body.total).toBe(0);
    expect(await AccessLog.countDocuments({ action: { $in: ['read_readings', 'read_alerts'] } })).toBe(3);
  });

  it('sem viewHistory nao le historico, mas ve o status', async () => {
    const b = await setupBand();
    const family = await createActor(['responsavel']);
    const link = await api()
      .post(`/api/patients/${b.patientId}/carelinks`)
      .set(b.nurse.auth)
      .send({ caregiverEmail: family.email, relation: 'responsavel', permissions: { viewHistory: false } })
      .expect(201);
    expect(link.body.permissions.viewHistory).toBe(false);
    await api().get(`/api/patients/${b.patientId}/readings`).set(family.auth).expect(403);
    await api().get(`/api/patients/${b.patientId}/status`).set(family.auth).expect(200);
  });

  it('linha do tempo: cadastro, vinculo, pulseira e reconhecimento', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, alerts: [fall] })).expect(202);
    const alerts = await api().get(`/api/patients/${b.patientId}/alerts`).set(b.nurse.auth).expect(200);
    await api().post(`/api/alerts/${alerts.body.items[0].id}/acknowledge`).set(b.nurse.auth).expect(200);
    const h = await api().get(`/api/patients/${b.patientId}/history`).set(b.nurse.auth).expect(200);
    const types = h.body.items.map((e: { type: string }) => e.type);
    expect(types).toEqual(expect.arrayContaining(['patient_created', 'caregiver_linked', 'device_assigned', 'alert_acknowledged']));
    expect(h.body.items[0].by.name).toBeTypeOf('string');
  });

  it('registro de acesso so para o dono', async () => {
    const b = await setupBand();
    const family = await createActor(['responsavel']);
    await api().post(`/api/patients/${b.patientId}/carelinks`).set(b.nurse.auth).send({ caregiverEmail: family.email, relation: 'responsavel' }).expect(201);
    await api().get(`/api/patients/${b.patientId}/readings`).set(family.auth).expect(200);
    await api().get(`/api/patients/${b.patientId}/access-log`).set(family.auth).expect(403);
    const log = await api().get(`/api/patients/${b.patientId}/access-log`).set(b.nurse.auth).expect(200);
    expect(log.body.items.some((e: { action: string }) => e.action === 'read_readings')).toBe(true);
  });
});

describe('exportacao', () => {
  it('CSV com BOM, cabecalho e celula de formula neutralizada', async () => {
    const b = await setupBand();
    await post(b, frame({ boot_id: 1, timestamp_ms: 50_000, alerts: [fall] })).expect(202);
    const res = await api().get(`/api/patients/${b.patientId}/export?format=csv&type=alerts`).set(b.nurse.auth).expect(200);
    expect(res.headers['content-type']).toContain('text/csv');
    expect(res.text.startsWith('﻿firstSeenAt,')).toBe(true);
    expect(res.text).toContain(`"'=HYPERLINK(""x"")"`);
    expect(await AccessLog.countDocuments({ action: 'export_patient', resultCount: 1 })).toBe(1);
  });

  it('JSON valido, inclusive vazio', async () => {
    const b = await setupBand();
    const empty = await api().get(`/api/patients/${b.patientId}/export?format=json`).set(b.nurse.auth).expect(200);
    expect(JSON.parse(empty.text)).toMatchObject({ type: 'readings', items: [] });
    await post(b, [frame({ boot_id: 1, timestamp_ms: 1_000 }), frame({ boot_id: 1, timestamp_ms: 70_000 })]).expect(202);
    const full = await api().get(`/api/patients/${b.patientId}/export?format=json`).set(b.nurse.auth).expect(200);
    expect(JSON.parse(full.text).items).toHaveLength(2);
  });

  it('csvCell', () => {
    expect(csvCell('-2+3')).toBe("'-2+3");
    expect(csvCell('a,b')).toBe('"a,b"');
    expect(csvCell(null)).toBe('');
  });
});
