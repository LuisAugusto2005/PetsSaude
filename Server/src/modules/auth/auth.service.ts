import bcrypt from 'bcryptjs';
import { env } from '../../config/env.js';
import { AppError, badRequest, conflict, isDuplicateKey, unauthorized } from '../../http/errors.js';
import { randomToken } from '../../shared/crypto.js';
import { logger } from '../../shared/logger.js';
import type { Role } from '../../shared/domain.js';
import { User, type UserDoc } from '../users/user.model.js';
import { issueTokens, type ClientMeta, type TokenPair } from './token.service.js';

export const BCRYPT_COST = 10;

// Hash real, com o mesmo custo: comparar contra ele leva o mesmo tempo que uma
// senha errada, e o login nao revela se o e-mail existe.
let dummyHash: Promise<string> | undefined;
const getDummyHash = () => (dummyHash ??= bcrypt.hash(randomToken(16), BCRYPT_COST));

export interface RegisterInput {
  email: string;
  password: string;
  name: string;
  phone?: string | undefined;
  roles: Role[];
}

export type RegisterResult =
  | { pending: false; user: UserDoc; tokens: TokenPair }
  | { pending: true; user: UserDoc };

export async function register(input: RegisterInput, meta: ClientMeta): Promise<RegisterResult> {
  const pending = input.roles.includes('enfermagem');
  let user: UserDoc;
  try {
    user = await User.create({
      email: input.email,
      passwordHash: await bcrypt.hash(input.password, BCRYPT_COST),
      name: input.name,
      phone: input.phone ?? null,
      roles: input.roles,
      status: pending ? 'pending' : 'active',
    });
  } catch (err) {
    if (isDuplicateKey(err)) throw conflict('Ja existe uma conta com este e-mail');
    throw err;
  }
  if (pending) return { pending: true, user };
  return { pending: false, user, tokens: await issueTokens(user._id, meta) };
}

export async function login(
  email: string,
  password: string,
  meta: ClientMeta,
): Promise<{ user: UserDoc; tokens: TokenPair }> {
  const user = await User.findOne({ email }).select('+passwordHash');
  const ok = await bcrypt.compare(password, user?.passwordHash ?? (await getDummyHash()));
  if (!user || !ok) throw unauthorized('E-mail ou senha incorretos');
  if (user.status === 'pending') {
    throw new AppError(403, 'ACCOUNT_PENDING', 'Sua conta aguarda aprovacao da administracao');
  }
  if (user.status === 'disabled') throw new AppError(403, 'ACCOUNT_DISABLED', 'Conta desativada');
  return { user, tokens: await issueTokens(user._id, meta) };
}

const noActiveAdmin = async () => !(await User.exists({ roles: 'admin', status: 'active' }));

/**
 * Login do painel /admin. Enquanto nao existir admin ativo, o e-mail de
 * BOOTSTRAP_ADMIN_EMAIL vira o primeiro admin direto daqui: se nao ha conta, ela
 * nasce com a senha digitada; se ha (criada pelo app), a senha tem de bater.
 * Depois do primeiro admin esse caminho fecha e vale so o login normal.
 */
export async function adminLogin(
  email: string,
  password: string,
  meta: ClientMeta,
): Promise<{ user: UserDoc; tokens: TokenPair; created: boolean }> {
  const bootstrap = env.BOOTSTRAP_ADMIN_EMAIL !== undefined && email === env.BOOTSTRAP_ADMIN_EMAIL;
  const user = await User.findOne({ email }).select('+passwordHash');

  if (!user) {
    await getDummyHash().then((h) => bcrypt.compare(password, h));
    if (!bootstrap || !(await noActiveAdmin())) throw unauthorized('E-mail ou senha incorretos');
    if (password.length < 10) throw badRequest('A senha do admin precisa ter pelo menos 10 caracteres');
    let created: UserDoc;
    try {
      created = await User.create({
        email,
        passwordHash: await bcrypt.hash(password, BCRYPT_COST),
        name: 'Administrador',
        roles: ['admin'],
        status: 'active',
      });
    } catch (err) {
      if (isDuplicateKey(err)) throw unauthorized('E-mail ou senha incorretos');
      throw err;
    }
    logger.warn({ email }, 'Primeiro admin criado pelo painel (BOOTSTRAP_ADMIN_EMAIL)');
    return { user: created, tokens: await issueTokens(created._id, meta), created: true };
  }

  if (!(await bcrypt.compare(password, user.passwordHash))) throw unauthorized('E-mail ou senha incorretos');
  if (!user.roles.includes('admin') && bootstrap && (await noActiveAdmin())) {
    user.roles = ['admin'];
    user.status = 'active';
    await user.save();
    logger.warn({ email }, 'Usuario promovido a admin pelo painel (BOOTSTRAP_ADMIN_EMAIL)');
  }
  if (!user.roles.includes('admin')) throw new AppError(403, 'NOT_ADMIN', 'Esta conta nao e de administrador');
  if (user.status !== 'active') throw new AppError(403, 'ACCOUNT_DISABLED', 'Conta desativada');
  return { user, tokens: await issueTokens(user._id, meta), created: false };
}
