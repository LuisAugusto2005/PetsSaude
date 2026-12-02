import type { ToObjectOptions } from 'mongoose';

/** _id vira id, __v some, e os campos listados nunca saem na API. */
export function jsonOptions(hidden: string[] = []): ToObjectOptions {
  return {
    virtuals: false,
    versionKey: false,
    transform(_doc, ret: Record<string, unknown>) {
      ret.id = String(ret._id);
      delete ret._id;
      for (const f of hidden) delete ret[f];
      return ret;
    },
  };
}
