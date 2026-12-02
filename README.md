# VitalWatch

Monitoramento de queda, postura e pânico para pessoas idosas, com pulseira
ESP32-C3, aplicativo Android e backend na nuvem.

> O repositório se chama `PetsSaude` por herança do projeto anterior. O sistema
> é o VitalWatch.

> **Versão 2 em andamento:** o server e o app foram reescritos do zero em
> [`Server/`](Server/README.md) e [`Android/`](Android/README.md). O `Backend/`
> e o app da raiz abaixo são a versão 1 e saem quando a 2 estiver no ar.

## As três peças

| peça | onde | o que faz |
| --- | --- | --- |
| **Pulseira** | firmware ESP32-C3 (fora deste repositório) | detecta queda, postura, tremor e pânico; fala ESP-NOW com o gateway |
| **App Android** | raiz deste repositório | painel ao vivo pelo gateway na rede local, e as telas de conta, paciente e histórico pelo backend |
| **Backend** | [`Backend/`](Backend/) | identidade, autorização, histórico longo e ingestão de telemetria |

O app funciona **sem o backend**: na rede local ele fala direto com o gateway, e
é esse o uso offline dentro de casa. O backend acrescenta conta, acesso de fora
de casa, histórico que não se perde e o registro de quem atendeu cada alerta.

## Em produção

O backend está no ar em **<https://vitalwatchserver.onrender.com>**.

- Documentação interativa da API: <https://vitalwatchserver.onrender.com/docs>
- Saúde do serviço: <https://vitalwatchserver.onrender.com/health>

O app já vem apontado para esse endereço. **O plano gratuito do Render hiberna**
depois de 15 minutos parado, e a primeira requisição depois disso leva uns 50
segundos — se o login parecer travado, é isso.

## Rodar o app

Precisa do JDK 21: o AGP 8.8 não aceita versões mais novas.

```fish
set -x JAVA_HOME /usr/lib/jvm/java-21-openjdk
./gradlew installRealDebug      # aparelho ou emulador conectado via adb
```

São dois flavors. `real` fala com o gateway de verdade; `simulado` gera os
mesmos frames do firmware sem hardware nenhum, e serve para desenvolver o app
sozinho (`installSimuladoDebug`).

O endereço do servidor fica na aba **Config.**, com atalhos para o Render, para
o emulador e para a rede local. Campo vazio desliga o backend.

## Rodar o backend

```fish
cd Backend
npm install
cp .env.example .env     # preencher MONGODB_URI e os dois segredos JWT
npm run seed             # dados de exemplo, opcional
npm run dev
```

O [`Backend/README.md`](Backend/README.md) tem as rotas, os usuários de teste e
as armadilhas de deploy.

## Documentos

- [`Backend/docs/contrato-firmware.md`](Backend/docs/contrato-firmware.md) — o
  que o firmware precisa fazer para mandar telemetria, e as perguntas em aberto
  com quem cuida do ESP32
- [`Backend/docs/modelo-de-dados.md`](Backend/docs/modelo-de-dados.md) — as
  coleções, os índices e o porquê de cada decisão
- [`docs/`](docs/) — a documentação do firmware e da comunicação

## Onde a telemetria entra

O transporte **ainda não está decidido**: a pulseira pode mandar por WiFi direto
para o servidor, ou por BLE para o celular, que repassa. Por isso a ingestão é
uma rota só, que aceita o mesmo frame pelos dois caminhos e trata entrega dupla
como caso normal, não como erro — o mesmo frame chegando duas vezes vira um
registro só.
