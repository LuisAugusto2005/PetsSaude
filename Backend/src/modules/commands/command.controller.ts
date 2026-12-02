import type { Request, Response } from 'express';
import { Types } from 'mongoose';
import { asyncHandler } from '../../shared/asyncHandler.js';
import { AppError } from '../../shared/AppError.js';
import { COMANDOS_PONTUAIS, type ComandoPontual } from '../../shared/types.js';
import { Device } from '../devices/device.model.js';
import { DeviceCommand } from './deviceCommand.model.js';
import { assertPodeComandar, definirConfigDesejada, enfileirarComando } from './command.service.js';
import type { ConfigDesejadaBody, CriarComandoBody } from './command.schemas.js';

async function acharAparelho(id: string) {
  const device = await Device.findById(id);
  if (!device) throw AppError.notFound('Pulseira nao encontrada');
  return device;
}

export const criarComandoHandler = asyncHandler(async (req: Request, res: Response) => {
  const device = await acharAparelho(req.params.id as string);
  await assertPodeComandar(device, req.user!);

  const body = req.body as CriarComandoBody;
  const cmd = body.cmd as ComandoPontual;
  const comando = await enfileirarComando(
    device._id,
    cmd,
    COMANDOS_PONTUAIS[cmd],
    body.arg ?? null,
    new Types.ObjectId(req.user!.id),
  );

  // 202, nao 201: o comando foi aceito, nao executado. Quem executa e a
  // pulseira, no proximo ciclo de telemetria dela, e pode nunca executar - se
  // estiver desligada, ele expira. Dizer 201 prometeria o que nao temos.
  res.status(202).json(comando.toJSON());
});

export const listarComandosHandler = asyncHandler(async (req: Request, res: Response) => {
  const device = await acharAparelho(req.params.id as string);
  await assertPodeComandar(device, req.user!);

  const itens = await DeviceCommand.find({ deviceId: device._id })
    .sort({ createdAt: -1 })
    .limit(50);
  res.json({ itens: itens.map((c) => c.toJSON()) });
});

export const definirConfigHandler = asyncHandler(async (req: Request, res: Response) => {
  const device = await acharAparelho(req.params.id as string);
  await assertPodeComandar(device, req.user!);

  const atualizado = await definirConfigDesejada(
    device,
    req.body as ConfigDesejadaBody,
    new Types.ObjectId(req.user!.id),
  );

  res.json({
    desired: atualizado.desired?.config,
    reportedConfigVersion: atualizado.reportedConfigVersion,
    /**
     * Honestidade sobre o que acabou de acontecer: a config foi GUARDADA, nao
     * aplicada. Ela desce na proxima telemetria, e so saberemos que pegou
     * quando a pulseira ecoar a versao.
     */
    aplicado: atualizado.reportedConfigVersion === atualizado.desired?.config?.version,
  });
});
