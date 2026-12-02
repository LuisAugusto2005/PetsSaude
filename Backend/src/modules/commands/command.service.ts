import { randomBytes } from 'node:crypto';
import type { Types } from 'mongoose';
import { Alert } from '../telemetry/alert.model.js';
import type { DeviceDoc } from '../devices/device.model.js';
import type { FirmwareTelemetry } from '../telemetry/telemetry.schemas.js';
import { DeviceCommand } from './deviceCommand.model.js';
import {
  LATCHED_ALERTS,
  VALIDADE_DO_COMANDO_MS,
  type AuthenticatedUser,
} from '../../shared/types.js';
import { AppError } from '../../shared/AppError.js';
import { DeviceAssignment } from '../devices/deviceAssignment.model.js';
import { assertPodeGerenciarPulseiraDoPaciente } from '../devices/device.service.js';

/**
 * O bloco que desce na resposta do POST de telemetria.
 *
 * Em snake_case porque e o dialeto do firmware: o frame que sobe usa
 * device_id, boot_id, timestamp_ms. Responder em camelCase obrigaria quem
 * escreve o firmware a lembrar de duas convencoes na mesma chamada.
 */
export interface BlocoDeDescida {
  /** Para qual pulseira. O lote e sempre de um aparelho so, mas explicito e barato. */
  band: number;
  ack?: { boot_id: number | null; until_ms: number };
  config?: {
    version: number;
    fall_sensitivity?: number;
    tremor_sensitivity?: number;
    sample_interval_ms?: number;
  };
  commands?: Array<{ nonce: string; cmd: string; code: number; arg?: number }>;
}

/** O frame ainda mostra algum alerta latched aceso dentro da marca d'agua? */
function aindaAceso(frame: FirmwareTelemetry, ateMs: number): boolean {
  return (frame.alerts ?? []).some(
    (a) => a.active && LATCHED_ALERTS.includes(a.id) && a.since_ms <= ateMs,
  );
}

/**
 * Zera a marca d'agua quando a pulseira reiniciou.
 *
 * Chamado pela ingestao sempre que a ligada muda. E o erro mais facil de
 * cometer aqui: uma marca herdada da ligada anterior destravaria em silencio
 * o primeiro panico da ligada nova, e ninguem perceberia - a luz simplesmente
 * nunca acenderia.
 */
export function esquecerAckDaLigadaAnterior(device: DeviceDoc): void {
  device.set('desired.ack', {
    bootAt: null,
    bootId: null,
    untilUptimeMs: null,
    setAt: null,
    setBy: null,
  });
}

/**
 * Registra que os alertas ate este ponto foram atendidos e a pulseira deve
 * destravar.
 *
 * Monotona por $max logico: reconhecer uma ocorrencia mais antiga nao abaixa
 * a marca. Sem isso, atender uma queda antiga faria um panico recente - ja
 * reconhecido - voltar a acender.
 *
 * Nao arma nada para ligada que nao e a atual: o reboot ja apagou a luz, e a
 * pulseira nao saberia a que boot_id a marca se refere.
 */
export function armarAck(
  device: DeviceDoc,
  ocorrencia: { bootAt: Date; sinceUptimeMs: number },
  por: Types.ObjectId,
): boolean {
  const bootAtual = device.currentBootAt;
  if (!bootAtual || bootAtual.getTime() !== ocorrencia.bootAt.getTime()) return false;

  const atual = device.desired?.ack?.untilUptimeMs ?? null;
  const mesmaLigada = device.desired?.ack?.bootAt?.getTime() === bootAtual.getTime();
  if (mesmaLigada && atual !== null && atual >= ocorrencia.sinceUptimeMs) return true;

  device.set('desired.ack', {
    bootAt: bootAtual,
    bootId: device.currentBootId ?? null,
    untilUptimeMs: ocorrencia.sinceUptimeMs,
    setAt: new Date(),
    setBy: por,
  });
  return true;
}

/**
 * Tira a marca d'agua quando a pulseira ja cumpriu, e assina no Alert que foi
 * ela quem confirmou.
 *
 * Nao existe confirmacao direta: o canal e fire-and-forget. A prova e o
 * proprio frame seguinte - nenhum latched aceso dentro da marca. E a unica
 * evidencia que teremos de que a luz apagou.
 */
export async function reconciliarAck(
  device: DeviceDoc,
  frames: Array<{ frame: FirmwareTelemetry; bootAt: Date }>,
): Promise<boolean> {
  const marca = device.desired?.ack;
  if (!marca?.bootAt || marca.untilUptimeMs === null || marca.untilUptimeMs === undefined) {
    return false;
  }

  const daLigada = frames.filter((f) => f.bootAt.getTime() === marca.bootAt?.getTime());
  if (daLigada.length === 0) return false;
  if (daLigada.some((f) => aindaAceso(f.frame, marca.untilUptimeMs as number))) return false;

  // Apagou. Assina quem confirmou, sem tocar em quem atendeu.
  await Alert.updateMany(
    {
      deviceId: device._id,
      bootAt: marca.bootAt,
      alertKey: { $in: LATCHED_ALERTS },
      sinceUptimeMs: { $lte: marca.untilUptimeMs },
      acknowledgedVia: { $ne: 'device' },
    },
    { $set: { acknowledgedVia: 'device' } },
  );
  esquecerAckDaLigadaAnterior(device);
  return true;
}

