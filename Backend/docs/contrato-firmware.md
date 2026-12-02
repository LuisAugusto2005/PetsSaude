# Contrato de ingestão: o que o firmware precisa fazer

Este documento é para a conversa com quem cuida do ESP32. Ele diz o que o
servidor espera, o que ele já aceita hoje, e os três pedidos que dependem do
firmware.

O transporte **não está decidido**: a pulseira pode falar por WiFi direto com o
servidor, ou por BLE com o celular, que repassa. O servidor foi construído para
não precisar escolher — a rota de ingestão aceita o mesmo frame pelos dois
caminhos, e receber o mesmo dado duas vezes não estraga nada.

---

## 1. O princípio: a pulseira sabe quem ELA é, não de quem ela é

A pulseira é do hospital e passa de paciente para paciente. Por isso **a
identidade do paciente não mora no aparelho.**

Quem responde _"de quem é este dado"_ é o servidor, pelo empréstimo aberto
(`DeviceAssignment`) no instante em que o dado chega. O carimbo é gravado em
cada leitura e nunca é reescrito: corrigir uma atribuição depois não muda o dono
do histórico já gravado.

Se a identidade do paciente morasse na NVS, toda troca de leito viraria
reconfiguração de firmware — e no dia em que alguém esquecesse, a queda de uma
paciente entraria no histórico da próxima.

Na NVS ficam **duas** coisas, e só:

```
device_id   identidade estável do aparelho
token       segredo que prova que é ele falando
```

---

## 2. Os três pedidos

### 2.1. `boot_id`: um contador de ligadas na NVS

**É o pedido mais importante, e o único que muda o formato do frame.**

A pulseira não tem relógio. `timestamp_ms`, `since_ms` e `t_ms` são uptime e
zeram a cada boot, e `events[].seq` recomeça em 0. Sem ancorar esses números a
uma ligada específica, duas quedas em ligadas diferentes podem ter `since_ms`
idêntico — e a segunda seria descartada como repetida.

O servidor hoje resolve isso por inferência: se o uptime vem **menor** que o
último visto, houve reboot. Funciona ao vivo. **Falha no buffer**, e o teste
`SEM boot_id, reentregar um lote antigo e indistinguivel de um reboot`
(`tests/ingest.test.ts`) demonstra a falha:

> Reenviar um lote bufferizado começa justamente com uptime menor que o último
> visto. O servidor lê isso como reboot, abre uma ligada nova, e as leituras
> entram **de novo** — agora com outro `bootAt`, fora do alcance do índice que
> impede duplicata. Dois frames reentregues viraram quatro leituras.

Com `boot_id`, a chave `{device_id, boot_id, uptime_ms}` é exata, a reentrega é
reconhecida, e a inferência por uptime vira só uma rede de segurança. O teste
`com boot_id, reentregar um lote inteiro sai como duplicada` prova o outro lado.

Pedido concreto:

- um `uint32` na NVS, incrementado **uma vez por boot**, antes de qualquer envio;
- enviado no frame como `boot_id`;
- precisa sobreviver a OTA; pode zerar num factory reset.

O servidor já aceita o campo. Enquanto não vier, ele usa a inferência.

### 2.2. `device_id`: hoje é o número da banda

**Já conferido no documento, não precisa confirmar:** a seção 6 traz
`"device_id":12` e a tabela de campos diz _"Número da pulseira e nome
(`VitalWatch<N>`)"_. É um **número**, não texto — e o app Kotlin confirma, lendo
o campo com `optInt`.

O servidor aceita os dois:

| no frame                         | casa com            | quando                                    |
| -------------------------------- | ------------------- | ----------------------------------------- |
| `"device_id": 12`                | `Device.bandNumber` | **é o que o firmware manda hoje**         |
| `"device_id": "vitalwatch-0012"` | `Device.deviceId`   | se um dia vier identificador alfanumérico |

A pergunta que **fica em aberto** é se vale migrar para um identificador
derivado do MAC de fábrica (efuse): estável entre reflashes, único sem
coordenação de numeração, de graça. O número da banda é atribuído por quem
monta, e dois lotes podem repetir. Não é urgente — o servidor já aceita a forma
em texto, e a troca não quebra nada.

Se vier em texto, o servidor amarra o aparelho ao primeiro valor que o token
apresentar; se depois chegar outro, recusa com **409** em vez de misturar
históricos.

