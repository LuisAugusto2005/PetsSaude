/**
 * Cenario de demonstracao para desenvolvimento. APAGA o banco, por isso so roda
 * contra Mongo local: um .env apontando para o Atlas ja apagou producao uma vez.
 *
 * Uso: npm run seed
 */
import bcrypt from 'bcryptjs';
import mongoose from 'mongoose';
import { env } from '../src/config/env.js';
import { connectDatabase, disconnectDatabase } from '../src/db/connection.js';
import { allModels, syncAllIndexes } from '../src/db/models.js';
import { CareLink } from '../src/modules/carelinks/careLink.model.js';
import { Assignment } from '../src/modules/devices/assignment.model.js';
import { Device } from '../src/modules/devices/device.model.js';
import { issueIngestToken } from '../src/modules/devices/device.service.js';
import { Patient } from '../src/modules/patients/patient.model.js';
import { User } from '../src/modules/users/user.model.js';
import { randomToken } from '../src/shared/crypto.js';
import { DEFAULT_PERMISSIONS } from '../src/shared/domain.js';

const LOCAL_HOSTS = ['localhost', '127.0.0.1', '::1', '[::1]'];

const host = new URL(env.MONGODB_URI.replace(/^mongodb(\+srv)?:/, 'http:')).hostname;
if (!LOCAL_HOSTS.includes(host)) {
  console.error(`Recusado: o seed apaga dados e so roda contra Mongo local (host: ${host}).`);
  process.exit(1);
}

await connectDatabase();
await Promise.all(allModels.map((m) => mongoose.connection.collection(m.collection.name).deleteMany({})));
await syncAllIndexes();

const password = randomToken(9);
const passwordHash = await bcrypt.hash(password, 10);
const [admin, nurse, family] = await User.create([
  { email: 'admin@local.test', name: 'Admin Local', roles: ['admin'], passwordHash },
  { email: 'enfermagem@local.test', name: 'Rafael Enfermeiro', roles: ['enfermagem'], passwordHash },
  { email: 'familia@local.test', name: 'Ana Familiar', roles: ['responsavel'], passwordHash },
]);
await User.create({
  email: 'pendente@local.test',
  name: 'Denise Pendente',
  roles: ['enfermagem'],
  status: 'pending',
  passwordHash,
});

const patient = await Patient.create({ name: 'Dona Lucia', createdBy: nurse!._id, ntfyTopic: `vw-local-${randomToken(4)}` });
await CareLink.create([
  {
    patientId: patient._id,
    caregiverId: nurse!._id,
    relation: 'enfermagem',
    permissions: DEFAULT_PERMISSIONS.enfermagem,
    isOwner: true,
    createdBy: nurse!._id,
  },
  {
    patientId: patient._id,
    caregiverId: family!._id,
    relation: 'responsavel',
    permissions: DEFAULT_PERMISSIONS.responsavel,
    createdBy: nurse!._id,
  },
]);
const device = await Device.create({ bandNumber: 12, status: 'assigned' });
await Device.create({ bandNumber: 13 });
await Assignment.create({ deviceId: device._id, patientId: patient._id, assignedAt: new Date(), assignedBy: nurse!._id });
const { ingestToken } = await issueIngestToken(device._id);

console.log(`\nSenha de todas as contas (desta execucao): ${password}`);
console.log('  admin@local.test        admin');
console.log('  enfermagem@local.test   enfermagem, dona de Dona Lucia');
console.log('  familia@local.test      familia de Dona Lucia');
console.log('  pendente@local.test     enfermagem aguardando aprovacao');
console.log(`\nPulseira 12 com Dona Lucia. Token de ingest:\n  ${ingestToken}`);
console.log(`\nSimule a pulseira:\n  npm run simulate -- --token ${ingestToken} --scenario cycle\n`);
console.log(`Admin: http://localhost:${env.PORT}/admin  (ntfy de Dona Lucia: ${patient.ntfyTopic})\n`);
void admin;
await disconnectDatabase();
