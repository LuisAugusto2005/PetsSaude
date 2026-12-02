import { Router, type Request } from 'express';
import { z } from 'zod';
import { requireAuth } from '../../http/authenticate.js';
import { credentialsLimiter, refreshLimiter } from '../../http/rateLimits.js';
import { SELF_SIGNUP_ROLES } from '../../shared/domain.js';
import { email, password, personName, phone } from '../../shared/validation.js';
import { adminLogin, login, register } from './auth.service.js';
import { revokeAllForUser, revokeRefreshToken, rotateRefreshToken } from './token.service.js';

const registerBody = z.object({
  email,
  password,
  name: personName,
  phone: phone.optional(),
  roles: z
    .array(z.enum(SELF_SIGNUP_ROLES))
    .min(1)
    .max(2)
    .refine((r) => new Set(r).size === r.length, 'Papel repetido'),
});
const loginBody = z.object({ email, password: z.string().min(1).max(128) });
const refreshBody = z.object({ refreshToken: z.string().min(1).max(200) });
const logoutBody = z
  .object({ refreshToken: z.string().min(1).max(200).optional(), allDevices: z.boolean().default(false) })
  .refine((b) => b.refreshToken || b.allDevices, 'Informe refreshToken ou allDevices');

const meta = (req: Request) => ({ userAgent: req.get('user-agent'), ip: req.ip });

export const authRouter = Router();

authRouter.post('/register', credentialsLimiter, async (req, res) => {
  const body = registerBody.parse(req.body);
  const result = await register(body, meta(req));
  if (result.pending) {
    res.status(202).json({
      user: result.user,
      message: 'Conta criada. Um administrador precisa aprova-la antes do primeiro acesso.',
    });
    return;
  }
  res.status(201).json({ user: result.user, ...result.tokens });
});

authRouter.post('/login', credentialsLimiter, async (req, res) => {
  const body = loginBody.parse(req.body);
  const { user, tokens } = await login(body.email, body.password, meta(req));
  res.json({ user, ...tokens });
});

authRouter.post('/admin-login', credentialsLimiter, async (req, res) => {
  const body = loginBody.parse(req.body);
  const { user, tokens, created } = await adminLogin(body.email, body.password, meta(req));
  res.status(created ? 201 : 200).json({ user, ...tokens, created });
});

authRouter.post('/refresh', refreshLimiter, async (req, res) => {
  const body = refreshBody.parse(req.body);
  res.json(await rotateRefreshToken(body.refreshToken, meta(req)));
});

authRouter.post('/logout', requireAuth, async (req, res) => {
  const body = logoutBody.parse(req.body);
  const userId = req.auth!.userId;
  if (body.allDevices) await revokeAllForUser(userId);
  else await revokeRefreshToken(body.refreshToken!, userId);
  res.status(204).end();
});