### 2.3. Buffer offline preserva o uptime de origem

Se a pulseira guarda frames enquanto está sem rede, cada frame precisa carregar
o uptime **do momento da coleta**, não o do envio.

O servidor reconstrói o espaçamento a partir desses uptimes: quatro minutos de
coleta continuam quatro minutos no histórico, mesmo entregues todos de uma vez.
Se todos os frames vierem com o uptime do envio, uma hora de coleta vira um
ponto só no instante da reconexão.

Ordem importa: **o lote tem de vir em ordem cronológica.**

---

## 3. A credencial

|                              | como funciona                                                  | custo no firmware                          | quando serve                                                              |
| ---------------------------- | -------------------------------------------------------------- | ------------------------------------------ | ------------------------------------------------------------------------- |
| **A. só `bandNumber`**       | sem segredo                                                    | zero                                       | só em LAN confiável: na internet qualquer um posta como qualquer pulseira |
| **B. token por aparelho** ⭐ | string na NVS, `Authorization: Bearer`                         | baixo                                      | **é o que está implementado**                                             |
| **C. token + HMAC do corpo** | assina o payload; resiste a adulteração e replay mesmo sem TLS | médio (mbedTLS tem HMAC-SHA256)            | se houver trecho sem TLS                                                  |
| **D. mTLS**                  | certificado cliente por aparelho                               | alto: armazenar, renovar, RAM do handshake | ambiente hospitalar formal                                                |

O servidor implementa **B**. O token:

- tem a forma `vwd_` + 43 caracteres base64url (47 no total);
- é emitido por um admin em `POST /api/devices/:id/ingest-token`;
- **aparece uma única vez**, na resposta dessa chamada: o banco guarda só o
  SHA-256. Perder o valor significa emitir outro;
- emitir outro **rotaciona**: o anterior para de funcionar na hora. É assim que
  se tira de operação uma pulseira perdida sem apagar o aparelho e levar o
  histórico de empréstimo junto;
- `DELETE` na mesma rota revoga.

Guardar em base64url é de propósito: cabe em header HTTP e em NVS sem escape.

---

## 4. A chamada

O servidor está no ar em **`https://vitalwatchserver.onrender.com`**, e é esse o
host das chamadas abaixo.

Dois pontos que mudam o firmware:

- **O TLS termina no Render**, então a pulseira precisa do bundle de CA para
  falar HTTPS direto. Se não couber na flash ou na RAM do handshake, o caminho
  vira BLE e o TLS passa a ser problema do celular — é a pergunta 1 da seção 6,
  e ela decide o transporte.
- **O serviço hiberna** depois de 15 min sem tráfego, e a primeira requisição
  depois disso leva cerca de 50 s. O timeout do cliente HTTP precisa caber
  nisso, senão a pulseira conclui que o servidor caiu toda manhã e entra em
  retry sem motivo.

```http
POST /api/ingest/telemetry HTTP/1.1
Host: vitalwatchserver.onrender.com
Authorization: Bearer vwd_<token do aparelho>
Content-Type: application/json

{ "device_id": 12, "boot_id": 42, "timestamp_ms": 512400,
  "posture": { "id": "lying", "label": "deitado", "inclination": 85, "stable": true },
  "movement": { "class": "rest", "energy": 0.012, "tremor": false, "odd": false },
  "fall": { "detected": false, "simulated": false, "phase": 0, "count": 0 },
  "panic": { "active": false, "count": 0 },
  "network": { "link": "espnow", "mode": "STA", "ip": "192.168.0.13" },
  "gateway": { "name": "vitalwatchgateway", "channel": 10, "rssi": -58 },
  "alerts": [] }
```

Um lote é o mesmo corpo dentro de um array, em ordem cronológica, até 200
frames — mas o teto que chega primeiro é o **limite de 256 kB do corpo**.

Campos obrigatórios: `timestamp_ms`, e `device_id` quando quem envia é o
celular. Todo o resto é opcional, e **campo desconhecido não derruba o frame**:
uma versão nova de firmware pode acrescentar o que quiser sem quebrar nada.
`motion`, `sensors`, `free_heap`, `samples` e `buzzer` chegam e são ignorados.

Tipos que valem conferir, porque errá-los dá **400** no frame inteiro — e os dois
primeiros estavam errados no servidor até serem checados contra a seção 6:

