import type { Request, Response } from 'express';
import { AppError } from '../../shared/AppError.js';
import { asyncHandler } from '../../shared/asyncHandler.js';
import * as ingestService from './ingest.service.js';
import type { IngestBody } from './ingest.schemas.js';

export const ingestTelemetryHandler = asyncHandler(async (req: Request, res: Response) => {
  if (!req.device && !req.user) throw AppError.unauthorized();

  const resultado = await ingestService.ingestTelemetry(req.body as IngestBody, {
    device: req.device,
    user: req.user,
  });

  // 202 e nao 201: o servidor aceitou o lote, mas o que ele GUARDA nao e o que
  // chegou - a amostragem descarta frames de proposito, e a reentrega nao cria
  // recurso novo. O corpo diz exatamente o que aconteceu com cada frame, que e
  // o que o firmware precisa para decidir se pode limpar o buffer.
  res.status(202).json(resultado);
});

/**
 * O que estaria pendente para esta pulseira, sem entregar telemetria.
 *
 * Existe por causa de um furo do piggyback: a descida viaja na resposta de
 * sucesso, e um 400 (lote malformado), 429 (acima da cota) ou 5xx devolve o
 * envelope de erro sem ela. Um ack pode ficar preso ate o proximo frame bom.
 *
 * Nao e para uso normal - no caminho feliz a descida ja veio de carona. E
 * para o firmware chamar DEPOIS de um nao-2xx.
 *
 * Nao marca comando pontual como entregue, de proposito: so a entrega junto
 * com a telemetria conta. Senao um retry de erro consumiria o beep sem que
 * ninguem o tivesse executado.
 */
export const pendenciasHandler = asyncHandler(async (req: Request, res: Response) => {
  if (!req.device) {
    throw AppError.forbidden('Esta rota e para a pulseira, com token de aparelho');
  }
  res.json({ descida: await ingestService.pendenciasDoAparelho(req.device) });
});
