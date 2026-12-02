import { randomBytes } from 'node:crypto';
import { afterAll, afterEach, beforeAll, inject } from 'vitest';

process.env.NODE_ENV = 'test';
process.env.MONGODB_URI = 'mongodb://placeholder';
process.env.JWT_ACCESS_SECRET = 'test-access-secret-0123456789-abcdefghij';
process.env.JWT_REFRESH_SECRET = 'test-refresh-secret-0123456789-abcdefghij';
process.env.LOG_LEVEL = 'silent';
process.env.CORS_ORIGINS = 'https://painel.exemplo.com';

const { default: mongoose } = await import('mongoose');
const { allModels, syncAllIndexes } = await import('../src/db/models.js');

beforeAll(async () => {
  // Um database por arquivo de teste, no mesmo replica set.
  const dbName = `t_${randomBytes(6).toString('hex')}`;
  await mongoose.connect(inject('mongoUri'), { dbName });
  await syncAllIndexes();
});

afterEach(async () => {
  await Promise.all(allModels.map((m) => mongoose.connection.collection(m.collection.name).deleteMany({})));
});

afterAll(async () => {
  await mongoose.connection.dropDatabase();
  await mongoose.disconnect();
});