| campo                 | tipo     | observação                                 |
| --------------------- | -------- | ------------------------------------------ |
| `device_id`           | número   | o número da banda. Texto também é aceito   |
| `fall.phase`          | número   | 0 nenhuma, 3 confirmada. **Não** é texto   |
| `posture.inclination` | número   | graus                                      |
| `alerts[].since_ms`   | número   | uptime, obrigatório quando há alerta       |
| `alerts[].active`     | booleano | obrigatório                                |
| `alerts[].id`         | texto    | só `panic`, `fall`, `tremor`, `odd_motion` |

O RSSI que o servidor guarda vem de `gateway.rssi` — é a qualidade do enlace
ESP-NOW, que é o que diz se a pulseira está sendo ouvida. `network` não traz
RSSI no frame real.

### Resposta

```json
{
  "bandNumber": 1,
  "patientId": "...",
  "ligadaAt": "...",
  "source": "direct",
  "recebidos": 30,
  "gravadas": 1,
  "duplicadas": 0,
  "amostradas": 29,
  "alertas": { "criados": 0, "atualizados": 0 }
}
```

**202**, não 201: o servidor aceitou o lote, mas o que ele guarda não é o que
chegou. `gravadas + duplicadas + amostradas = recebidos`, e qualquer uma das
três significa "pode limpar o buffer" — nenhuma é perda de dado.

### Amostragem: nem todo frame vira leitura

O firmware manda STATE a cada 2 s. Gravar tudo dá ~1,3 milhão de documentos por
mês **por pulseira**: oito pulseiras por 30 dias são 1.412 MB, contra os 512 MB
do plano gratuito do Atlas. Número medido.

A regra: **uma leitura por minuto, mais toda leitura em que algo mudou** —
postura, classe de movimento, queda, pânico, pior nível de alerta, ou ligada
nova. Período parado vira uma linha por minuto; o instante em que a paciente cai
é gravado exato.

**Alertas nunca são amostrados.** Perder a amostra de um segundo parado é
irrelevante; perder a ocorrência de uma queda não é. Por isso o firmware pode
continuar mandando a 2 s sem medo: o descarte acontece no servidor, depois de os
alertas serem processados.

### Erros, e o que fazer com cada um

| código            | significado                                              | o que o firmware deve fazer                          |
| ----------------- | -------------------------------------------------------- | ---------------------------------------------------- |
| **202**           | aceito                                                   | limpar o buffer entregue                             |
| **400**           | frame malformado, ou lote com aparelhos misturados       | **não reenviar**: reenviar não conserta. Sinalizar   |
| **401**           | token inválido ou revogado                               | **parar de enviar** e sinalizar. Insistir vira flood |
| **403**           | aparelho baixado (`retired`)                             | parar de enviar e sinalizar                          |
| **409**           | `device_id` do frame diferente do que o token representa | parar: é erro de provisionamento, não de rede        |
| **429**           | acima de 300 requests/min                                | agrupar em lote e esperar                            |
| **5xx** / timeout | servidor fora                                            | **bufferizar e tentar de novo**, com backoff         |

Só 429 e 5xx merecem retentativa. A diferença importa: um 401 em laço fechado
derruba a cota do aparelho e enche o log.

---

## 5. O caminho BLE

Se a pulseira falar BLE com o celular, o celular chama a **mesma rota**, com o
access token do cuidador em vez do token de aparelho. Nesse caso:

- o frame **precisa** ter `device_id`: é a única pista de qual pulseira é;
- o celular tem de repassar o frame **cru**, sem reinterpretar — o servidor
  precisa do mesmo JSON nos dois caminhos;
- exige vínculo ativo com o paciente, sem exigir `manageDevice`: o caso
  principal é o familiar em casa, e exigir essa permissão mataria justamente o
  cenário que o BLE existe para atender;
- a leitura fica marcada com `source: "app"` e `deliveredBy: <usuário>`. Dado
  repassado fica assinado.

Receber o mesmo frame pelos dois caminhos é esperado e inofensivo: o teste
`o mesmo frame pelo ESP e pelo celular converge no mesmo documento` garante que
sai um documento só, e que quem chegou primeiro fica.

---

## 6. Perguntas para a conversa

