import type { Types } from 'mongoose';
import { withTransaction } from '../../db/connection.js';
import { isAdmin } from '../../http/authenticate.js';
import { resolvePatientAccess } from '../../http/authorizePatient.js';
import type { AppError} from '../../http/errors.js';
import { badRequest, conflict, forbidden, isDuplicateKey, notFound } from '../../http/errors.js';
import type { AuthContext } from '../../http/request.js';
import { randomToken, sha256 } from '../../shared/crypto.js';
import type { DeviceStatus } from '../../shared/domain.js';
import { CareLink } from '../carelinks/careLink.model.js';
import { revokeResponsaveis } from '../carelinks/careLink.service.js';
import { Patient } from '../patients/patient.model.js';
import { Assignment } from './assignment.model.js';
import { Device, type DeviceDoc } from './device.model.js';

export const INGEST_TOKEN_PREFIX = 'vwd_';

export interface DeviceInput {
  bandNumber?: number | undefined;
  deviceId?: string | null | undefined;
  deviceName?: string | null | undefined;
  firmware?: string | null | undefined;
  linkMode?: string | undefined;
  notes?: string | null | undefined;
  status?: DeviceStatus | undefined;
}

export async function createDevice(input: DeviceInput): Promise<DeviceDoc> {
  try {
    return await Device.create(input);
  } catch (err) {
    if (isDuplicateKey(err)) throw conflict('Ja existe pulseira com esse numero ou identificador');
    throw err;
  }
}

export async function updateDevice(id: Types.ObjectId, input: DeviceInput): Promise<DeviceDoc> {
  const device = await Device.findById(id);
  if (!device) throw notFound('Pulseira nao encontrada');
  if (input.status && input.status !== 'available' && device.status === 'assigned') {
    throw conflict('Libere a pulseira antes de mudar o status');
  }
  device.set(input);
  try {
    await device.save();
  } catch (err) {
    if (isDuplicateKey(err)) throw conflict('Ja existe pulseira com esse numero ou identificador');
    throw err;
  }
  return device;
}

async function openAssignmentsByDevice(deviceIds: Types.ObjectId[]) {
  const open = await Assignment.find({ deviceId: { $in: deviceIds }, releasedAt: null })
    .populate<{ patientId: { _id: Types.ObjectId; name: string } }>('patientId', 'name')
    .lean();
  return new Map(open.map((a) => [String(a.deviceId), a]));
}

/**
 * Admin ve a frota. Enfermagem ve as pulseiras livres (para atribuir) e as que estao
 * com pacientes dela. Familia ve so as dos seus pacientes.
 */
export async function listDevices(auth: AuthContext, status?: DeviceStatus) {
  let filter: Record<string, unknown> = {};
  if (!isAdmin(auth.roles)) {
    const links = await CareLink.find({ caregiverId: auth.userId, status: 'active' }, { patientId: 1 }).lean();
    const mine = await Assignment.find(
      { patientId: { $in: links.map((l) => l.patientId) }, releasedAt: null },
      { deviceId: 1 },
    ).lean();
    const or: Record<string, unknown>[] = [{ _id: { $in: mine.map((a) => a.deviceId) } }];
    if (auth.roles.includes('enfermagem')) or.push({ status: 'available' });
    filter = { $or: or };
  }
  if (status) filter = { $and: [filter, { status }] };
  const devices = await Device.find(filter).sort({ bandNumber: 1 });
  const open = await openAssignmentsByDevice(devices.map((d) => d._id));
  return devices.map((d) => {
    const a = open.get(String(d._id));
    return {
      ...d.toJSON(),
      currentPatient: a ? { id: String(a.patientId._id), name: a.patientId.name } : null,
    };
  });
}

/** Admin, ou quem tem vinculo com o paciente do emprestimo ABERTO. */
export async function getVisibleDevice(id: Types.ObjectId, auth: AuthContext): Promise<DeviceDoc> {
  const device = await Device.findById(id);
  if (!device) throw notFound('Pulseira nao encontrada');
  if (isAdmin(auth.roles)) return device;
  const open = await Assignment.findOne({ deviceId: id, releasedAt: null }).lean();
  if (open && (await resolvePatientAccess(auth, open.patientId))) return device;
  throw notFound('Pulseira nao encontrada');
}

export async function listAssignments(id: Types.ObjectId, auth: AuthContext) {
  await getVisibleDevice(id, auth);
  const filter: Record<string, unknown> = { deviceId: id };
  if (!isAdmin(auth.roles)) {
    const links = await CareLink.find({ caregiverId: auth.userId, status: 'active' }, { patientId: 1 }).lean();
    filter.patientId = { $in: links.map((l) => l.patientId) };
  }
  const items = await Assignment.find(filter)
    .populate<{ patientId: { _id: Types.ObjectId; name: string } }>('patientId', 'name')
    .sort({ assignedAt: -1 })
    .lean();
  return items.map((a) => ({
    id: String(a._id),
    patient: { id: String(a.patientId._id), name: a.patientId.name },
    assignedAt: a.assignedAt,
    releasedAt: a.releasedAt,
    inUse: a.releasedAt === null,
    notes: a.notes,
  }));
}

