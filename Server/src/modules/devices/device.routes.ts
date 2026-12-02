import { Router } from 'express';
import { z } from 'zod';
import { requireAuth, requireRole } from '../../http/authenticate.js';
import { commandLimiter } from '../../http/rateLimits.js';
import { COMMANDS, DEVICE_STATUSES, LINK_MODES } from '../../shared/domain.js';
import { idParams, objectId } from '../../shared/validation.js';
import { enqueueCommand, listCommands, updateDesiredConfig } from '../commands/command.service.js';
import {
  assignDevice,
  createDevice,
  getVisibleDevice,
  issueIngestToken,
  listAssignments,
  listDevices,
  releaseDevice,
  revokeIngestToken,
  updateDevice,
} from './device.service.js';

const fields = {
  deviceId: z.string().trim().min(1).max(64).nullable().optional(),
  deviceName: z.string().trim().max(64).nullable().optional(),
  firmware: z.string().trim().max(64).nullable().optional(),
  linkMode: z.enum(LINK_MODES).optional(),
  notes: z.string().trim().max(1000).nullable().optional(),
};
const createBody = z.object({ bandNumber: z.number().int().min(1).max(9999), ...fields }).strict();
const patchBody = z
  .object({ ...fields, status: z.enum(['available', 'maintenance', 'retired']).optional() })
  .strict()
  .refine((b) => Object.keys(b).length > 0, 'Nada para alterar');
const notes = z.string().trim().max(500).optional();

export const deviceRouter = Router();
deviceRouter.use(requireAuth);

deviceRouter.get('/', async (req, res) => {
  const { status } = z.object({ status: z.enum(DEVICE_STATUSES).optional() }).parse(req.query);
  res.json({ items: await listDevices(req.auth!, status) });
});

deviceRouter.post('/', requireRole('admin'), async (req, res) => {
  res.status(201).json(await createDevice(createBody.parse(req.body)));
});

deviceRouter.get('/:id', async (req, res) => {
  res.json(await getVisibleDevice(idParams.parse(req.params).id, req.auth!));
});

deviceRouter.patch('/:id', requireRole('admin'), async (req, res) => {
  res.json(await updateDevice(idParams.parse(req.params).id, patchBody.parse(req.body)));
});

deviceRouter.get('/:id/assignments', async (req, res) => {
  res.json({ items: await listAssignments(idParams.parse(req.params).id, req.auth!) });
});

deviceRouter.post('/:id/assign', async (req, res) => {
  const { id } = idParams.parse(req.params);
  const body = z.object({ patientId: objectId, notes }).strict().parse(req.body);
  res.status(201).json(await assignDevice(id, body.patientId, req.auth!, body.notes));
});

deviceRouter.post('/:id/release', async (req, res) => {
  const { id } = idParams.parse(req.params);
  const body = z
    .object({ notes, revokeResponsaveis: z.boolean().default(false) })
    .strict()
    .parse(req.body ?? {});
  res.json(await releaseDevice(id, req.auth!, body));
});

deviceRouter.post('/:id/ingest-token', requireRole('admin'), async (req, res) => {
  res.status(201).json(await issueIngestToken(idParams.parse(req.params).id));
});

deviceRouter.delete('/:id/ingest-token', requireRole('admin'), async (req, res) => {
  res.json(await revokeIngestToken(idParams.parse(req.params).id));
});

deviceRouter.post('/:id/commands', commandLimiter, async (req, res) => {
  const { id } = idParams.parse(req.params);
  const body = z
    .object({
      cmd: z.enum(Object.keys(COMMANDS) as [keyof typeof COMMANDS, ...(keyof typeof COMMANDS)[]]),
      arg: z.number().int().min(1).max(4).optional(),
    })
    .strict()
    .parse(req.body);
  res.status(202).json(await enqueueCommand(id, req.auth!, body.cmd, body.arg ?? null));
});

deviceRouter.get('/:id/commands', async (req, res) => {
  res.json({ items: await listCommands(idParams.parse(req.params).id, req.auth!) });
});

deviceRouter.patch('/:id/desired-config', commandLimiter, async (req, res) => {
  const { id } = idParams.parse(req.params);
  const body = z
    .object({
      fallSensitivity: z.number().int().min(1).max(5).nullable().optional(),
      tremorSensitivity: z.number().int().min(1).max(5).nullable().optional(),
      sampleIntervalMs: z.number().int().min(500).max(60_000).nullable().optional(),
    })
    .strict()
    .refine((b) => Object.keys(b).length > 0, 'Nada para alterar')
    .parse(req.body);
  res.json(await updateDesiredConfig(id, req.auth!, body));
});