1. O ESP32-C3 tem RAM e flash para o handshake TLS até o Render, com o bundle de
   CA? Se não, o caminho vira BLE → celular, e o TLS passa a ser problema do app.
2. Onde o token mora na NVS (namespace e chave)? Sobrevive a OTA? A um factory
   reset?
3. Como o token é provisionado? O portal cativo já existe (`POST /api/setup`,
   `mode: "setup"` no frame) — dá para entregar o token por ali, ou é pré-gravado
   por unidade?
4. Quantos frames a pulseira guarda offline, e em que ordem reenvia?
5. O `device_id` de hoje é derivado do MAC? É estável entre reflashes?
6. Dá para incluir `boot_id`? É o único pedido que muda o frame.

---

## 7. O que ainda não existe

- **~~Canal de descida.~~** Existe agora, e está na seção 8. O que falta é a
  parte do firmware.
- **Notificação pelo servidor.** O fan-out 3×@0/7/14 s é do firmware, via ntfy.
  O servidor sabe quem deveria receber (`permissions.receiveAlerts`), mas não
  envia nada.

---

## 8. Canal de descida: comandos do servidor para a pulseira

Esta seção é nova. O servidor já implementa tudo que está aqui do lado dele; o
que falta é a parte do firmware.

### 8.1. A ideia: a resposta do POST é o canal

A pulseira não pode manter conexão aberta — ela já gasta 40 mA e dura 8 horas,
e o documento de bateria nomeia o rádio como principal culpado. Então o canal
de descida **não é uma conexão nova**: é a resposta do `POST /api/ingest/telemetry`
que ela já faz.

Custo de energia: **zero**. A pulseira escuta exatamente quando já estava
transmitindo. E funciona igual nas duas topologias — se quem posta é a pulseira
por WiFi, é ela que recebe; se é o gateway, é ele; se é o celular por BLE, é o
celular que recebe e repassa. O servidor não precisa saber qual.

### 8.2. O formato

A resposta continua **202** e ganha um campo. Campo novo em resposta não quebra
parser nenhum.

```json
{
  "gravadas": 1,
  "duplicadas": 0,
  "amostradas": 29,
  "alertas": { "criados": 0, "atualizados": 0 },

  "descida": {
    "band": 12,
    "ack": { "boot_id": 42, "until_ms": 512400 },
    "config": { "version": 7, "fall_sensitivity": 3, "sample_interval_ms": 2000 },
    "commands": [{ "nonce": "k3Jd9xQ2", "cmd": "beep", "code": 4, "arg": 2 }]
  }
}
```

`descida` é **omitido quando não há nada**, que é o caso comum a cada 2 s. Cada
bloco interno também é omitido quando vazio.

### 8.3. `ack` é estado, não evento

```json
"ack": { "boot_id": 42, "until_ms": 512400 }
```

Significa: **destrave todo alerta latched (`panic`, `fall`) cujo `since_ms` seja
menor ou igual a `until_ms`.**

É uma marca d'água, não uma lista de ocorrências, e a razão é o próprio
firmware: o comando que existe é `ACK_ALERTS`, que reconhece todos de uma vez e
limpa a lista. Não existe "reconheça esta ocorrência". Uma lista seria uma
precisão que o aparelho não sabe executar.

Três regras:

- **Confira o `boot_id`.** Se não casar com o seu, **ignore o bloco inteiro**. É
  a proteção contra destravar o alerta errado depois de um reboot.
- **Vem repetido** a cada resposta, enquanto o servidor não vir o alerta
  apagado. Reprocessar é inofensivo e é justamente o mecanismo de recuperação de
  resposta perdida. **Não trate como evento.**
- A confirmação é o frame seguinte: quando o alerta sair de `alerts[]` ou vier
  `active:false`, o servidor para de mandar sozinho.

### 8.4. `config` é estado, com versão

```json
"config": { "version": 7, "fall_sensitivity": 3, "sample_interval_ms": 2000 }
```

Aplique e **guarde a versão na NVS**. A partir daí, mande `config_version: 7` em
todo frame. Enquanto o servidor não vir esse eco, continua mandando; quando
igualar, para. Sem fila e sem confirmação explícita.

**Os nomes dos campos de limiar ainda precisam ser combinados.** Os que estão aí
são palpite nosso — nos digam quais limiares existem de verdade no firmware e
trocamos.