/** Enfileira uma acao pontual. O nonce e o que a pulseira usa para nao repetir. */
export async function enfileirarComando(
  deviceId: Types.ObjectId,
  cmd: string,
  code: number,
  arg: number | null,
  createdBy: Types.ObjectId,
) {
  return DeviceCommand.create({
    deviceId,
    cmd,
    code,
    arg,
    nonce: randomBytes(9).toString('base64url'),
    createdBy,
    expiresAt: new Date(Date.now() + VALIDADE_DO_COMANDO_MS),
  });
}

/**
 * Monta o que desce nesta resposta, e marca como entregue o que e pontual.
 *
 * Devolve undefined quando nao ha nada - e o caso comum, a cada 2 s por
 * pulseira, e nao vale engordar a resposta com listas vazias.
 */
export function espiarDescida(device: DeviceDoc): Promise<BlocoDeDescida | undefined> {
  return construirDescida(device, false);
}

export function montarDescida(device: DeviceDoc): Promise<BlocoDeDescida | undefined> {
  return construirDescida(device, true);
}

async function construirDescida(
  device: DeviceDoc,
  consumir: boolean,
): Promise<BlocoDeDescida | undefined> {
  const bloco: BlocoDeDescida = { band: device.bandNumber };
  let tem = false;

  const marca = device.desired?.ack;
  const daLigadaAtual =
    marca?.bootAt && device.currentBootAt
      ? marca.bootAt.getTime() === device.currentBootAt.getTime()
      : false;
  if (daLigadaAtual && marca?.untilUptimeMs !== null && marca?.untilUptimeMs !== undefined) {
    bloco.ack = { boot_id: marca.bootId ?? null, until_ms: marca.untilUptimeMs };
    tem = true;
  }

  // Config so desce enquanto a pulseira nao confirmar a versao. Quando as
  // duas igualam, para sozinho - sem fila e sem confirmacao explicita.
  const cfg = device.desired?.config;
  if (cfg && cfg.version > 0 && device.reportedConfigVersion !== cfg.version) {
    bloco.config = {
      version: cfg.version,
      ...(cfg.fallSensitivity != null ? { fall_sensitivity: cfg.fallSensitivity } : {}),
      ...(cfg.tremorSensitivity != null ? { tremor_sensitivity: cfg.tremorSensitivity } : {}),
      ...(cfg.sampleIntervalMs != null ? { sample_interval_ms: cfg.sampleIntervalMs } : {}),
    };
    tem = true;
  }

  const pendentes = await DeviceCommand.find({
    deviceId: device._id,
    status: 'pending',
    expiresAt: { $gt: new Date() },
  })
    .sort({ createdAt: 1 })
    .limit(10);

  if (pendentes.length > 0) {
    bloco.commands = pendentes.map((c) => ({
      nonce: c.nonce,
      cmd: c.cmd,
      code: c.code,
      ...(c.arg != null ? { arg: c.arg } : {}),
    }));
    // Entregue uma vez e pronto: um beep nao deixa rastro na telemetria, logo
    // nao ha como confirmar pela ingestao. O nonce cobre a resposta perdida.
    if (consumir) {
      await DeviceCommand.updateMany(
        { _id: { $in: pendentes.map((c) => c._id) } },
        { $set: { status: 'sent', sentAt: new Date() }, $inc: { attempts: 1 } },
      );
    }
    tem = true;
  }

  return tem ? bloco : undefined;
}

/**
 * Quem pode mandar comando para esta pulseira.
 *
 * Permissao e por PACIENTE, mas o comando e por APARELHO - e nem todo
 * aparelho tem paciente. Sem atribuicao aberta nao ha a quem apelar, entao
 * sobra a instituicao: so admin. E o mesmo raciocinio que updateDevice ja faz.
 */
export async function assertPodeComandar(
  device: DeviceDoc,
  actor: AuthenticatedUser,
): Promise<void> {
  if (actor.roles.includes('admin')) return;

  const aberto = await DeviceAssignment.findOne({ deviceId: device._id, releasedAt: null });
  if (!aberto) {
    throw AppError.forbidden('Pulseira sem paciente: so a administracao pode comandar');
  }
  await assertPodeGerenciarPulseiraDoPaciente(aberto.patientId, actor);
}

/** Grava limiares novos e incrementa a versao, que e o que dispara a descida. */
export async function definirConfigDesejada(
  device: DeviceDoc,
  mudancas: Record<string, number | null | undefined>,
  por: Types.ObjectId,
): Promise<DeviceDoc> {
  const atual = device.desired?.config;
  device.set('desired.config', {
    version: (atual?.version ?? 0) + 1,
    fallSensitivity:
      mudancas.fallSensitivity !== undefined
        ? mudancas.fallSensitivity
        : (atual?.fallSensitivity ?? null),
    tremorSensitivity:
      mudancas.tremorSensitivity !== undefined
        ? mudancas.tremorSensitivity
        : (atual?.tremorSensitivity ?? null),
    sampleIntervalMs:
      mudancas.sampleIntervalMs !== undefined
        ? mudancas.sampleIntervalMs
        : (atual?.sampleIntervalMs ?? null),
  });
  device.set('desired.config.updatedAt', new Date());
  device.set('desired.config.updatedBy', por);
  return device.save();
}
