import path from 'node:path';
import { fileURLToPath } from 'node:url';
import cors from 'cors';
import express, { type Express } from 'express';
import helmet from 'helmet';
import mongoose from 'mongoose';
import { pinoHttp } from 'pino-http';
import { env, isProduction, isTest } from '../config/env.js';
import { authRouter } from '../modules/auth/auth.routes.js';
import { careLinkRouter } from '../modules/carelinks/careLink.routes.js';
import { deviceRouter } from '../modules/devices/device.routes.js';
import { ingestRouter } from '../modules/ingest/ingest.routes.js';
import { patientRouter } from '../modules/patients/patient.routes.js';
import { alertRouter } from '../modules/telemetry/alert.routes.js';
import { patientDataRouter } from '../modules/telemetry/patientData.routes.js';
import { userRouter } from '../modules/users/user.routes.js';
import { logger } from '../shared/logger.js';
import { errorHandler, notFoundHandler } from './errors.js';
import { globalLimiter } from './rateLimits.js';

// Compilado em dist/http/app.js; public/ fica na raiz do server, ao lado de src/ e dist/.
const PUBLIC_DIR = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', '..', 'public');

export function createApp(): Express {
  const app = express();
  if (isProduction) app.set('trust proxy', 1);
  app.disable('x-powered-by');

  app.use(helmet());
  app.use(cors({ origin: env.CORS_ORIGINS.length ? env.CORS_ORIGINS : false, credentials: false }));
  app.use(express.json({ limit: '256kb' }));

  if (!isTest) {
    app.use(pinoHttp({ logger, autoLogging: { ignore: (req) => req.url === '/health' } }));
  }
  app.use(globalLimiter);

  app.get('/health', (_req, res) => {
    const up = mongoose.connection.readyState === mongoose.ConnectionStates.connected;
    res.status(up ? 200 : 503).json({
      status: up ? 'ok' : 'degraded',
      database: up ? 'connected' : 'disconnected',
      uptimeS: Math.round(process.uptime()),
    });
  });

  app.use('/api/auth', authRouter);
  app.use('/api/users', userRouter);
  app.use('/api/patients', patientRouter, patientDataRouter);
  app.use('/api/carelinks', careLinkRouter);
  app.use('/api/devices', deviceRouter);
  app.use('/api/alerts', alertRouter);
  // Contrato com o firmware: caminho, autenticacao e formato nao mudam.
  app.use('/api/ingest', ingestRouter);

  app.use('/admin', express.static(path.join(PUBLIC_DIR, 'admin')));

  app.use(notFoundHandler);
  app.use(errorHandler);
  return app;
}