### 8.5. `commands` é fila, entregue uma vez

```json
"commands": [ { "nonce": "k3Jd9xQ2", "cmd": "beep", "code": 4, "arg": 2 } ]
```

- **Chaveie por `code`, nunca por `cmd`.** O nome é para humano ler em log. A
  alocação de códigos continua sendo de vocês; nós só repetimos o que está
  documentado e **nunca inventamos código**.
- `nonce` é o mesmo campo que o quadro CMD já carrega. Mesmo nonce duas vezes =
  executar uma vez, que é o que vocês já fazem.
- Hoje o servidor só emite `beep` (4), `test_panic` (2) e `test_fall` (3).
- Vale 5 minutos. Depois disso o servidor descarta, e um beep que não chegou não
  deve tocar quando a pulseira sair do bolso.

### 8.6. Os pedidos, em ordem de importância

**1. O conflito entre economia de bateria e o canal de descida.** Este é o
pedido que importa, e ele não é sobre HTTP.

A etapa 1 do roteiro de bateria — _"rádio ligado apenas nos envios"_, que levaria
de 8 h para 5–7 dias — **elimina a janela de escuta de 40 ms a cada 200 ms**. É
dessa janela que o canal CMD depende hoje. A etapa 2 (dormir enquanto o paciente
está parado) piora: "parado" é exatamente o estado logo depois de uma queda,
quando alguém está tentando apagar o alerta.

Os dois documentos não se falam, e ninguém reconciliou isso. O pedido é um só:

> **Quando a etapa 1 entrar, o gateway deve responder ao `STATE` da pulseira com
> o quadro `CMD` dentro da mesma janela de vigília** — em vez de falar quando
> quer e torcer para ela estar ouvindo.

Note que é a mesma ideia do piggyback HTTP, um salto abaixo. A arquitetura fica
uniforme: quem envia, recebe na resposta. A economia de bateria força essa
mudança de qualquer jeito — melhor desenhá-la de propósito agora do que
descobrir na etapa 1 que o ack parou de funcionar.

**2. `boot_id` deixou de ser importante e virou bloqueante.** Já era o pedido 2.1
por causa da ingestão. Agora é também o único identificador de ligada que
servidor e pulseira compartilham: sem ele, "estes alertas estão reconhecidos"
não é expressável sem risco de destravar o pânico errado depois de um reboot.

**3. Ler o bloco `descida` da resposta.** Hoje a pulseira pode estar descartando
o corpo da resposta. Ler exige buffer.

**4. `config_version` no frame.** Sem o eco, a reconciliação de limiares é cega e
o servidor reenvia para sempre.

**5. `?band=N` na API local do gateway.** Hoje `/api/alerts/ack` e `/api/test/*`
agem só na "pulseira em destaque". Com duas pulseiras no ar, não há como
reconhecer o alerta da pulseira 7 se a 12 estiver em destaque. Vocês ofereceram
isso no documento (_"é só pedir que fazemos no firmware"_) — estamos pedindo.

Melhor ainda que quatro rotas: **uma rota genérica** `POST /api/cmd?band=7` com
`code`, `arg` e `nonce` no corpo. Aí o celular repassa o bloco de descida sem
tabela de tradução, e comando novo não exige app novo.

**6. Um POST por pulseira.** Não agreguem bandas diferentes no mesmo POST. O
servidor já recusa lote misturado com 400, e isso mantém a descida sem
ambiguidade.

### 8.7. Perguntas para a conversa

1. Depois da etapa 1 de bateria, de quanto em quanto tempo a pulseira envia? Esse
   número vira a latência do ack, e precisa caber numa promessa ("o alerta apaga
   em até N segundos").
2. A pulseira em modo `wifi` tem RAM e flash para o handshake TLS até o Render —
   **e para bufferizar a resposta?**
3. O `nonce` do quadro CMD é de que largura? Sobrevive a reboot?
4. `TEST_PANIC` marca o alerta como simulado em algum campo? `fall.simulated`
   existe e o servidor já guarda; **`panic` não tem equivalente**. Sem isso, um
   pânico de teste disparado de longe entra no prontuário indistinguível de um
   real. É o nosso maior incômodo com expor os testes pela nuvem.
5. O que a pulseira faz com um `code` desconhecido? Deve ignorar em silêncio, não
   travar nem reiniciar.
