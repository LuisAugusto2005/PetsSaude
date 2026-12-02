import { randomUUID } from 'node:crypto';
import jwt from 'jsonwebtoken';
import { Types } from 'mongoose';
import { env } from '../../config/env.js';
import { unauthorized } from '../../http/errors.js';
import { randomToken, sha256 } from '../../shared/crypto.js';
import { durationMs } from '../../shared/duration.js';
import { User, type UserDoc } from '../users/user.model.js';
import { RefreshToken } from './refreshToken.model.js';

/** Dois refresh simultaneos com o mesmo token (app com varias telas) nao sao roubo. */
export const REFRESH_REUSE_GRACE_MS = 30_000;

export interface TokenPair {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
}

export interface ClientMeta {
  userAgent?: string | undefined;
  ip?: string | undefined;
}

interface AccessPayload {
  sub: string;
  typ: 'access';
}

export function signAccessToken(userId: Types.ObjectId): string {
  const payload: AccessPayload = { sub: String(userId), typ: 'access' };
  return jwt.sign(payload, env.JWT_ACCESS_SECRET, {
    algorithm: 'HS256',
    expiresIn: Math.floor(durationMs(env.ACCESS_TOKEN_TTL) / 1000),
  });
}

export function verifyAccessToken(token: string): Types.ObjectId {
  let payload: unknown;
  try {
    payload = jwt.verify(token, env.JWT_ACCESS_SECRET, { algorithms: ['HS256'] });
  } catch (err) {
    throw unauthorized(err instanceof jwt.TokenExpiredError ? 'Token expirado' : 'Token invalido');
  }
  const p = payload as Partial<AccessPayload>;
  if (p.typ !== 'access' || typeof p.sub !== 'string' || !Types.ObjectId.isValid(p.sub)) {
    throw unauthorized('Token invalido');
  }
  return new Types.ObjectId(p.sub);
}

export async function issueTokens(
  userId: Types.ObjectId,
  meta: ClientMeta,
  family: string = randomUUID(),
): Promise<TokenPair> {
  const refreshToken = randomToken(48);
  await RefreshToken.create({
    tokenHash: sha256(refreshToken),
    userId,
    family,
    expiresAt: new Date(Date.now() + durationMs(env.REFRESH_TOKEN_TTL)),
    userAgent: meta.userAgent?.slice(0, 300) ?? null,
    ip: meta.ip?.slice(0, 64) ?? null,
  });
  return {
    accessToken: signAccessToken(userId),
    refreshToken,
    expiresIn: Math.floor(durationMs(env.ACCESS_TOKEN_TTL) / 1000),
  };
}

export async function rotateRefreshToken(raw: string, meta: ClientMeta): Promise<TokenPair> {
  const tokenHash = sha256(raw);
  const now = new Date();

  // Reivindicacao atomica: so uma requisicao marca o token como usado.
  const claimed = await RefreshToken.findOneAndUpdate(
    { tokenHash, usedAt: null, revokedAt: null, expiresAt: { $gt: now } },
    { $set: { usedAt: now } },
  );
  if (claimed) {
    await assertUserActive(claimed.userId);
    return issueTokens(claimed.userId, meta, claimed.family);
  }

  const existing = await RefreshToken.findOne({ tokenHash });
  if (!existing || existing.revokedAt || existing.expiresAt <= now) throw unauthorized('Sessao expirada');

  if (existing.usedAt && now.getTime() - existing.usedAt.getTime() <= REFRESH_REUSE_GRACE_MS) {
    await assertUserActive(existing.userId);
    return issueTokens(existing.userId, meta, existing.family);
  }

  // Reuso fora da janela: alguem guardou um token antigo. Derruba a sessao inteira.
  await RefreshToken.updateMany({ family: existing.family, revokedAt: null }, { $set: { revokedAt: now } });
  throw unauthorized('Sessao expirada');
}

export async function revokeRefreshToken(raw: string, userId: Types.ObjectId): Promise<void> {
  await RefreshToken.updateOne(
    { tokenHash: sha256(raw), userId, revokedAt: null },
    { $set: { revokedAt: new Date() } },
  );
}

export async function revokeAllForUser(userId: Types.ObjectId): Promise<void> {
  await RefreshToken.updateMany({ userId, revokedAt: null }, { $set: { revokedAt: new Date() } });
}

async function assertUserActive(userId: Types.ObjectId): Promise<UserDoc> {
  const user = await User.findById(userId);
  if (!user || user.status !== 'active') throw unauthorized('Sessao expirada');
  return user;
}
