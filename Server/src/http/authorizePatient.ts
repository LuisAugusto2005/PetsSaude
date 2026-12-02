import type { RequestHandler } from 'express';
import type { Types } from 'mongoose';
import { CareLink } from '../modules/carelinks/careLink.model.js';
import { Patient } from '../modules/patients/patient.model.js';
import { ALL_PERMISSIONS, type PermissionKey } from '../shared/domain.js';
import { idParams } from '../shared/validation.js';
import { isAdmin } from './authenticate.js';
import { forbidden, notFound } from './errors.js';
import type { AuthContext, PatientAccess } from './request.js';

export async function resolvePatientAccess(
  auth: AuthContext,
  patientId: Types.ObjectId,
): Promise<PatientAccess | null> {
  if (isAdmin(auth.roles)) {
    return { patientId, isAdmin: true, isOwner: false, relation: null, permissions: { ...ALL_PERMISSIONS } };
  }
  const link = await CareLink.findOne({ patientId, caregiverId: auth.userId, status: 'active' }).lean();
  if (!link) return null;
  return {
    patientId,
    isAdmin: false,
    isOwner: link.isOwner,
    relation: link.relation,
    permissions: link.permissions,
  };
}

/**
 * Exige vinculo ativo com o paciente de :id. Sem vinculo responde 404, nunca 403,
 * para nao revelar que o paciente existe.
 */
export function authorizePatient(opts: { require?: PermissionKey; ownerOnly?: boolean } = {}): RequestHandler {
  return async (req, _res, next) => {
    const { id } = idParams.parse(req.params);
    if (!(await Patient.exists({ _id: id }))) throw notFound('Paciente nao encontrado');
    const access = await resolvePatientAccess(req.auth!, id);
    if (!access) throw notFound('Paciente nao encontrado');
    if (opts.ownerOnly && !access.isOwner && !access.isAdmin) {
      throw forbidden('So quem cadastrou o paciente pode fazer isso');
    }
    if (opts.require && !access.permissions[opts.require]) throw forbidden();
    req.patientAccess = access;
    next();
  };
}
