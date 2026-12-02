import { describe, expect, it } from 'vitest';
import { CareLink } from '../src/modules/carelinks/careLink.model.js';
import { api, createActor, createPatient, createUserInDb } from './helpers.js';

describe('patients', () => {
  it('enfermagem cria e vira dona; familia nao cria', async () => {
    const nurse = await createActor(['enfermagem']);
    const family = await createActor(['responsavel']);
    const res = await api().post('/api/patients').set(nurse.auth).send({ name: 'Dona Lucia' }).expect(201);
    expect(res.body.myAccess).toMatchObject({ isOwner: true, relation: 'enfermagem' });
    expect(await CareLink.countDocuments({ patientId: res.body.id, isOwner: true })).toBe(1);
    await api().post('/api/patients').set(family.auth).send({ name: 'X Y' }).expect(403);
  });

  it('nao aceita userId arbitrario na criacao', async () => {
    const nurse = await createActor(['enfermagem']);
    const other = await createUserInDb(['responsavel']);
    await api().post('/api/patients').set(nurse.auth).send({ name: 'Dona Lucia', userId: other.id }).expect(400);
  });

  it('quem nao tem vinculo recebe 404, nao 403', async () => {
    const nurse = await createActor(['enfermagem']);
    const stranger = await createActor(['enfermagem']);
    const id = await createPatient(nurse);
    const res = await api().get(`/api/patients/${id}`).set(stranger.auth).expect(404);
    expect(res.body.error.code).toBe('NOT_FOUND');
    await api().get(`/api/patients/${id}/status`).set(stranger.auth).expect(404);
  });

  it('lista so os pacientes vinculados; admin ve todos', async () => {
    const a = await createActor(['enfermagem']);
    const b = await createActor(['enfermagem']);
    const admin = await createActor(['admin']);
    await createPatient(a, 'Paciente A');
    await createPatient(b, 'Paciente B');
    const mine = await api().get('/api/patients').set(a.auth).expect(200);
    expect(mine.body.items.map((p: { name: string }) => p.name)).toEqual(['Paciente A']);
    const all = await api().get('/api/patients').set(admin.auth).expect(200);
    expect(all.body.total).toBe(2);
  });

  it('includeInactive=false de fato esconde inativos', async () => {
    const nurse = await createActor(['enfermagem']);
    const id = await createPatient(nurse);
    await api().patch(`/api/patients/${id}`).set(nurse.auth).send({ isActive: false }).expect(200);
    const hidden = await api().get('/api/patients?includeInactive=false').set(nurse.auth).expect(200);
    expect(hidden.body.total).toBe(0);
    const shown = await api().get('/api/patients?includeInactive=true').set(nurse.auth).expect(200);
    expect(shown.body.total).toBe(1);
  });

  it('so o dono edita ou da alta; familia vinculada nao', async () => {
    const nurse = await createActor(['enfermagem']);
    const family = await createActor(['responsavel']);
    const id = await createPatient(nurse);
    await api()
      .post(`/api/patients/${id}/carelinks`)
      .set(nurse.auth)
      .send({ caregiverEmail: family.email, relation: 'responsavel' })
      .expect(201);
    await api().patch(`/api/patients/${id}`).set(family.auth).send({ isActive: false }).expect(403);
    const ok = await api().patch(`/api/patients/${id}`).set(nurse.auth).send({ ntfyTopic: 'vw-lucia-8f3k' }).expect(200);
    expect(ok.body.ntfyTopic).toBe('vw-lucia-8f3k');
    await api().patch(`/api/patients/${id}`).set(nurse.auth).send({ ntfyTopic: 'com espaco' }).expect(400);
  });

  it('status sem pulseira', async () => {
    const nurse = await createActor(['enfermagem']);
    const id = await createPatient(nurse);
    const res = await api().get(`/api/patients/${id}/status`).set(nurse.auth).expect(200);
    expect(res.body).toMatchObject({ device: null, activeAlerts: [] });
    expect(res.body.patient.id).toBe(id);
  });
});

