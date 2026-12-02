import { beforeEach, describe, expect, it } from 'vitest';
import request from 'supertest';
import { createApp } from '../src/app.js';
import { Device } from '../src/modules/devices/device.model.js';
import { Alert } from '../src/modules/telemetry/alert.model.js';
import { DeviceCommand } from '../src/modules/commands/deviceCommand.model.js';
import { CareLink } from '../src/modules/carelinks/careLink.model.js';
import { criarAtor, criarPaciente, type Ator } from './helpers.js';

const app = createApp();
const BANDA = 1;

let admin: Ator;
let carla: Ator;
let familiar: Ator;
let paciente: { id: string };
let pulseiraId: string;
let tokenDoAparelho: string;

function frame(over: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    device_id: BANDA,
    firmware: '0.3.0',
    timestamp_ms: 60_000,
    boot_id: 7,
    posture: { id: 'lying', label: 'deitado', inclination: 85, stable: true },
    movement: { class: 'rest', label: 'parado', energy: 0.012, tremor: false, odd: false },
    fall: { detected: false, simulated: false, phase: 0, count: 0 },
    panic: { active: false, count: 0 },
    ...over,
  };
}

/** Um frame com uma queda latched acesa desde since_ms. */
function comQueda(sinceMs: number, over: Record<string, unknown> = {}) {
  return frame({
    fall: { detected: true, simulated: false, phase: 3, count: 1 },
    alerts: [{ id: 'fall', level: 'critical', active: true, since_ms: sinceMs }],
    ...over,
  });
}

function enviar(body: unknown, auth: string) {
  return request(app)
    .post('/api/ingest/telemetry')
    .set('Authorization', auth)
    .send(body as never);
}

/** O id do Alert gravado para esta ocorrencia. */
async function idDoAlerta(sinceMs: number): Promise<string> {
  const a = await Alert.findOne({ alertKey: 'fall', sinceUptimeMs: sinceMs });
  if (!a) throw new Error(`nenhum alerta de queda com since_ms ${String(sinceMs)}`);
  return String(a._id);
}

beforeEach(async () => {
  admin = await criarAtor(app, { email: 'admin@exemplo.com', roles: ['admin'], name: 'Admin' });
  carla = await criarAtor(app, {
    email: 'carla@exemplo.com',
    roles: ['enfermagem'],
    name: 'Carla',
  });
  familiar = await criarAtor(app, {
    email: 'familiar@exemplo.com',
    roles: ['responsavel'],
    name: 'Filho',
  });
  paciente = await criarPaciente(app, carla, { name: 'Dona Terezinha' });

  const criada = await request(app)
    .post('/api/devices')
    .set('Authorization', admin.auth)
    .send({ bandNumber: BANDA });
  pulseiraId = criada.body.id as string;

  await request(app)
    .post(`/api/devices/${pulseiraId}/assign`)
    .set('Authorization', carla.auth)
    .send({ patientId: paciente.id });

  const token = await request(app)
    .post(`/api/devices/${pulseiraId}/ingest-token`)
    .set('Authorization', admin.auth)
    .send();
  tokenDoAparelho = `Bearer ${token.body.ingestToken as string}`;
});

