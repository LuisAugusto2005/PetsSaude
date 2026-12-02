import { Router } from 'express';
import { z } from 'zod';
import { requireAuth } from '../../http/authenticate.js';
import { authorizePatient } from '../../http/authorizePatient.js';
import { exportLimiter } from '../../http/rateLimits.js';
import { ALERT_KEYS, ALERT_STATUSES } from '../../shared/domain.js';
import { isoDate, pagination } from '../../shared/validation.js';
import { AccessLog } from '../audit/accessLog.model.js';
import { logAccess, rangeDetail } from '../audit/audit.service.js';
import { Patient } from '../patients/patient.model.js';
import { Alert } from './alert.model.js';
import { streamExport } from './export.service.js';
import { patientHistory } from './history.service.js';
import { Reading } from './reading.model.js';

const rangeQuery = z.object({ from: isoDate.optional(), to: isoDate.optional() });

function dateFilter(field: string, from?: Date, to?: Date): Record<string, unknown> {
  if (!from && !to) return {};
  return { [field]: { ...(from ? { $gte: from } : {}), ...(to ? { $lte: to } : {}) } };
}

export const patientDataRouter = Router();
patientDataRouter.use(requireAuth);

patientDataRouter.get('/:id/readings', authorizePatient({ require: 'viewHistory' }), async (req, res) => {
  const q = pagination.extend(rangeQuery.shape).parse(req.query);
  const patientId = req.patientAccess!.patientId;
  const filter = { patientId, ...dateFilter('receivedAt', q.from, q.to) };
  const [items, total] = await Promise.all([
    Reading.find(filter).sort({ receivedAt: -1 }).skip((q.page - 1) * q.pageSize).limit(q.pageSize),
    Reading.countDocuments(filter),
  ]);
  await logAccess(req, 'read_readings', patientId, rangeDetail(q.from, q.to), items.length);
  res.json({ items, page: q.page, pageSize: q.pageSize, total });
});

patientDataRouter.get('/:id/alerts', authorizePatient({ require: 'viewHistory' }), async (req, res) => {
  const q = pagination
    .extend(rangeQuery.shape)
    .extend({ status: z.enum(ALERT_STATUSES).optional(), alertKey: z.enum(ALERT_KEYS).optional() })
    .parse(req.query);
  const patientId = req.patientAccess!.patientId;
  const filter = {
    patientId,
    ...dateFilter('firstSeenAt', q.from, q.to),
    ...(q.status ? { status: q.status } : {}),
    ...(q.alertKey ? { alertKey: q.alertKey } : {}),
  };
  const [items, total] = await Promise.all([
    Alert.find(filter)
      .populate('acknowledgedBy', 'name')
      .sort({ firstSeenAt: -1 })
      .skip((q.page - 1) * q.pageSize)
      .limit(q.pageSize),
    Alert.countDocuments(filter),
  ]);
  await logAccess(req, 'read_alerts', patientId, rangeDetail(q.from, q.to), items.length);
  res.json({ items, page: q.page, pageSize: q.pageSize, total });
});

patientDataRouter.get('/:id/history', authorizePatient({ require: 'viewHistory' }), async (req, res) => {
  const q = pagination.parse(req.query);
  const result = await patientHistory(req.patientAccess!.patientId, q.page, q.pageSize);
  await logAccess(req, 'read_history', req.patientAccess!.patientId, null, result.items.length);
  res.json(result);
});

patientDataRouter.get('/:id/access-log', authorizePatient({ ownerOnly: true }), async (req, res) => {
  const q = pagination.parse(req.query);
  const patientId = req.patientAccess!.patientId;
  const [items, total] = await Promise.all([
    AccessLog.find({ patientId })
      .populate('userId', 'name')
      .sort({ at: -1 })
      .skip((q.page - 1) * q.pageSize)
      .limit(q.pageSize),
    AccessLog.countDocuments({ patientId }),
  ]);
  await logAccess(req, 'read_access_log', patientId, null, items.length);
  res.json({ items, page: q.page, pageSize: q.pageSize, total });
});

patientDataRouter.get(
  '/:id/export',
  authorizePatient({ require: 'viewHistory' }),
  exportLimiter,
  async (req, res) => {
    const q = rangeQuery
      .extend({ format: z.enum(['csv', 'json']).default('csv'), type: z.enum(['readings', 'alerts']).default('readings') })
      .parse(req.query);
    const patientId = req.patientAccess!.patientId;
    const patient = await Patient.findById(patientId, { name: 1 }).lean();
    const count = await streamExport(res, patientId, patient!.name, q);
    await logAccess(req, 'export_patient', patientId, `${q.format} ${q.type} ${rangeDetail(q.from, q.to)}`, count);
  },
);
