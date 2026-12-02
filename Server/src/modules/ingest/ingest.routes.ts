import { Router, type RequestHandler } from 'express';
import { bearerToken } from '../../http/authenticate.js';
import { AppError, forbidden, unauthorized } from '../../http/errors.js';
import { ingestLimiter } from '../../http/rateLimits.js';
import { sha256 } from '../../shared/crypto.js';
import { Device } from '../devices/device.model.js';
import { INGEST_TOKEN_PREFIX } from '../devices/device.service.js';
import { buildDownlink } from './downlink.js';
import { ingestBodySchema } from './frame.schema.js';
import { ingestFrames } from './ingest.service.js';

/** So token de aparelho (vwd_...). O app nao repassa frames. */
const authenticateDevice: RequestHandler = async (req, _res, next) => {
  const token = bearerToken(req.headers.authorization);
  if (!token?.startsWith(INGEST_TOKEN_PREFIX)) throw unauthorized('Token de pulseira necessario');
  const device = await Device.findOne({ ingestTokenHash: sha256(token) });
  if (!device) throw unauthorized('Token de pulseira invalido ou revogado');
  if (device.status === 'retired') throw forbidden('Pulseira baixada');
  req.device = device;
  next();
};

export const ingestRouter = Router();

ingestRouter.post('/telemetry', authenticateDevice, ingestLimiter, async (req, res) => {
  const parsed = ingestBodySchema.safeParse(req.body);
  if (!parsed.success) {
    throw new AppError(
      400,
      'BAD_REQUEST',
      'Frame invalido',
      parsed.error.issues.map((i) => ({ field: i.path.join('.'), message: i.message })),
    );
  }
  res.status(202).json(await ingestFrames(req.device!, parsed.data));
});

/** Consulta a descida sem enviar telemetria. Nao consome comandos. */
ingestRouter.get('/commands', authenticateDevice, ingestLimiter, async (req, res) => {
  const descida = await buildDownlink(req.device!, { consume: false });
  res.json(descida ? { descida } : {});
});
