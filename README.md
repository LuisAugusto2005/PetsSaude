# VitalWatch

Monitoramento de queda, postura e pânico para pessoas idosas, com pulseira
ESP32-C3, app Android e server na nuvem.

> O repositório se chama `PetsSaude` por herança do projeto anterior. O sistema
> é o VitalWatch.

## Pastas

| pasta | o que é |
| --- | --- |
| [`Server/`](Server/README.md) | API (Node 22 + TypeScript + MongoDB), ingestão de telemetria da pulseira e painel `/admin` |
| [`App1/`](App1/README.md) | app Android (Kotlin + Compose), pacote `app.vitalwatch` |
| [`App2/`](App2/README.md) | segunda opção de design, com as mesmas funções: dock flutuante de 3 abas e estilo calmo. Pacote `app.vitalwatch.two`, instala ao lado do App1 |
| [`Simulador/`](Simulador/LEIAME.md) | "Thunder Client da pulseira": página local que finge ser uma pulseira e envia telemetria ao server (`node Simulador/simulador.mjs`) |

O firmware da pulseira fica fora deste repositório. O contrato com ele e os PDFs
da comunicação estão em [`Server/docs/`](Server/docs/).

## Em produção

O server está no ar em **<https://vitalwatchserver.onrender.com>** (Render, com
root `Server/`). Os dois apps já vêm apontados para ele.

**O plano gratuito do Render hiberna** depois de 15 minutos parado. A primeira
requisição depois disso leva uns 50 segundos, então se o login parecer travado,
é isso.

## Rodar

Server:

```fish
cd Server
npm install
cp .env.example .env     # Mongo local e os dois segredos JWT
npm run dev
```

Apps (precisam do JDK 21, porque o AGP 8.8 não aceita versões mais novas):

```fish
set -x JAVA_HOME /usr/lib/jvm/java-21-openjdk
cd App1    # ou App2
./gradlew assembleDebug
```
