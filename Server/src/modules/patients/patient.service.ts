import type { Types } from 'mongoose';
import { withTransaction } from '../../db/connection.js';
import { isAdmin } from '../../http/authenticate.js';
import { resolvePatientAccess } from '../../http/authorizePatient.js';
import { notFound } from '../../http/errors.js';
import type { AuthContext, PatientAccess } from '../../http/request.js';
import { DEFAULT_PERMISSIONS } from '../../shared/domain.js';
import { escapeRegex, type Page } from '../../shared/validation.js';
import { CareLink } from '../carelinks/careLink.model.js';
import { Assignment } from '../devices/assignment.model.js';
import { Device } from '../devices/device.model.js';
import { Alert } from '../telemetry/alert.model.js';
import { Patient, type PatientDoc } from './patient.model.js';

/** Sem frame ha mais que isso, a pulseira aparece como fora do ar. */
export const ONLINE_WINDOW_MS = 30_000;

export async function createPatient(auth: AuthContext, name: string): Promise<{ patient: PatientDoc; access: PatientAccess }> {
  const createsOwnerLink = auth.roles.includes('enfermagem');
  const patient = await withTransaction(async (session) => {
    const [p] = await Patient.create([{ name, createdBy: auth.userId }], { session });
    if (createsOwnerLink) {
      await CareLink.create(
        [
          {
            patientId: p!._id,
            caregiverId: auth.userId,
            relation: 'enfermagem',
            permissions: DEFAULT_PERMISSIONS.enfermagem,
            isOwner: true,
            createdBy: auth.userId,
          },
        ],
        { session },
      );
    }
    return p!;
  });
  return { patient, access: (await resolvePatientAccess(auth, patient._id))! };
}

export interface ListPatientsQuery {
  q?: string | undefined;
  includeInactive: boolean;
  page: number;
  pageSize: number;
}

export async function listPatients(auth: AuthContext, query: ListPatientsQuery): Promise<Page<unknown>> {
  const filter: Record<string, unknown> = {};
  const links = new Map<string, { relation: string; isOwner: boolean; permissions: unknown }>();
  if (!isAdmin(auth.roles)) {
    const mine = await CareLink.find({ caregiverId: auth.userId, status: 'active' }).lean();
    for (const l of mine) links.set(String(l.patientId), l);
    filter._id = { $in: mine.map((l) => l.patientId) };
  }
  if (!query.includeInactive) filter.isActive = true;
  if (query.q) filter.name = new RegExp(escapeRegex(query.q), 'i');

  const [docs, total] = await Promise.all([
    Patient.find(filter)
      .sort({ name: 1 })
      .skip((query.page - 1) * query.pageSize)
      .limit(query.pageSize),
    Patient.countDocuments(filter),
  ]);
  const items = docs.map((p) => {
    const l = links.get(String(p._id));
    return {
      ...p.toJSON(),
      myAccess: l
        ? { relation: l.relation, isOwner: l.isOwner, permissions: l.permissions }
        : { relation: null, isOwner: false, permissions: null },
    };
  });
  return { items, page: query.page, pageSize: query.pageSize, total };
}

export async function getPatient(id: Types.ObjectId): Promise<PatientDoc> {
  const p = await Patient.findById(id);
  if (!p) throw notFound('Paciente nao encontrado');
  return p;
}

export function accessView(a: PatientAccess) {
  return { relation: a.relation, isOwner: a.isOwner, isAdmin: a.isAdmin, permissions: a.permissions };
}

/** Resumo ao vivo para a tela inicial do app. */
export async function patientStatus(patientId: Types.ObjectId) {
  const [patient, assignment, activeAlerts] = await Promise.all([
    getPatient(patientId),
    Assignment.findOne({ patientId, releasedAt: null }).lean(),
    Alert.find({ patientId, status: 'active' }).sort({ firstSeenAt: -1 }).limit(20),
  ]);
  const device = assignment ? await Device.findById(assignment.deviceId) : null;
  const lastSeen = device?.lastSeenAt?.getTime();
  return {
    patient,
    device: device
      ? {
          id: String(device._id),
          bandNumber: device.bandNumber,
          firmware: device.firmware,
          batteryPct: device.batteryPct,
          rssi: device.rssi,
          lastSeenAt: device.lastSeenAt,
          online: lastSeen !== undefined && Date.now() - lastSeen <= ONLINE_WINDOW_MS,
          assignedAt: assignment!.assignedAt,
          lastSample: device.lastSample
            ? {
                at: device.lastSample.at,
                posture: device.lastSample.postureId,
                movement: device.lastSample.movementClass,
                fallDetected: device.lastSample.fallDetected,
                panicActive: device.lastSample.panicActive,
                alertWorst: device.lastSample.alertWorst,
              }
            : null,
        }
      : null,
    activeAlerts,
  };
}
