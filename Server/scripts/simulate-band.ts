/**
 * Simula uma pulseira mandando frames do contrato para /api/ingest/telemetry.
 * Serve para testar server e app sem o hardware.
 *
 * Uso:
 *   npm run simulate -- --token vwd_... [--url http://localhost:3000] [--band 12]
 *                       [--scenario cycle|rest|walk|tremor|fall|panic] [--interval 2000]
 *                       [--boot-id 1 | --no-boot-id]
 *
 * O cenario "cycle" alterna: parado, andando, tremor, queda, panico. Alertas de
 * queda e panico ficam travados ate o servidor mandar ack na descida, como no firmware.
 */
import { parseArgs } from 'node:util';

const { values } = parseArgs({
  options: {
    url: { type: 'string', default: 'http://localhost:3000' },
    token: { type: 'string' },
    band: { type: 'string', default: '12' },
    scenario: { type: 'string', default: 'cycle' },
    interval: { type: 'string', default: '2000' },
    'boot-id': { type: 'string', default: '1' },
    'no-boot-id': { type: 'boolean', default: false },
  },
});

if (!values.token?.startsWith('vwd_')) {
  console.error('Informe --token vwd_... (gere no painel admin ou no npm run seed).');
  process.exit(1);
}

type Scenario = 'rest' | 'walk' | 'tremor' | 'fall' | 'panic';
const CYCLE: { s: Scenario; seconds: number }[] = [
  { s: 'rest', seconds: 30 },
  { s: 'walk', seconds: 20 },
  { s: 'tremor', seconds: 16 },
  { s: 'rest', seconds: 10 },
  { s: 'fall', seconds: 4 },
  { s: 'rest', seconds: 30 },
  { s: 'panic', seconds: 4 },
  { s: 'rest', seconds: 30 },
];

const band = Number(values.band);
const interval = Number(values.interval);
const bootId = values['no-boot-id'] ? undefined : Number(values['boot-id']);
const startedAt = Date.now();
let battery = 100;
let fallCount = 0;
let panicCount = 0;
const latched = new Map<'fall' | 'panic', number>();
let tremorSince: number | null = null;

function scenarioAt(elapsedS: number): Scenario {
  if (values.scenario !== 'cycle') return values.scenario as Scenario;
  const total = CYCLE.reduce((n, c) => n + c.seconds, 0);
  let t = elapsedS % total;
  for (const c of CYCLE) {
    if (t < c.seconds) return c.s;
    t -= c.seconds;
  }
  return 'rest';
}

function buildFrame() {
  const uptime = Date.now() - startedAt;
  const s = scenarioAt(Math.floor(uptime / 1000));
  if (s === 'fall' && !latched.has('fall')) {
    latched.set('fall', uptime);
    fallCount++;
  }
  if (s === 'panic' && !latched.has('panic')) {
    latched.set('panic', uptime);
    panicCount++;
  }
  if (s === 'tremor') tremorSince ??= uptime;

  const alerts: object[] = [];
  for (const [id, since] of latched) {
    alerts.push({ id, level: 'critical', title: id === 'fall' ? 'Queda' : 'Panico', since_ms: since, active: true });
  }
  if (tremorSince !== null) {
    alerts.push({ id: 'tremor', level: 'warn', title: 'Tremor', since_ms: tremorSince, active: s === 'tremor' });
    if (s !== 'tremor') tremorSince = null;
  }
  battery = Math.max(5, battery - 0.01);

  const posture = latched.has('fall') ? 'lying' : s === 'walk' ? 'moving' : s === 'rest' ? 'sitting' : 'standing';
  return {
    device: 'VitalWatch',
    firmware: 'sim-1.0',
    device_id: band,
    device_name: `VitalWatch${band}`,
    ...(bootId !== undefined ? { boot_id: bootId } : {}),
    timestamp_ms: uptime,
    posture: { id: posture, label: posture, inclination: posture === 'lying' ? 85 : 10, stable: s !== 'walk' },
    movement: {
      class: s === 'walk' ? 'walking' : s === 'tremor' ? 'tremor' : 'rest',
      energy: s === 'walk' ? 0.4 : s === 'tremor' ? 0.2 : 0.01,
      tremor: s === 'tremor',
      tremor_freq: s === 'tremor' ? 5.2 : 0,
      odd: false,
    },
    fall: { detected: latched.has('fall'), simulated: true, phase: latched.has('fall') ? 3 : 0, count: fallCount },
    panic: { active: latched.has('panic'), count: panicCount },
    alerts,
    battery: { percent: Math.round(battery) },
    network: { link: 'espnow', mode: 'STA' },
    gateway: { name: 'vitalwatchgateway', rssi: -55 - Math.round(Math.random() * 10) },
  };
}

interface Descida {
  ack?: { boot_id: number | null; until_ms: number };
  commands?: { cmd: string; code: number }[];
}

async function tick() {
  const f = buildFrame();
  try {
    const res = await fetch(`${values.url}/api/ingest/telemetry`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${values.token}` },
      body: JSON.stringify(f),
      signal: AbortSignal.timeout(70_000),
    });
    const body = (await res.json()) as { descida?: Descida; alertas?: unknown; error?: { message: string } };
    const state = `${f.posture.id}/${f.movement.class}${latched.size ? ` alertas: ${[...latched.keys()].join(',')}` : ''}`;
    console.log(`${new Date().toLocaleTimeString()} ${res.status} uptime=${f.timestamp_ms} ${state}`);
    if (!res.ok) {
      console.error('  erro:', body.error?.message);
      if ([400, 401, 403, 409].includes(res.status)) process.exit(1);
    }
    const ack = body.descida?.ack;
    if (ack && (ack.boot_id === (bootId ?? null))) {
      for (const [id, since] of latched) {
        if (since <= ack.until_ms) {
          latched.delete(id);
          console.log(`  ack recebido: ${id} destravado`);
        }
      }
    }
    for (const c of body.descida?.commands ?? []) console.log(`  comando recebido: ${c.cmd} (codigo ${c.code})`);
  } catch (err) {
    console.error(`${new Date().toLocaleTimeString()} sem resposta: ${(err as Error).message}`);
  }
}

console.log(`Simulando pulseira ${band} em ${values.url} (cenario ${values.scenario}). Ctrl+C para parar.`);
await tick();
setInterval(() => void tick(), interval);
