/**
 * Cria e atualiza os indices. Roda no deploy, nao a cada boot: syncIndexes APAGA
 * indice que nao esta mais nos schemas e bloqueia enquanto constroi.
 *
 * Uso: npm run sync-indexes
 */
import { connectDatabase, disconnectDatabase } from '../src/db/connection.js';
import { syncAllIndexes } from '../src/db/models.js';

await connectDatabase();
const dropped = await syncAllIndexes();
for (const [model, names] of Object.entries(dropped)) {
  if (names.length) console.log(`${model}: removidos ${names.join(', ')}`);
}
console.log('Indices sincronizados');
await disconnectDatabase();
