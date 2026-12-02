import { describe, expect, it } from 'vitest';
import { RefreshToken } from '../src/modules/auth/refreshToken.model.js';
import { User } from '../src/modules/users/user.model.js';
import { api, createActor, createUserInDb, PASSWORD } from './helpers.js';

const signup = (over: Record<string, unknown> = {}) => ({
  email: 'nova@teste.com',
  password: 'uma-senha-boa-1',
  name: 'Nova Pessoa',
  roles: ['responsavel'],
  ...over,
});

describe('register', () => {
  it('responsavel entra na hora, com tokens', async () => {
    const res = await api().post('/api/auth/register').send(signup()).expect(201);
    expect(res.body.user.status).toBe('active');
    expect(res.body.accessToken).toBeTypeOf('string');
    expect(res.body.refreshToken).toBeTypeOf('string');
    expect(res.body.user.passwordHash).toBeUndefined();
  });

  it('enfermagem fica pendente, sem tokens', async () => {
    const res = await api()
      .post('/api/auth/register')
      .send(signup({ roles: ['enfermagem'] }))
      .expect(202);
    expect(res.body.user.status).toBe('pending');
    expect(res.body.accessToken).toBeUndefined();
  });

  it('nao aceita admin nem papel desconhecido', async () => {
    await api().post('/api/auth/register').send(signup({ roles: ['admin'] })).expect(400);
    await api().post('/api/auth/register').send(signup({ roles: ['medico'] })).expect(400);
  });

  it('normaliza telefone e recusa e-mail repetido', async () => {
    const res = await api()
      .post('/api/auth/register')
      .send(signup({ phone: '(85) 99999-1234' }))
      .expect(201);
    expect(res.body.user.phone).toBe('+5585999991234');
    const dup = await api().post('/api/auth/register').send(signup({ email: 'NOVA@teste.com' })).expect(409);
    expect(dup.body.error.code).toBe('CONFLICT');
  });
});

describe('login', () => {
  it('mesma resposta para senha errada e e-mail inexistente', async () => {
    const a = await createActor(['responsavel']);
    const wrong = await api().post('/api/auth/login').send({ email: a.email, password: 'errada-123456' });
    const missing = await api().post('/api/auth/login').send({ email: 'nao@existe.com', password: 'x' });
    expect(wrong.status).toBe(401);
    expect(missing.status).toBe(401);
    expect(wrong.body).toEqual(missing.body);
  });

  it('nao revela por tempo se o e-mail existe', async () => {
    const user = await createUserInDb(['responsavel']);
    // Hash com o custo de producao, para a comparacao valer.
    const bcrypt = (await import('bcryptjs')).default;
    const { BCRYPT_COST } = await import('../src/modules/auth/auth.service.js');
    user.passwordHash = await bcrypt.hash(PASSWORD, BCRYPT_COST);
    await user.save();
    await api().post('/api/auth/login').send({ email: 'aquece@x.com', password: 'x' });

    const time = async (email: string) => {
      const t = performance.now();
      await api().post('/api/auth/login').send({ email, password: 'senha-errada-1' });
      return performance.now() - t;
    };
    const existing = await time(user.email);
    const missing = await time('ninguem@teste.com');
    expect(missing).toBeGreaterThan(existing * 0.5);
  });

  it('conta pendente e desativada recebem codigos proprios', async () => {
    const pending = await createUserInDb(['enfermagem'], 'pending');
    const disabled = await createUserInDb(['responsavel'], 'disabled');
    const p = await api().post('/api/auth/login').send({ email: pending.email, password: PASSWORD }).expect(403);
    expect(p.body.error.code).toBe('ACCOUNT_PENDING');
    const d = await api().post('/api/auth/login').send({ email: disabled.email, password: PASSWORD }).expect(403);
    expect(d.body.error.code).toBe('ACCOUNT_DISABLED');
  });
});

