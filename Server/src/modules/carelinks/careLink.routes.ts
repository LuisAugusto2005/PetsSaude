import { Router } from 'express';
import { z } from 'zod';
import { requireAuth } from '../../http/authenticate.js';
import { RELATIONS } from '../../shared/domain.js';
import { email, idParams } from '../../shared/validation.js';
import { revokeCareLink, updatePermissions } from './careLink.service.js';

export const permissionsPatch = z
  .object({
    viewHistory: z.boolean(),
    receiveAlerts: z.boolean(),
    manageDevice: z.boolean(),
    acknowledgeAlerts: z.boolean(),
  })
  .partial()
  .strict();

export const inviteBody = z.object({
  caregiverEmail: email,
  relation: z.enum(RELATIONS),
  permissions: permissionsPatch.optional(),
  makeOwner: z.boolean().optional(),
});

export const careLinkRouter = Router();
careLinkRouter.use(requireAuth);

careLinkRouter.patch('/:id', async (req, res) => {
  const { id } = idParams.parse(req.params);
  const body = z.object({ permissions: permissionsPatch }).parse(req.body);
  res.json(await updatePermissions(id, req.auth!, body.permissions));
});

careLinkRouter.delete('/:id', async (req, res) => {
  await revokeCareLink(idParams.parse(req.params).id, req.auth!);
  res.status(204).end();
});
