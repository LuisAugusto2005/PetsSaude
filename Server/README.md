# VitalWatch

Pulseira que observa quedas, postura, tremor e o botão de pânico de pessoas idosas, avisa quem cuida e guarda o histórico. Projeto PET Saúde Digital (UNIFOR). O sistema **não diagnostica**: sinaliza que algo merece atenção.

```
pulseira ──ESP-NOW──> gateway ──ntfy──> celulares (alerta imediato)
    │                                      ▲
    └──HTTPS /api/ingest/telemetry──> server ──API──> app Android e painel /admin
```

| Pasta | O que é |
|---|---|
| `Server/` | API Node 22 + TypeScript + MongoDB: contas, pacientes, vínculos, pulseiras, ingest de telemetria, alertas e painel admin em `/admin` |
| `App1/` e `App2/` | Apps Android (Kotlin + Jetpack Compose) para família e enfermagem, em duas opções de design |
| `Server/docs/contrato-firmware.md` | Contrato com a equipe da pulseira: rota, token, frame e canal de descida |

## Server

```bash
cd Server
cp .env.example .env        # preencha os dois segredos JWT; use Mongo LOCAL
npm install
npm run seed                # cenário de demonstração: imprime senha e token de pulseira
npm run dev                 # http://localhost:3000, painel em /admin
npm run simulate -- --token vwd_...   # pulseira simulada mandando frames
```

| Comando | O que faz |
|---|---|
| `npm test` | testes com Mongo em memória (replica set, para as transações valerem) |
| `npm run lint` / `npm run typecheck` | eslint e tsc |
| `npm run build` / `npm start` | build e execução de produção |
| `npm run sync-indexes` | cria e atualiza índices (roda no build do Render) |

O seed **só roda contra Mongo local** e gera uma senha nova a cada execução. Nunca aponte o `.env` de desenvolvimento para o Atlas.

### Papéis e acesso

- **admin**: a instituição. Aprova contas de enfermagem, cadastra pulseiras e emite os tokens delas.
- **enfermagem**: cadastra pacientes (vira dona do vínculo), atribui pulseiras e convida a família. A conta nasce pendente até um admin aprovar.
- **responsavel** (família): acompanha o paciente ao qual foi vinculada. Entra na hora.

O papel diz *o que* a pessoa pode fazer; o vínculo com o paciente diz *para quem*. Sem vínculo, o paciente responde 404, como se não existisse. Cada vínculo tem quatro permissões: `viewHistory`, `receiveAlerts`, `manageDevice`, `acknowledgeAlerts`.

### API

Erros: `{ "error": { "code", "message", "details?" } }`. Listas: `{ "items", "page", "pageSize", "total" }`.

| Rota | Quem |
|---|---|
| `POST /api/auth/register \| login \| refresh \| logout` | todos |
| `GET \| PATCH /api/users/me`, `GET /api/users/me/export` | logado |
| `GET /api/users`, `POST /api/users/:id/approve \| disable`, `PUT /api/users/:id/roles` | admin |
| `GET \| POST /api/patients`, `GET \| PATCH /api/patients/:id` | vínculo (criar: enfermagem/admin; editar: dono) |
| `GET /api/patients/:id/status` | vínculo: pulseira, último estado e alertas ativos |
| `GET /api/patients/:id/readings \| alerts \| history \| export` | `viewHistory` |
| `GET /api/patients/:id/access-log` | dono |
| `GET \| POST /api/patients/:id/carelinks`, `PATCH \| DELETE /api/carelinks/:id` | vínculo / dono |
| `GET \| POST /api/devices`, `GET \| PATCH /api/devices/:id` | admin cadastra; vínculo vê a pulseira em uso |
| `POST /api/devices/:id/assign \| release \| commands`, `PATCH /api/devices/:id/desired-config` | `manageDevice` |
| `POST \| DELETE /api/devices/:id/ingest-token` | admin |
| `POST /api/alerts/:id/acknowledge` | `acknowledgeAlerts` |
| `POST /api/ingest/telemetry`, `GET /api/ingest/commands` | token da pulseira (`vwd_...`), ver o contrato |

## App

Ver `App1/README.md` e `App2/README.md`.
