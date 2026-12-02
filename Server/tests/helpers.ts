import bcrypt from 'bcryptjs';
import supertest from 'supertest';
import { createApp } from '../src/http/app.js';
import { User } from '../src/modules/users/user.model.js';
import type { Role, UserStatus } from '../src/shared/domain.js';

export const app = createApp();
export const api = () => supertest(app);

export const PASSWORD = 'senha-de-teste-123';
let passwordHash: string | undefined;

export interface Actor {
  id: string;
  email: string;
  token: string;
  refreshToken: string;
  auth: { Authorization: string };
}

let counter = 0;

/** Cria o usuario direto no banco e faz login pela API. */
export async function createActor(roles: Role[], name = 'Pessoa Teste'): Promise<Actor> {
  passwordHash ??= await bcrypt.hash(PASSWORD, 4);
  const email = `u${++counter}-${roles.join('-')}@teste.com`;
  const user = await User.create({ email, passwordHash, name, roles, status: 'active' });
  const res = await api().post('/api/auth/login').send({ email, password: PASSWORD }).expect(200);
  return {
    id: String(user._id),
    email,
    token: res.body.accessToken,
    refreshToken: res.body.refreshToken,
    auth: { Authorization: `Bearer ${res.body.accessToken}` },
  };
}

export async function createUserInDb(roles: Role[], status: UserStatus = 'active') {
  passwordHash ??= await bcrypt.hash(PASSWORD, 4);
  return User.create({ email: `db${++counter}@teste.com`, passwordHash, name: 'Pessoa Banco', roles, status });
}

/** Cria um paciente pela API, como enfermagem (vira dona do vinculo). */
export async function createPatient(owner: Actor, name = 'Dona Lucia'): Promise<string> {
  const res = await api().post('/api/patients').set(owner.auth).send({ name }).expect(201);
  return res.body.id as string;
}
