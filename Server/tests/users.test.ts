import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { env } from '../src/config/env.js';
import { User } from '../src/modules/users/user.model.js';
import { api, createActor, createUserInDb, PASSWORD } from './helpers.js';

describe('/users/me', () => {
  it('le e altera o proprio perfil', async () => {
    const a = await createActor(['responsavel']);
    const res = await api().patch('/api/users/me').set(a.auth).send({ name: 'Nome Novo' }).expect(200);
    expect(res.body.name).toBe('Nome Novo');
    await api().patch('/api/users/me').set(a.auth).send({}).expect(400);
  });

  it('exporta os proprios dados', async () => {
    const a = await createActor(['responsavel']);
    const res = await api().get('/api/users/me/export').set(a.auth).expect(200);
    expect(res.body.user.email).toBe(a.email);
    expect(res.headers['content-disposition']).toContain('attachment');
  });
});

describe('admin', () => {
  it('so admin lista usuarios; busca nao e regex', async () => {
    const admin = await createActor(['admin']);
    const nurse = await createActor(['enfermagem']);
    await api().get('/api/users').set(nurse.auth).expect(403);
    const res = await api().get('/api/users?q=.*').set(admin.auth).expect(200);
    expect(res.body.items).toHaveLength(0);
    const all = await api().get('/api/users').set(admin.auth).expect(200);
    expect(all.body.total).toBe(2);
    expect(all.body).toMatchObject({ page: 1, pageSize: 20 });
  });

  it('aprova conta pendente', async () => {
    const admin = await createActor(['admin']);
    const pending = await createUserInDb(['enfermagem'], 'pending');
    const res = await api().post(`/api/users/${pending.id}/approve`).set(admin.auth).expect(200);
    expect(res.body.status).toBe('active');
  });

  it('nao desativa a si mesmo nem o ultimo admin', async () => {
    const admin = await createActor(['admin']);
    await api().post(`/api/users/${admin.id}/disable`).set(admin.auth).expect(400);
  });

  it('promove e rebaixa admin, protegendo o ultimo', async () => {
    const admin = await createActor(['admin']);
    const other = await createActor(['responsavel']);
    await api().put(`/api/users/${other.id}/roles`).set(admin.auth).send({ roles: ['admin'] }).expect(200);
    await api().put(`/api/users/${admin.id}/roles`).set(admin.auth).send({ roles: ['enfermagem'] }).expect(400);
    await api().put(`/api/users/${admin.id}/roles`).set(other.auth).send({ roles: ['enfermagem'] }).expect(200);
    // Papel retirado vale na hora, sem esperar o token expirar.
    await api().get('/api/users').set(admin.auth).expect(403);
  });
});

describe('primeiro admin pelo painel', () => {
  const BOOT = 'chefe@hospital.test';
  const login = (email: string, password: string) => api().post('/api/auth/admin-login').send({ email, password });

  beforeEach(() => {
    env.BOOTSTRAP_ADMIN_EMAIL = BOOT;
  });
  afterEach(() => {
    env.BOOTSTRAP_ADMIN_EMAIL = undefined;
  });

  it('cria a conta de admin com a senha digitada, sem papel de familia ou enfermagem', async () => {
    const res = await login(BOOT, 'senha-do-chefe-1').expect(201);
    expect(res.body).toMatchObject({ created: true, user: { email: BOOT, roles: ['admin'], status: 'active' } });
    await api().get('/api/users').set({ Authorization: `Bearer ${res.body.accessToken}` }).expect(200);
    const again = await login(BOOT, 'senha-do-chefe-1').expect(200);
    expect(again.body.created).toBe(false);
    await login(BOOT, 'outra-senha-qualquer').expect(401);
  });

  it('senha curta nao cria a conta', async () => {
    await login(BOOT, 'curta').expect(400);
    expect(await User.countDocuments({ email: BOOT })).toBe(0);
  });

  it('fecha depois que existe admin', async () => {
    await createUserInDb(['admin']);
    await login(BOOT, 'senha-do-chefe-1').expect(401);
    expect(await User.countDocuments({ email: BOOT })).toBe(0);
  });

  it('outro e-mail nao cria nada', async () => {
    await login('intruso@x.com', 'senha-do-intruso-1').expect(401);
    expect(await User.countDocuments()).toBe(0);
  });

  it('conta ja existente com o e-mail do bootstrap vira admin se a senha bater', async () => {
    const u = await createUserInDb(['enfermagem'], 'pending');
    await User.updateOne({ _id: u._id }, { email: BOOT });
    await login(BOOT, 'errada-123456').expect(401);
    const res = await login(BOOT, PASSWORD).expect(200);
    expect(res.body.user).toMatchObject({ roles: ['admin'], status: 'active' });
  });

  it('conta comum nao entra no painel', async () => {
    const family = await createActor(['responsavel']);
    const res = await login(family.email, PASSWORD).expect(403);
    expect(res.body.error.code).toBe('NOT_ADMIN');
  });
});
