import type { RequestHandler } from 'express';
import type { Types } from 'mongoose';
import { verifyAccessToken } from '../modules/auth/token.service.js';
import { User } from '../modules/users/user.model.js';
import type { Role } from '../shared/domain.js';
import { forbidden, unauthorized } from './errors.js';

interface CachedAccount {
  roles: Role[];
  active: boolean;
  until: number;
}

// O JWT so carrega o id. Status e papeis vem do banco, com cache curto, para que
// desativar uma conta ou tirar um papel valha em segundos e nao em 15 minutos.
const CACHE_MS = 30_000;
const accounts = new Map<string, CachedAccount>();

export function forgetAccount(userId: Types.ObjectId | string): void {
  accounts.delete(String(userId));
}

async function loadAccount(userId: Types.ObjectId): Promise<CachedAccount> {
  const key = String(userId);
  const hit = accounts.get(key);
  if (hit && hit.until > Date.now()) return hit;
  const user = await User.findById(userId, { roles: 1, status: 1 }).lean();
  const account: CachedAccount = {
    roles: (user?.roles ?? []),
    active: user?.status === 'active',
    until: Date.now() + CACHE_MS,
  };
  accounts.set(key, account);
  return account;
}

export function bearerToken(header: string | undefined): string | null {
  if (!header?.startsWith('Bearer ')) return null;
  const token = header.slice(7).trim();
  return token || null;
}

export const requireAuth: RequestHandler = async (req, _res, next) => {
  const token = bearerToken(req.headers.authorization);
  if (!token) throw unauthorized();
  const userId = verifyAccessToken(token);
  const account = await loadAccount(userId);
  if (!account.active) throw unauthorized('Conta inativa');
  req.auth = { userId, roles: account.roles };
  next();
};

export function requireRole(...roles: Role[]): RequestHandler {
  return (req, _res, next) => {
    if (!req.auth?.roles.some((r) => roles.includes(r))) throw forbidden();
    next();
  };
}

export const isAdmin = (roles: Role[] | undefined) => roles?.includes('admin') ?? false;
