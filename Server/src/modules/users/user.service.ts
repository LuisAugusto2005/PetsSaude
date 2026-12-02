import type { Types } from 'mongoose';
import { forgetAccount } from '../../http/authenticate.js';
import { badRequest, notFound } from '../../http/errors.js';
import type { Role, UserStatus } from '../../shared/domain.js';
import { escapeRegex, type Page } from '../../shared/validation.js';
import { revokeAllForUser } from '../auth/token.service.js';
import { User, type UserDoc } from './user.model.js';

export interface ListUsersQuery {
  status?: UserStatus | undefined;
  role?: Role | undefined;
  q?: string | undefined;
  page: number;
  pageSize: number;
}

export async function listUsers(query: ListUsersQuery): Promise<Page<UserDoc>> {
  const filter: Record<string, unknown> = {};
  if (query.status) filter.status = query.status;
  if (query.role) filter.roles = query.role;
  if (query.q) {
    const rx = new RegExp(escapeRegex(query.q), 'i');
    filter.$or = [{ name: rx }, { email: rx }];
  }
  const [items, total] = await Promise.all([
    User.find(filter)
      .sort({ createdAt: 1 })
      .skip((query.page - 1) * query.pageSize)
      .limit(query.pageSize),
    User.countDocuments(filter),
  ]);
  return { items, page: query.page, pageSize: query.pageSize, total };
}

async function getUser(id: Types.ObjectId): Promise<UserDoc> {
  const user = await User.findById(id);
  if (!user) throw notFound('Usuario nao encontrado');
  return user;
}

async function isLastActiveAdmin(user: UserDoc): Promise<boolean> {
  if (!user.roles.includes('admin') || user.status !== 'active') return false;
  const others = await User.countDocuments({ _id: { $ne: user._id }, roles: 'admin', status: 'active' });
  return others === 0;
}

export async function approveUser(id: Types.ObjectId): Promise<UserDoc> {
  const user = await getUser(id);
  if (user.status !== 'active') {
    user.status = 'active';
    await user.save();
    forgetAccount(user._id);
  }
  return user;
}

export async function disableUser(id: Types.ObjectId, actorId: Types.ObjectId): Promise<UserDoc> {
  if (id.equals(actorId)) throw badRequest('Voce nao pode desativar a propria conta');
  const user = await getUser(id);
  if (await isLastActiveAdmin(user)) throw badRequest('Nao e possivel desativar o ultimo admin ativo');
  user.status = 'disabled';
  await user.save();
  forgetAccount(user._id);
  await revokeAllForUser(user._id);
  return user;
}

export async function setRoles(id: Types.ObjectId, roles: Role[], actorId: Types.ObjectId): Promise<UserDoc> {
  const user = await getUser(id);
  if (user.roles.includes('admin') && !roles.includes('admin')) {
    if (id.equals(actorId)) throw badRequest('Voce nao pode tirar o proprio papel de admin');
    if (await isLastActiveAdmin(user)) throw badRequest('Nao e possivel remover o ultimo admin ativo');
  }
  user.roles = roles;
  await user.save();
  forgetAccount(user._id);
  return user;
}
