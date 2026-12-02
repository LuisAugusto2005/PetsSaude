import { env } from '../config/env.js';
import { User } from '../modules/users/user.model.js';
import { logger } from '../shared/logger.js';

/**
 * Transforma em admin (so admin, sem outro papel) uma conta JA cadastrada
 * (BOOTSTRAP_ADMIN_EMAIL), se ainda nao houver admin ativo. Nunca cria conta: senha de admin nao fica em variavel de ambiente.
 * Loga em warn em todos os casos, para que o motivo apareca no log do Render.
 */
export async function ensureBootstrapAdmin(email = env.BOOTSTRAP_ADMIN_EMAIL): Promise<void> {
  if (!email) return;

  const existing = await User.findOne({ roles: 'admin', status: 'active' }, { email: 1 }).lean();
  if (existing) {
    logger.warn(
      { email, existingAdmin: existing.email },
      'BOOTSTRAP_ADMIN_EMAIL ignorado: ja existe admin ativo. Pode remover a variavel.',
    );
    return;
  }

  const user = await User.findOne({ email });
  if (!user) {
    logger.warn({ email }, 'BOOTSTRAP_ADMIN_EMAIL aponta para e-mail sem conta. Cadastre-se e reinicie.');
    return;
  }

  // So admin: o papel escolhido no cadastro era apenas o caminho para ter uma conta.
  user.roles = ['admin'];
  user.status = 'active';
  await user.save();
  logger.warn({ email }, 'Usuario promovido a admin por BOOTSTRAP_ADMIN_EMAIL');
}
