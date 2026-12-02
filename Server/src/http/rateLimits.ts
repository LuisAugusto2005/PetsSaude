import { ipKeyGenerator, rateLimit, type Options } from 'express-rate-limit';
import { isTest } from '../config/env.js';
import { AppError } from './errors.js';

function limiter(limit: number, windowMs: number, key?: Options['keyGenerator']) {
  return rateLimit({
    windowMs,
    limit,
    standardHeaders: 'draft-8',
    legacyHeaders: false,
    skip: () => isTest,
    ...(key ? { keyGenerator: key } : {}),
    handler: (_req, _res, next) => {
      next(new AppError(429, 'RATE_LIMITED', 'Muitas requisicoes. Tente de novo em instantes.'));
    },
  });
}

const byIp: Options['keyGenerator'] = (req) => ipKeyGenerator(req.ip ?? '');
const byUser: Options['keyGenerator'] = (req) =>
  req.auth ? `u:${String(req.auth.userId)}` : ipKeyGenerator(req.ip ?? '');

export const globalLimiter = limiter(300, 60_000, byIp);
export const credentialsLimiter = limiter(10, 15 * 60_000, byIp);
export const refreshLimiter = limiter(30, 60_000, byIp);
export const exportLimiter = limiter(5, 60_000, byUser);
export const commandLimiter = limiter(10, 60_000, byUser);
export const ingestLimiter = limiter(300, 60_000, (req) =>
  req.device ? `d:${String(req.device._id)}` : ipKeyGenerator(req.ip ?? ''),
);
