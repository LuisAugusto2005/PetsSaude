export const ROLES = ['admin', 'enfermagem', 'responsavel'] as const;
export type Role = (typeof ROLES)[number];

/** Papeis que o proprio usuario pode pedir no cadastro. Admin nunca. */
export const SELF_SIGNUP_ROLES = ['responsavel', 'enfermagem'] as const;

export const USER_STATUSES = ['pending', 'active', 'disabled'] as const;
export type UserStatus = (typeof USER_STATUSES)[number];

export const RELATIONS = ['responsavel', 'enfermagem'] as const;
export type Relation = (typeof RELATIONS)[number];

export const PERMISSION_KEYS = ['viewHistory', 'receiveAlerts', 'manageDevice', 'acknowledgeAlerts'] as const;
export type PermissionKey = (typeof PERMISSION_KEYS)[number];
export type Permissions = Record<PermissionKey, boolean>;

export const DEFAULT_PERMISSIONS: Record<Relation, Permissions> = {
  enfermagem: { viewHistory: true, receiveAlerts: true, manageDevice: true, acknowledgeAlerts: true },
  responsavel: { viewHistory: true, receiveAlerts: true, manageDevice: false, acknowledgeAlerts: false },
};

export const ALL_PERMISSIONS: Permissions = {
  viewHistory: true,
  receiveAlerts: true,
  manageDevice: true,
  acknowledgeAlerts: true,
};

/** Familiares ativos por paciente. */
export const MAX_RESPONSAVEIS_PER_PATIENT = 5;

export const DEVICE_STATUSES = ['available', 'assigned', 'maintenance', 'retired'] as const;
export type DeviceStatus = (typeof DEVICE_STATUSES)[number];

export const LINK_MODES = ['espnow', 'wifi', 'ble', 'both'] as const;

export const POSTURES = ['standing', 'sitting', 'lying', 'moving', 'unknown'] as const;
export const MOVEMENT_CLASSES = ['rest', 'light', 'walking', 'tremor', 'agitated', 'unknown'] as const;

export const ALERT_KEYS = ['panic', 'fall', 'tremor', 'odd_motion'] as const;
export type AlertKey = (typeof ALERT_KEYS)[number];
export const LATCHED_ALERTS: readonly AlertKey[] = ['panic', 'fall'];

export const ALERT_LEVELS = ['critical', 'warn', 'info'] as const;
export type AlertLevel = (typeof ALERT_LEVELS)[number];
export const LEVEL_RANK: Record<AlertLevel, number> = { critical: 3, warn: 2, info: 1 };

export const ALERT_STATUSES = ['active', 'normalized', 'acknowledged'] as const;

/** Codigos de comando alocados pelo firmware. Nunca inventar codigo. */
export const COMMANDS = { beep: 4, test_panic: 2, test_fall: 3 } as const;
export type CommandName = keyof typeof COMMANDS;
export const COMMAND_TTL_MS = 5 * 60_000;