describe('carelinks', () => {
  async function scenario() {
    const nurse = await createActor(['enfermagem']);
    const family = await createActor(['responsavel']);
    const id = await createPatient(nurse);
    await api()
      .post(`/api/patients/${id}/carelinks`)
      .set(nurse.auth)
      .send({ caregiverEmail: family.email, relation: 'responsavel' })
      .expect(201);
    return { nurse, family, id };
  }

  it('convite com falha nao revela se a conta existe', async () => {
    const { nurse, id } = await scenario();
    const pending = await createUserInDb(['enfermagem'], 'pending');
    const familyOnly = await createUserInDb(['responsavel']);
    const results = await Promise.all([
      api().post(`/api/patients/${id}/carelinks`).set(nurse.auth).send({ caregiverEmail: 'ninguem@x.com', relation: 'responsavel' }),
      api().post(`/api/patients/${id}/carelinks`).set(nurse.auth).send({ caregiverEmail: pending.email, relation: 'enfermagem' }),
      api().post(`/api/patients/${id}/carelinks`).set(nurse.auth).send({ caregiverEmail: familyOnly.email, relation: 'enfermagem' }),
    ]);
    for (const r of results) expect(r.status).toBe(422);
    expect(new Set(results.map((r) => JSON.stringify(r.body))).size).toBe(1);
  });

  it('familia convida familia com permissoes padrao, nao enfermagem', async () => {
    const { family, id } = await scenario();
    const cousin = await createUserInDb(['responsavel']);
    const nurse2 = await createUserInDb(['enfermagem']);
    const res = await api()
      .post(`/api/patients/${id}/carelinks`)
      .set(family.auth)
      .send({ caregiverEmail: cousin.email, relation: 'responsavel', permissions: { manageDevice: true } })
      .expect(201);
    expect(res.body.permissions.manageDevice).toBe(false);
    await api()
      .post(`/api/patients/${id}/carelinks`)
      .set(family.auth)
      .send({ caregiverEmail: nurse2.email, relation: 'enfermagem' })
      .expect(403);
  });

  it('um vinculo ativo por pessoa', async () => {
    const { nurse, family, id } = await scenario();
    await api()
      .post(`/api/patients/${id}/carelinks`)
      .set(nurse.auth)
      .send({ caregiverEmail: family.email, relation: 'responsavel' })
      .expect(409);
  });

  it('limite de 5 familiares', async () => {
    const { nurse, id } = await scenario();
    for (let i = 0; i < 4; i++) {
      const u = await createUserInDb(['responsavel']);
      await api().post(`/api/patients/${id}/carelinks`).set(nurse.auth).send({ caregiverEmail: u.email, relation: 'responsavel' }).expect(201);
    }
    const extra = await createUserInDb(['responsavel']);
    await api().post(`/api/patients/${id}/carelinks`).set(nurse.auth).send({ caregiverEmail: extra.email, relation: 'responsavel' }).expect(409);
  });

  it('contatos dos outros cuidadores so para o dono', async () => {
    const { nurse, family, id } = await scenario();
    const asFamily = await api().get(`/api/patients/${id}/carelinks`).set(family.auth).expect(200);
    const nurseEntry = asFamily.body.items.find((l: { isOwner: boolean }) => l.isOwner);
    expect(nurseEntry.caregiver.email).toBeUndefined();
    const asOwner = await api().get(`/api/patients/${id}/carelinks`).set(nurse.auth).expect(200);
    expect(asOwner.body.items.every((l: { caregiver: { email?: string } }) => l.caregiver.email)).toBe(true);
  });

  it('permissoes: so o dono altera, e nao as proprias', async () => {
    const { nurse, family, id } = await scenario();
    const links = await api().get(`/api/patients/${id}/carelinks`).set(nurse.auth).expect(200);
    const familyLink = links.body.items.find((l: { isOwner: boolean }) => !l.isOwner);
    const ownerLink = links.body.items.find((l: { isOwner: boolean }) => l.isOwner);
    await api().patch(`/api/carelinks/${familyLink.id}`).set(family.auth).send({ permissions: { manageDevice: true } }).expect(403);
    const ok = await api().patch(`/api/carelinks/${familyLink.id}`).set(nurse.auth).send({ permissions: { acknowledgeAlerts: true } }).expect(200);
    expect(ok.body.permissions.acknowledgeAlerts).toBe(true);
    await api().patch(`/api/carelinks/${ownerLink.id}`).set(nurse.auth).send({ permissions: { viewHistory: false } }).expect(403);
  });

  it('revogar: dono nunca; o proprio cuidador pode sair', async () => {
    const { nurse, family, id } = await scenario();
    const links = await api().get(`/api/patients/${id}/carelinks`).set(nurse.auth).expect(200);
    const familyLink = links.body.items.find((l: { isOwner: boolean }) => !l.isOwner);
    const ownerLink = links.body.items.find((l: { isOwner: boolean }) => l.isOwner);
    await api().delete(`/api/carelinks/${ownerLink.id}`).set(nurse.auth).expect(400);
    await api().delete(`/api/carelinks/${familyLink.id}`).set(family.auth).expect(204);
    await api().get(`/api/patients/${id}`).set(family.auth).expect(404);
  });

  it('admin cria paciente sem dono e define o dono', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    const created = await api().post('/api/patients').set(admin.auth).send({ name: 'Seu Joaquim' }).expect(201);
    await api()
      .post(`/api/patients/${created.body.id}/carelinks`)
      .set(admin.auth)
      .send({ caregiverEmail: nurse.email, relation: 'enfermagem', makeOwner: true })
      .expect(201);
    const res = await api().get(`/api/patients/${created.body.id}`).set(nurse.auth).expect(200);
    expect(res.body.myAccess.isOwner).toBe(true);
  });
});
