import type { Types } from 'mongoose';
import type { Page } from '../../shared/validation.js';
import { CareLink } from '../carelinks/careLink.model.js';
import { Assignment } from '../devices/assignment.model.js';
import { Patient } from '../patients/patient.model.js';
import { User } from '../users/user.model.js';
import { Alert } from './alert.model.js';

export type HistoryEventType =
  | 'patient_created'
  | 'caregiver_linked'
  | 'caregiver_revoked'
  | 'device_assigned'
  | 'device_released'
  | 'alert_acknowledged';

interface RawEvent {
  at: Date;
  type: HistoryEventType;
  detail: string;
  by: Types.ObjectId | null;
}

/** Linha do tempo de quem fez o que, montada dos carimbos que ja existem. */
export async function patientHistory(patientId: Types.ObjectId, page: number, pageSize: number): Promise<Page<unknown>> {
  const [patient, links, assignments, acks] = await Promise.all([
    Patient.findById(patientId).lean(),
    CareLink.find({ patientId }).populate<{ caregiverId: { name: string } }>('caregiverId', 'name').lean(),
    Assignment.find({ patientId }).populate<{ deviceId: { bandNumber: number } }>('deviceId', 'bandNumber').lean(),
    Alert.find({ patientId, acknowledgedAt: { $ne: null } }).lean(),
  ]);

  const events: RawEvent[] = [];
  if (patient) events.push({ at: patient.createdAt, type: 'patient_created', detail: patient.name, by: patient.createdBy });
  for (const l of links) {
    const who = `${l.caregiverId?.name ?? 'Conta removida'} (${l.relation})`;
    events.push({ at: l.createdAt, type: 'caregiver_linked', detail: who, by: l.createdBy });
    if (l.revokedAt) events.push({ at: l.revokedAt, type: 'caregiver_revoked', detail: who, by: l.revokedBy ?? null });
  }
  for (const a of assignments) {
    const band = `Pulseira ${a.deviceId?.bandNumber ?? '?'}`;
    events.push({ at: a.assignedAt, type: 'device_assigned', detail: band, by: a.assignedBy });
    if (a.releasedAt) events.push({ at: a.releasedAt, type: 'device_released', detail: band, by: a.releasedBy ?? null });
  }
  for (const a of acks) {
    events.push({ at: a.acknowledgedAt!, type: 'alert_acknowledged', detail: a.alertKey, by: a.acknowledgedBy ?? null });
  }

  events.sort((x, y) => y.at.getTime() - x.at.getTime());
  const slice = events.slice((page - 1) * pageSize, page * pageSize);
  const ids = [...new Set(slice.map((e) => e.by).filter(Boolean).map(String))];
  const users = new Map((await User.find({ _id: { $in: ids } }, { name: 1 }).lean()).map((u) => [String(u._id), u]));
  return {
    items: slice.map((e) => {
      const u = e.by ? users.get(String(e.by)) : undefined;
      return { at: e.at, type: e.type, detail: e.detail, by: u ? { id: String(u._id), name: u.name } : null };
    }),
    page,
    pageSize,
    total: events.length,
  };
}