async function assertManages(auth: AuthContext, patientId: Types.ObjectId, notLinked: () => AppError) {
  const access = await resolvePatientAccess(auth, patientId);
  if (!access) throw notLinked();
  if (!access.permissions.manageDevice) throw forbidden('Sem permissao para gerenciar a pulseira deste paciente');
}

export async function assignDevice(
  deviceId: Types.ObjectId,
  patientId: Types.ObjectId,
  auth: AuthContext,
  notes?: string,
) {
  const [device, patient] = await Promise.all([Device.findById(deviceId), Patient.findById(patientId)]);
  if (!patient) throw notFound('Paciente nao encontrado');
  await assertManages(auth, patientId, () => notFound('Paciente nao encontrado'));
  if (!device) throw notFound('Pulseira nao encontrada');
  if (!patient.isActive) throw badRequest('Paciente inativo');
  if (device.status === 'retired' || device.status === 'maintenance') {
    throw conflict('Pulseira fora de operacao');
  }

  const current = await Assignment.findOne({ deviceId, releasedAt: null });
  if (current?.patientId.equals(patientId)) return current;
  if (current) {
    // Tirar a pulseira de outro paciente exige gerenciar aquele paciente tambem.
    await assertManages(auth, current.patientId, () =>
      conflict('Pulseira em uso por outro paciente. Peca para liberarem antes.'),
    );
  }

  const now = new Date();
  return withTransaction(async (session) => {
    const previousOfPatient = await Assignment.findOne({ patientId, releasedAt: null }, null, { session });
    await Assignment.updateMany(
      { $or: [{ deviceId }, { patientId }], releasedAt: null },
      { $set: { releasedAt: now, releasedBy: auth.userId } },
      { session },
    );
    if (previousOfPatient && !previousOfPatient.deviceId.equals(deviceId)) {
      await Device.updateOne({ _id: previousOfPatient.deviceId }, { $set: { status: 'available' } }, { session });
    }
    const [created] = await Assignment.create(
      [{ deviceId, patientId, assignedAt: now, assignedBy: auth.userId, notes: notes ?? null }],
      { session },
    );
    await Device.updateOne({ _id: deviceId }, { $set: { status: 'assigned' } }, { session });
    return created!;
  });
}

export async function releaseDevice(
  deviceId: Types.ObjectId,
  auth: AuthContext,
  opts: { notes?: string | undefined; revokeResponsaveis: boolean },
) {
  const current = await Assignment.findOne({ deviceId, releasedAt: null });
  if (!current) {
    if (!(await Device.exists({ _id: deviceId }))) throw notFound('Pulseira nao encontrada');
    if (!isAdmin(auth.roles)) throw notFound('Pulseira nao encontrada');
    throw conflict('Pulseira nao esta atribuida');
  }
  await assertManages(auth, current.patientId, () => notFound('Pulseira nao encontrada'));
  if (opts.revokeResponsaveis && !auth.roles.some((r) => r === 'enfermagem' || r === 'admin')) {
    throw forbidden('So enfermagem ou admin encerram o acesso da familia');
  }

  await withTransaction(async (session) => {
    current.releasedAt = new Date();
    current.releasedBy = auth.userId;
    if (opts.notes) current.notes = opts.notes;
    await current.save({ session });
    await Device.updateOne({ _id: deviceId }, { $set: { status: 'available' } }, { session });
  });
  const revoked = opts.revokeResponsaveis ? await revokeResponsaveis(current.patientId, auth) : null;
  return { ...current.toJSON(), revokedResponsaveis: revoked };
}

export async function issueIngestToken(id: Types.ObjectId) {
  const token = INGEST_TOKEN_PREFIX + randomToken(32);
  const device = await Device.findByIdAndUpdate(
    id,
    {
      // Token novo costuma vir com reflash ou reset de fabrica: o contador de ligadas
      // pode ter voltado ao zero, entao o servidor esquece a ligada atual.
      $set: {
        ingestTokenHash: sha256(token),
        ingestTokenCreatedAt: new Date(),
        currentBootKey: null,
        currentBootId: null,
        currentBootAt: null,
        'desired.ack': null,
      },
    },
    { new: true },
  );
  if (!device) throw notFound('Pulseira nao encontrada');
  return {
    bandNumber: device.bandNumber,
    ingestToken: token,
    createdAt: device.ingestTokenCreatedAt,
    warning: 'Guarde este token agora: ele nao sera mostrado de novo. Emitir outro invalida este.',
  };
}

export async function revokeIngestToken(id: Types.ObjectId) {
  const device = await Device.findByIdAndUpdate(
    id,
    { $set: { ingestTokenHash: null, ingestTokenCreatedAt: null } },
    { new: true },
  );
  if (!device) throw notFound('Pulseira nao encontrada');
  return { bandNumber: device.bandNumber, ingestToken: null };
}

/** Quem pode mandar comando ou mudar config: admin, ou manageDevice no paciente atual. */
export async function assertCanControl(deviceId: Types.ObjectId, auth: AuthContext): Promise<DeviceDoc> {
  const device = await Device.findById(deviceId);
  if (!device) throw notFound('Pulseira nao encontrada');
  if (isAdmin(auth.roles)) return device;
  const open = await Assignment.findOne({ deviceId, releasedAt: null }).lean();
  if (!open) throw notFound('Pulseira nao encontrada');
  await assertManages(auth, open.patientId, () => notFound('Pulseira nao encontrada'));
  return device;
}
