import { Router } from 'express';
import { z } from 'zod';
import { requireAuth, requireRole } from '../../http/authenticate.js';
import { notFound } from '../../http/errors.js';
import { exportLimiter } from '../../http/rateLimits.js';
import { ROLES, USER_STATUSES } from '../../shared/domain.js';
import { idParams, pagination, personName, phone } from '../../shared/validation.js';
import { AccessLog } from '../audit/accessLog.model.js';
import { logAccess } from '../audit/audit.service.js';
import { CareLink } from '../carelinks/careLink.model.js';
import { User } from './user.model.js';
import { approveUser, disableUser, listUsers, setRoles } from './user.service.js';

const patchMeBody = z
  .object({ name: personName.optional(), phone: phone.nullable().optional() })
  .refine((b) => b.name !== undefined || b.phone !== undefined, 'Nada para alterar');

const listQuery = pagination.extend({
  status: z.enum(USER_STATUSES).optional(),
  role: z.enum(ROLES).optional(),
  q: z.string().trim().max(100).optional(),
});

const rolesBody = z.object({
  roles: z
    .array(z.enum(ROLES))
    .min(1)
    .refine((r) => new Set(r).size === r.length, 'Papel repetido'),
});

export const userRouter = Router();
userRouter.use(requireAuth);

userRouter.get('/me', async (req, res) => {
  const user = await User.findById(req.auth!.userId);
  if (!user) throw notFound();
  res.json(user);
});

userRouter.patch('/me', async (req, res) => {
  const body = patchMeBody.parse(req.body);
  const user = await User.findByIdAndUpdate(req.auth!.userId, { $set: body }, { new: true, runValidators: true });
  if (!user) throw notFound();
  res.json(user);
});

userRouter.get('/me/export', exportLimiter, async (req, res) => {
  const userId = req.auth!.userId;
  const [user, links, accesses] = await Promise.all([
    User.findById(userId),
    CareLink.find({ caregiverId: userId }).populate('patientId', 'name').lean(),
    AccessLog.find({ userId }).sort({ at: -1 }).limit(500).lean(),
  ]);
  await logAccess(req, 'export_self', null, null, accesses.length);
  res.setHeader('Content-Disposition', 'attachment; filename="vitalwatch-meus-dados.json"');
  res.setHeader('Cache-Control', 'no-store');
  res.json({
    generatedAt: new Date().toISOString(),
    user,
    careLinks: links.map((l) => ({
      patient: l.patientId,
      relation: l.relation,
      status: l.status,
      isOwner: l.isOwner,
      permissions: l.permissions,
      createdAt: l.createdAt,
      revokedAt: l.revokedAt,
    })),
    myAccesses: accesses.map((a) => ({
      action: a.action,
      patientId: a.patientId,
      detail: a.detail,
      at: a.at,
    })),
  });
});

userRouter.get('/', requireRole('admin'), async (req, res) => {
  res.json(await listUsers(listQuery.parse(req.query)));
});

userRouter.post('/:id/approve', requireRole('admin'), async (req, res) => {
  res.json(await approveUser(idParams.parse(req.params).id));
});

userRouter.post('/:id/disable', requireRole('admin'), async (req, res) => {
  res.json(await disableUser(idParams.parse(req.params).id, req.auth!.userId));
});

userRouter.put('/:id/roles', requireRole('admin'), async (req, res) => {
  const { id } = idParams.parse(req.params);
  res.json(await setRoles(id, rolesBody.parse(req.body).roles, req.auth!.userId));
});
