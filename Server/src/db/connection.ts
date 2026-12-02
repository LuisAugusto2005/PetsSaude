import mongoose from 'mongoose';
import { env, isProduction } from '../config/env.js';
import { logger } from '../shared/logger.js';

mongoose.set('strictQuery', true);

export async function connectDatabase(uri = env.MONGODB_URI): Promise<void> {
  await mongoose.connect(uri, {
    autoIndex: !isProduction,
    serverSelectionTimeoutMS: 10_000,
  });
  logger.info('Mongo conectado');
}

export async function disconnectDatabase(): Promise<void> {
  await mongoose.disconnect();
}

export async function withTransaction<T>(fn: (session: mongoose.ClientSession) => Promise<T>): Promise<T> {
  const session = await mongoose.startSession();
  try {
    return await session.withTransaction(() => fn(session));
  } finally {
    await session.endSession();
  }
}