describe('refresh', () => {
  it('rotaciona: o token novo funciona', async () => {
    const a = await createActor(['responsavel']);
    const res = await api().post('/api/auth/refresh').send({ refreshToken: a.refreshToken }).expect(200);
    expect(res.body.refreshToken).not.toBe(a.refreshToken);
    await api().post('/api/auth/refresh').send({ refreshToken: res.body.refreshToken }).expect(200);
  });

  it('dois refresh simultaneos com o mesmo token nao derrubam a sessao', async () => {
    const a = await createActor(['responsavel']);
    const [r1, r2] = await Promise.all([
      api().post('/api/auth/refresh').send({ refreshToken: a.refreshToken }),
      api().post('/api/auth/refresh').send({ refreshToken: a.refreshToken }),
    ]);
    expect(r1.status).toBe(200);
    expect(r2.status).toBe(200);
    await api().post('/api/auth/refresh').send({ refreshToken: r1.body.refreshToken }).expect(200);
    await api().post('/api/auth/refresh').send({ refreshToken: r2.body.refreshToken }).expect(200);
  });

  it('reuso depois da janela revoga a familia inteira', async () => {
    const a = await createActor(['responsavel']);
    const res = await api().post('/api/auth/refresh').send({ refreshToken: a.refreshToken }).expect(200);
    await RefreshToken.updateMany({ usedAt: { $ne: null } }, { $set: { usedAt: new Date(Date.now() - 60_000) } });
    await api().post('/api/auth/refresh').send({ refreshToken: a.refreshToken }).expect(401);
    await api().post('/api/auth/refresh').send({ refreshToken: res.body.refreshToken }).expect(401);
  });

  it('access token nao serve como refresh e vice-versa', async () => {
    const a = await createActor(['responsavel']);
    await api().post('/api/auth/refresh').send({ refreshToken: a.token }).expect(401);
    await api().get('/api/users/me').set({ Authorization: `Bearer ${a.refreshToken}` }).expect(401);
  });

  it('logout revoga o token', async () => {
    const a = await createActor(['responsavel']);
    await api().post('/api/auth/logout').set(a.auth).send({ refreshToken: a.refreshToken }).expect(204);
    await api().post('/api/auth/refresh').send({ refreshToken: a.refreshToken }).expect(401);
  });
});

describe('conta desativada', () => {
  it('perde o acesso na hora, sem esperar o access token expirar', async () => {
    const admin = await createActor(['admin']);
    const victim = await createActor(['responsavel']);
    await api().get('/api/users/me').set(victim.auth).expect(200);
    await api().post(`/api/users/${victim.id}/disable`).set(admin.auth).expect(200);
    await api().get('/api/users/me').set(victim.auth).expect(401);
    await api().post('/api/auth/refresh').send({ refreshToken: victim.refreshToken }).expect(401);
  });
});

describe('http', () => {
  it('health, JSON invalido e rota inexistente usam o envelope de erro', async () => {
    await api().get('/health').expect(200);
    const bad = await api()
      .post('/api/auth/login')
      .set('Content-Type', 'application/json')
      .send('{nao e json')
      .expect(400);
    expect(bad.body.error.code).toBe('BAD_REQUEST');
    const missing = await api().get('/api/nada').expect(404);
    expect(missing.body.error.code).toBe('NOT_FOUND');
  });

  it('CORS so libera a origem configurada', async () => {
    const ok = await api().get('/health').set('Origin', 'https://painel.exemplo.com');
    expect(ok.headers['access-control-allow-origin']).toBe('https://painel.exemplo.com');
    const other = await api().get('/health').set('Origin', 'https://malicioso.com');
    expect(other.headers['access-control-allow-origin']).toBeUndefined();
  });

  it('nao existe usuario com a senha em texto', async () => {
    await createActor(['responsavel']);
    const u = await User.findOne().select('+passwordHash').lean();
    expect(u?.passwordHash).toMatch(/^\$2[aby]\$/);
  });
});
