import type { Types } from 'mongoose';
import { resolvePatientAccess } from '../../http/authorizePatient.js';
import { forbidden, notFound } from '../../http/errors.js';
import type { AuthContext } from '../../http/request.js';
import { isAdmin } from '../../http/authenticate.js';
import { Device } from '../devices/device.model.js';
import { Alert, type AlertDoc } from './alert.model.js';

export async function acknowledgeAlert(alertId: Types.ObjectId, auth: AuthContext): Promise<AlertDoc> {
  const alert = await Alert.findById(alertId);
  if (!alert) throw notFound('Alerta nao encontrado');
  if (!isAdmin(auth.roles)) {
    const access = alert.patientId ? await resolvePatientAccess(auth, alert.patientId) : null;
    if (!access) throw notFound('Alerta nao encontrado');
    if (!access.permissions.acknowledgeAlerts) throw forbidden('Sem permissao para reconhecer alertas');
  }

  if (alert.isLatched) {
    // Arma a marca d'agua para a pulseira destravar o alerta. So vale na ligada atual
    // e so sobe: reconhecer um alerta mais antigo nao recua a marca.
    const now = new Date();
    await Device.updateOne({ _id: alert.deviceId, currentBootKey: alert.bootKey }, [
      {
        $set: {
          'desired.ack': {
            bootKey: alert.bootKey,
            bootId: '$currentBootId',
            untilUptimeMs: {
              $max: [
                alert.sinceUptimeMs,
                {
                  $cond: [
                    { $eq: ['$desired.ack.bootKey', alert.bootKey] },
                    '$desired.ack.untilUptimeMs',
                    0,
                  ],
                },
              ],
            },
            setAt: now,
            setBy: auth.userId,
          },
        },
      },
    ]);
  }

  const updated = await Alert.findOneAndUpdate(
    { _id: alert._id, status: { $ne: 'acknowledged' } },
    {
      $set: {
        status: 'acknowledged',
        acknowledgedAt: new Date(),
        acknowledgedBy: auth.userId,
        acknowledgedVia: 'app',
      },
    },
    { new: true },
  );
  return updated ?? alert;
}
