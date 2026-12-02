import type { ErrorRequestHandler, RequestHandler } from 'express';
import mongoose from 'mongoose';
import { z } from 'zod';
import { isProduction } from '../config/env.js';
import { logger } from '../shared/logger.js';

export class AppError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly details?: unknown,
  ) {
    super(message);
  }
}

export const badRequest = (message: string, details?: unknown) =>
  new AppError(400, 'BAD_REQUEST', message, details);
export const unauthorized = (message = 'Autenticacao necessaria') =>
  new AppError(401, 'UNAUTHORIZED', message);
export const forbidden = (message = 'Sem permissao para esta acao') =>
  new AppError(403, 'FORBIDDEN', message);
export const notFound = (message = 'Nao encontrado') => new AppError(404, 'NOT_FOUND', message);
export const conflict = (message: string) => new AppError(409, 'CONFLICT', message);

export const notFoundHandler: RequestHandler = (req, _res, next) => {
  next(notFound(`Rota nao encontrada: ${req.method} ${req.path}`));
};

interface BodyParserError {
  type?: string;
  status?: number;
}

export const errorHandler: ErrorRequestHandler = (err: unknown, req, res, _next) => {
  const appError = toAppError(err);
  if (appError.status >= 500) logger.error({ err, path: req.path }, 'erro nao tratado');
  if (res.headersSent) {
    res.destroy();
    return;
  }
  res.status(appError.status).json({
    error: {
      code: appError.code,
      message: appError.message,
      ...(appError.details === undefined ? {} : { details: appError.details }),
    },
  });
};

function toAppError(err: unknown): AppError {
  if (err instanceof AppError) return err;
  if (err instanceof z.ZodError) {
    return badRequest(
      'Dados invalidos',
      err.issues.map((i) => ({ field: i.path.join('.'), message: i.message })),
    );
  }
  if (err instanceof mongoose.Error.CastError) return badRequest('Identificador invalido');
  if (isDuplicateKey(err)) return conflict('Registro duplicado');

  const bp = err as BodyParserError;
  if (bp?.type === 'entity.parse.failed') return badRequest('JSON invalido');
  if (bp?.type === 'entity.too.large') return new AppError(413, 'PAYLOAD_TOO_LARGE', 'Corpo grande demais');
  if (bp?.status === 415) return new AppError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Codificacao nao suportada');

  return new AppError(
    500,
    'INTERNAL',
    isProduction || !(err instanceof Error) ? 'Erro interno' : err.message,
  );
}

export function isDuplicateKey(err: unknown): boolean {
  return typeof err === 'object' && err !== null && (err as { code?: unknown }).code === 11000;
}
