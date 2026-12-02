import { Router } from 'express';
import { z } from 'zod';
import { requireAuth, requireRole } from '../../http/authenticate.js';
import { authorizePatient } from '../../http/authorizePatient.js';
import { pagination, queryBool } from '../../shared/validation.js';
import { inviteBody } from '../carelinks/careLink.routes.js';
import { inviteCaregiver, listCareLinks } from '../carelinks/careLink.service.js';
import { Patient } from './patient.model.js';
import { accessView, createPatient, getPatient, listPatients, patientStatus } from './patient.service.js';

const name = z.string().trim().min(2).max(120);
const ntfyTopic = z.string().regex(/^[A-Za-z0-9_-]{1,64}$/, 'Use letras, numeros, _ ou -');

const listQuery = pagination.extend({
  q: z.string().trim().max(100).optional(),
  includeInactive: queryBool.default(false),
});

const patchBody = z
  .object({ name: name.optional(), isActive: z.boolean().optional(), ntfyTopic: ntfyTopic.nullable().optional() })
  .strict()
  .refine((b) => Object.keys(b).length > 0, 'Nada para alterar');

export const patientRouter = Router();
patientRouter.use(requireAuth);

patientRouter.post('/', requireRole('enfermagem', 'admin'), async (req, res) => {
  const body = z.object({ name }).strict().parse(req.body);
  const { patient, access } = await createPatient(req.auth!, body.name);
  res.status(201).json({ ...patient.toJSON(), myAccess: accessView(access) });
});

patientRouter.get('/', async (req, res) => {
  res.json(await listPatients(req.auth!, listQuery.parse(req.query)));
});

patientRouter.get('/:id', authorizePatient(), async (req, res) => {
  const patient = await getPatient(req.patientAccess!.patientId);
  res.json({ ...patient.toJSON(), myAccess: accessView(req.patientAccess!) });
});

patientRouter.patch('/:id', authorizePatient({ ownerOnly: true }), async (req, res) => {
  const body = patchBody.parse(req.body);
  const patient = await Patient.findByIdAndUpdate(req.patientAccess!.patientId, { $set: body }, { new: true });
  res.json({ ...patient!.toJSON(), myAccess: accessView(req.patientAccess!) });
});

patientRouter.get('/:id/status', authorizePatient(), async (req, res) => {
  res.json(await patientStatus(req.patientAccess!.patientId));
});

patientRouter.get('/:id/carelinks', authorizePatient(), async (req, res) => {
  const { includeRevoked } = z.object({ includeRevoked: queryBool.default(false) }).parse(req.query);
  res.json({ items: await listCareLinks(req.patientAccess!, req.auth!, includeRevoked) });
});

patientRouter.post('/:id/carelinks', authorizePatient(), async (req, res) => {
  const link = await inviteCaregiver(req.patientAccess!, req.auth!, inviteBody.parse(req.body));
  res.status(201).json(link);
});