describe('ack por marca d agua', () => {
  it('nada pendente: a resposta nao traz descida', async () => {
    const res = await enviar(frame(), tokenDoAparelho);

    expect(res.status).toBe(202);
    expect(res.body.descida).toBeUndefined();
  });

  it('reconhecer no app arma a descida na ingestao seguinte', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);

    const ack = await request(app)
      .post(`/api/alerts/${await idDoAlerta(50_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});
    expect(ack.status).toBe(200);

    const res = await enviar(comQueda(50_000, { timestamp_ms: 62_000 }), tokenDoAparelho);

    expect(res.body.descida).toMatchObject({
      band: BANDA,
      ack: { boot_id: 7, until_ms: 50_000 },
    });
  });

  it('a descida repete enquanto a pulseira nao confirma', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);
    await request(app)
      .post(`/api/alerts/${await idDoAlerta(50_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});

    // Tres ciclos com a queda ainda acesa: a marca continua descendo. E o
    // mecanismo de recuperacao de perda - sem fila e sem reenvio explicito.
    for (const t of [62_000, 64_000, 66_000]) {
      const res = await enviar(comQueda(50_000, { timestamp_ms: t }), tokenDoAparelho);
      expect(res.body.descida?.ack?.until_ms, `ciclo ${String(t)}`).toBe(50_000);
    }
  });

  it('o frame com o alerta apagado confirma, e a descida para', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);
    await request(app)
      .post(`/api/alerts/${await idDoAlerta(50_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});
    await enviar(comQueda(50_000, { timestamp_ms: 62_000 }), tokenDoAparelho);

    // A pulseira destravou: o alerta sai da lista.
    const confirma = await enviar(frame({ timestamp_ms: 64_000 }), tokenDoAparelho);
    expect(confirma.body.descida).toBeUndefined();

    const depois = await enviar(frame({ timestamp_ms: 66_000 }), tokenDoAparelho);
    expect(depois.body.descida).toBeUndefined();

    const alerta = await Alert.findOne({ alertKey: 'fall', sinceUptimeMs: 50_000 });
    expect(alerta?.acknowledgedVia).toBe('device');
    // Quem atendeu continua sendo quem atendeu.
    expect(String(alerta?.acknowledgedBy)).toBe(carla.id);
  });

  it('a marca e monotona: reconhecer ocorrencia mais antiga nao a abaixa', async () => {
    await enviar([comQueda(40_000), comQueda(50_000, { timestamp_ms: 62_000 })], tokenDoAparelho);

    // Reconhece a mais nova primeiro, depois a mais velha.
    await request(app)
      .post(`/api/alerts/${await idDoAlerta(50_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});
    await request(app)
      .post(`/api/alerts/${await idDoAlerta(40_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});

    const res = await enviar(comQueda(50_000, { timestamp_ms: 64_000 }), tokenDoAparelho);

    // Se tivesse abaixado para 40_000, a queda de 50_000 - ja atendida -
    // voltaria a acender.
    expect(res.body.descida?.ack?.until_ms).toBe(50_000);
  });

  it('reconhecer de novo rearma sem reescrever quem atendeu primeiro', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);
    const alertaId = await idDoAlerta(50_000);
    await request(app)
      .post(`/api/alerts/${alertaId}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});

    // A descida se perdeu: alguem zera a marca na mao, como um reboot do
    // servidor no meio do caminho faria.
    await Device.findByIdAndUpdate(pulseiraId, { $set: { 'desired.ack.untilUptimeMs': null } });

    // Apertar de novo e o que a pessoa faz quando a luz nao apaga.
    const segundo = await request(app)
      .post(`/api/alerts/${alertaId}/acknowledge`)
      .set('Authorization', admin.auth)
      .send({});
    expect(segundo.status).toBe(200);

    const res = await enviar(comQueda(50_000, { timestamp_ms: 62_000 }), tokenDoAparelho);
    expect(res.body.descida?.ack?.until_ms).toBe(50_000);

    const alerta = await Alert.findById(alertaId);
    expect(String(alerta?.acknowledgedBy)).toBe(carla.id);
  });

  it('ligada nova apaga a marca d agua', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);
    await request(app)
      .post(`/api/alerts/${await idDoAlerta(50_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});

    // boot_id diferente: ligada nova. O reboot ja destravou tudo, e uma marca
    // herdada destravaria em silencio o primeiro panico desta ligada.
    const res = await enviar(frame({ boot_id: 8, timestamp_ms: 3_000 }), tokenDoAparelho);

    expect(res.body.descida).toBeUndefined();
    const device = await Device.findById(pulseiraId);
    expect(device?.desired?.ack?.untilUptimeMs ?? null).toBeNull();
  });

  it('nao arma descida para ocorrencia de ligada anterior', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);
    const antigo = await idDoAlerta(50_000);

    await enviar(frame({ boot_id: 8, timestamp_ms: 3_000 }), tokenDoAparelho);

    const ack = await request(app)
      .post(`/api/alerts/${antigo}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});
    expect(ack.status).toBe(200);

    const res = await enviar(frame({ boot_id: 8, timestamp_ms: 5_000 }), tokenDoAparelho);
    expect(res.body.descida).toBeUndefined();
  });

  it('o celular que repassa tambem recebe a descida', async () => {
    await enviar(comQueda(50_000), tokenDoAparelho);
    await request(app)
      .post(`/api/alerts/${await idDoAlerta(50_000)}/acknowledge`)
      .set('Authorization', carla.auth)
      .send({});

    // Mesmo frame, outra credencial: o caminho BLE.
    const res = await enviar(comQueda(50_000, { timestamp_ms: 62_000 }), carla.auth);

    expect(res.status).toBe(202);
    expect(res.body.descida?.ack?.until_ms).toBe(50_000);
  });
});

