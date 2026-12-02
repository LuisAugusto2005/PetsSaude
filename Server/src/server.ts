import { env } from './config/env.js';
import { ensureBootstrapAdmin } from './db/bootstrapAdmin.js';
import { connectDatabase, disconnectDatabase } from './db/connection.js';
import './db/models.js';
import { createApp } from './http/app.js';
import { logger } from './shared/logger.js';

await connectDatabase();
await ensureBootstrapAdmin();

const server = createApp().listen(env.PORT, () => {
  logger.info(`VitalWatch API ouvindo na porta ${env.PORT} (${env.NODE_ENV})`);
});

function shutdown(signal: string) {
  logger.info({ signal }, 'encerrando');
  server.close(() => {
    void disconnectDatabase().finally(() => process.exit(0));
  });
  setTimeout(() => process.exit(1), 10_000).unref();
}
process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));
