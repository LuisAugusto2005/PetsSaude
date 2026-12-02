import { describe, expect, it } from 'vitest';
import { ensureBootstrapAdmin } from '../src/db/bootstrapAdmin.js';
import { User } from '../src/modules/users/user.model.js';
import { api, createActor, createUserInDb } from './helpers.js';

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

describe('bootstrap admin', () => {
  it('transforma a conta configurada em admin puro quando nao ha admin', async () => {
    const u = await createUserInDb(['responsavel']);
    await ensureBootstrapAdmin(u.email);
    expect((await User.findById(u.id))?.roles).toEqual(['admin']);
  });

  it('promove e ativa uma conta de enfermagem ainda pendente', async () => {
    const u = await createUserInDb(['enfermagem'], 'pending');
    await ensureBootstrapAdmin(u.email);
    const after = await User.findById(u.id);
    expect(after?.roles).toEqual(['admin']);
    expect(after?.status).toBe('active');
  });

  it('nao faz nada quando ja existe admin', async () => {
    await createUserInDb(['admin']);
    const u = await createUserInDb(['responsavel']);
    await ensureBootstrapAdmin(u.email);
    expect((await User.findById(u.id))?.roles).not.toContain('admin');
  });
});