describe('fila de comandos pontuais', () => {
  it('enfermagem enfileira um beep e ele sai uma vez', async () => {
    const criado = await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', carla.auth)
      .send({ cmd: 'beep', arg: 2 });

    expect(criado.status).toBe(202);
    expect(criado.body.code).toBe(4);

    const primeira = await enviar(frame(), tokenDoAparelho);
    expect(primeira.body.descida?.commands).toHaveLength(1);
    expect(primeira.body.descida.commands[0]).toMatchObject({ cmd: 'beep', code: 4, arg: 2 });
    expect(primeira.body.descida.commands[0].nonce).toBeTruthy();

    // Um beep nao deixa rastro na telemetria: entregamos uma vez e paramos.
    const segunda = await enviar(frame({ timestamp_ms: 62_000 }), tokenDoAparelho);
    expect(segunda.body.descida).toBeUndefined();
  });

  it('familiar com vinculo ativo mas sem manageDevice recebe 403', async () => {
    const convite = await request(app)
      .post(`/api/patients/${paciente.id}/carelinks`)
      .set('Authorization', carla.auth)
      .send({ caregiverEmail: familiar.email, relation: 'responsavel' });
    expect(convite.status, JSON.stringify(convite.body)).toBe(201);
    // O vinculo ja nasce ativo; manageDevice e que e falso por padrao para
    // responsavel - e e exatamente isso que esta sob teste.
    const link = await CareLink.findOne({ caregiverId: familiar.id });
    expect(link?.permissions?.manageDevice).toBe(false);

    const res = await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', familiar.auth)
      .send({ cmd: 'beep', arg: 2 });

    expect(res.status).toBe(403);
  });

  it('quem nao tem vinculo nenhum recebe 404, nao 403', async () => {
    // 404 de proposito: 403 confirmaria que esta pulseira esta com alguem.
    const res = await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', familiar.auth)
      .send({ cmd: 'beep', arg: 2 });

    expect(res.status).toBe(404);
  });

  it('pulseira sem paciente: so a administracao comanda', async () => {
    await request(app)
      .post(`/api/devices/${pulseiraId}/release`)
      .set('Authorization', carla.auth)
      .send({});

    const daCarla = await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', carla.auth)
      .send({ cmd: 'beep' });
    expect(daCarla.status).toBe(403);

    const doAdmin = await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', admin.auth)
      .send({ cmd: 'beep' });
    expect(doAdmin.status).toBe(202);
  });

  it('comando vencido nao e entregue', async () => {
    await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', carla.auth)
      .send({ cmd: 'beep' });

    await DeviceCommand.updateMany({}, { $set: { expiresAt: new Date(Date.now() - 1000) } });

    const res = await enviar(frame(), tokenDoAparelho);
    expect(res.body.descida).toBeUndefined();
  });

  it('dois comandos saem na ordem em que foram criados', async () => {
    for (const arg of [1, 3]) {
      await request(app)
        .post(`/api/devices/${pulseiraId}/commands`)
        .set('Authorization', carla.auth)
        .send({ cmd: 'beep', arg });
    }

    const res = await enviar(frame(), tokenDoAparelho);
    const args = (res.body.descida.commands as Array<{ arg: number }>).map((c) => c.arg);
    expect(args).toEqual([1, 3]);
  });

  it('comando que nao existe e recusado', async () => {
    const res = await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', carla.auth)
      .send({ cmd: 'reiniciar' });

    expect(res.status).toBe(400);
  });
});

describe('limiares por versao', () => {
  it('a config desce ate a pulseira ecoar a versao, e entao para', async () => {
    const patch = await request(app)
      .patch(`/api/devices/${pulseiraId}/desired-config`)
      .set('Authorization', carla.auth)
      .send({ fallSensitivity: 3 });

    expect(patch.status).toBe(200);
    expect(patch.body.aplicado).toBe(false);

    const antes = await enviar(frame(), tokenDoAparelho);
    expect(antes.body.descida?.config).toMatchObject({ version: 1, fall_sensitivity: 3 });

    // Ainda nao aplicou: continua descendo.
    const ainda = await enviar(frame({ timestamp_ms: 62_000 }), tokenDoAparelho);
    expect(ainda.body.descida?.config?.version).toBe(1);

    // Ecoou a versao: para sozinho, sem fila e sem confirmacao explicita.
    const depois = await enviar(
      frame({ timestamp_ms: 64_000, config_version: 1 }),
      tokenDoAparelho,
    );
    expect(depois.body.descida).toBeUndefined();
  });
});

describe('socorro para o caminho de erro', () => {
  it('GET /commands devolve a mesma descida sem consumir o comando', async () => {
    await request(app)
      .post(`/api/devices/${pulseiraId}/commands`)
      .set('Authorization', carla.auth)
      .send({ cmd: 'beep', arg: 3 });

    // Espiar nao consome: o beep continua pendente para a entrega de verdade.
    const espiada = await request(app)
      .get('/api/ingest/commands')
      .set('Authorization', tokenDoAparelho);
    expect(espiada.status).toBe(200);
    expect(espiada.body.descida?.commands).toHaveLength(1);

    const deNovo = await request(app)
      .get('/api/ingest/commands')
      .set('Authorization', tokenDoAparelho);
    expect(deNovo.body.descida?.commands).toHaveLength(1);

    // So a entrega junto com a telemetria consome.
    const entrega = await enviar(frame(), tokenDoAparelho);
    expect(entrega.body.descida?.commands).toHaveLength(1);
    const depois = await enviar(frame({ timestamp_ms: 62_000 }), tokenDoAparelho);
    expect(depois.body.descida).toBeUndefined();
  });

  it('o celular nao usa esta rota: ela e da pulseira', async () => {
    const res = await request(app).get('/api/ingest/commands').set('Authorization', carla.auth);
    expect(res.status).toBe(403);
  });
});
