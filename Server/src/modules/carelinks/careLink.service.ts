import type { Types } from 'mongoose';
import { AppError, badRequest, conflict, forbidden, isDuplicateKey, notFound } from '../../http/errors.js';
import type { AuthContext, PatientAccess } from '../../http/request.js';
import { isAdmin } from '../../http/authenticate.js';
import { resolvePatientAccess } from '../../http/authorizePatient.js';
import {
  DEFAULT_PERMISSIONS,
  MAX_RESPONSAVEIS_PER_PATIENT,
  type Permissions,
  type Relation,
} from '../../shared/domain.js';
import { User } from '../users/user.model.js';
import { CareLink, type CareLinkDoc } from './careLink.model.js';

export interface InviteInput {
  caregiverEmail: string;
  relation: Relation;
  permissions?: Partial<Permissions> | undefined;
  makeOwner?: boolean | undefined;
}

// Mesma resposta para "nao existe", "inativa" e "sem esse papel": o formulario de
// convite nao pode servir para descobrir quem tem conta.
const inviteFailed = () =>
  new AppError(
    422,
    'INVITE_FAILED',
    'Nao foi possivel vincular. Confira se a pessoa tem uma conta ativa com esse tipo de acesso.',
  );

export async function inviteCaregiver(
  access: PatientAccess,
  auth: AuthContext,
  input: InviteInput,
): Promise<CareLinkDoc> {
  const privileged = access.isOwner || access.isAdmin;
  if (!privileged) {
    if (access.relation !== 'responsavel' || input.relation !== 'responsavel') {
      throw forbidden('Voce so pode convidar outros familiares');
    }
  }
  if (input.makeOwner) {
    if (!access.isAdmin) throw forbidden('So admin define o dono do paciente');
    if (input.relation !== 'enfermagem') throw badRequest('O dono do paciente precisa ser da enfermagem');
    if (await CareLink.exists({ patientId: access.patientId, status: 'active', isOwner: true })) {
      throw conflict('Este paciente ja tem dono');
    }
  }

  const caregiver = await User.findOne({ email: input.caregiverEmail }).lean();
  if (!caregiver || caregiver.status !== 'active' || !caregiver.roles.includes(input.relation)) {
    throw inviteFailed();
  }

  if (input.relation === 'responsavel') {
    const count = await CareLink.countDocuments({
      patientId: access.patientId,
      relation: 'responsavel',
      status: 'active',
    });
    if (count >= MAX_RESPONSAVEIS_PER_PATIENT) {
      throw conflict(`Limite de ${MAX_RESPONSAVEIS_PER_PATIENT} familiares por paciente`);
    }
  }

  const permissions: Permissions = {
    ...DEFAULT_PERMISSIONS[input.relation],
    ...(privileged ? input.permissions : {}),
  };
  try {
    return await CareLink.create({
      patientId: access.patientId,
      caregiverId: caregiver._id,
      relation: input.relation,
      permissions,
      isOwner: input.makeOwner ?? false,
      createdBy: auth.userId,
    });
  } catch (err) {
    if (isDuplicateKey(err)) throw conflict('Esta pessoa ja esta vinculada ao paciente');
    throw err;
  }
}

export async function listCareLinks(access: PatientAccess, auth: AuthContext, includeRevoked: boolean) {
  const filter: Record<string, unknown> = { patientId: access.patientId };
  if (!includeRevoked) filter.status = 'active';
  const links = await CareLink.find(filter)
    .populate<{ caregiverId: { _id: Types.ObjectId; name: string; email: string; phone: string | null } }>(
      'caregiverId',
      'name email phone',
    )
    .sort({ isOwner: -1, createdAt: 1 })
    .lean();
  const seesContacts = access.isOwner || access.isAdmin;
  return links.map((l) => {
    const c = l.caregiverId;
    const self = c._id.equals(auth.userId);
    return {
      id: String(l._id),
      relation: l.relation,
      status: l.status,
      isOwner: l.isOwner,
      permissions: l.permissions,
      createdAt: l.createdAt,
      revokedAt: l.revokedAt,
      caregiver: {
        id: String(c._id),
        name: c.name,
        ...(seesContacts || self ? { email: c.email, phone: c.phone } : {}),
      },
    };
  });
}

async function loadLinkWithAccess(linkId: Types.ObjectId, auth: AuthContext) {
  const link = await CareLink.findById(linkId);
  if (!link) throw notFound('Vinculo nao encontrado');
  const access = await resolvePatientAccess(auth, link.patientId);
  if (!access) throw notFound('Vinculo nao encontrado');
  return { link, access };
}

export async function updatePermissions(
  linkId: Types.ObjectId,
  auth: AuthContext,
  permissions: Partial<Permissions>,
): Promise<CareLinkDoc> {
  const { link, access } = await loadLinkWithAccess(linkId, auth);
  if (!access.isOwner && !access.isAdmin) throw forbidden('So o dono do paciente altera permissoes');
  if (link.caregiverId.equals(auth.userId) && !isAdmin(auth.roles)) {
    throw forbidden('Voce nao pode alterar as proprias permissoes');
  }
  if (link.status !== 'active') throw badRequest('Vinculo revogado');
  link.permissions = { ...link.permissions, ...permissions };
  await link.save();
  return link;
}

export async function revokeCareLink(linkId: Types.ObjectId, auth: AuthContext): Promise<void> {
  const { link, access } = await loadLinkWithAccess(linkId, auth);
  if (link.isOwner) throw badRequest('O vinculo do dono do paciente nao pode ser revogado');
  const self = link.caregiverId.equals(auth.userId);
  if (!self && !access.isOwner && !access.isAdmin) throw forbidden();
  if (link.status === 'revoked') return;
  link.status = 'revoked';
  link.revokedAt = new Date();
  link.revokedBy = auth.userId;
  await link.save();
}

export async function revokeResponsaveis(patientId: Types.ObjectId, auth: AuthContext): Promise<number> {
  const res = await CareLink.updateMany(
    { patientId, relation: 'responsavel', status: 'active', isOwner: false },
    { $set: { status: 'revoked', revokedAt: new Date(), revokedBy: auth.userId } },
  );
  return res.modifiedCount;
}
