# VitalWatch 2

Segunda opção de design do app Android do VitalWatch. Tem as mesmas funções do
[`App1/`](../App1/README.md), mas foi escrito do zero com outra proposta
visual. Fala com o mesmo server (`https://vitalwatchserver.onrender.com`), sem
nenhuma mudança nele.

O id é `app.vitalwatch.two` e o nome é "VitalWatch 2", então ele **instala ao
lado** do outro app.

## Proposta

- **Calmo e macio.** Fundo off-white quente, cartões bem arredondados com sombra
  difusa em vez de borda, e fonte Nunito em tamanho grande (corpo de 17sp). O
  vermelho é a única cor saturada e só aparece em emergência, num cartão que
  "respira".
- **Dock flutuante** em pílula, com 3 abas: Início, Alertas e Conta. Só a aba
  ativa mostra o rótulo, e o fundo sálvia desliza até ela. O sino mostra quantos
  alertas estão ativos. A dock some dentro da ficha de uma pessoa.
- **Frases em vez de rótulos.** "Está bem · andando", "Sem notícias há 12 min",
  "Queda · há 1 min".
- **Ações secundárias em folhas** que sobem de baixo: convidar, permissões,
  entregar pulseira, editar perfil, canal de alerta e endereço do servidor.

## Telas

| onde | o que tem |
| --- | --- |
| Entrada | boas-vindas, entrar, criar conta em 2 passos (família ou enfermagem), conta aguardando aprovação. Tocar 5× no coração troca o servidor |
| Início | alerta ativo no topo com "Atendi", um cartão por pessoa (estado, postura, bateria, visto há). Com uma pessoa só, vira um cartão grande. Atualiza a cada 10 s com o app aberto, e também ao puxar para baixo |
| Alertas | **Agora** (ativos, de todo mundo) e **Antes** (histórico agrupado por dia) |
| Conta | perfil, estado dos avisos no celular, exportar meus dados, servidor, sair |
| Ficha | segmentos **Agora · Histórico · Pessoas · Pulseira**: estado em blocos, linha do tempo, cuidadores e permissões, apito, entrega e devolução da pulseira. O sino do topo edita o canal ntfy (só para o dono do cadastro) |

Os avisos chegam por um serviço em primeiro plano que escuta, no ntfy, os canais
das pessoas em que a conta tem a permissão "receber alertas".

## Rodar

Precisa do JDK 21, porque o AGP 8.8 não aceita versões mais novas.

```fish
set -x JAVA_HOME /usr/lib/jvm/java-21-openjdk
./gradlew assembleDebug testDebugUnitTest
./gradlew installDebug        # aparelho conectado via adb
```

O APK sai em `app/build/outputs/apk/debug/VitalWatch2-debug.apk`.

## Código

```
app/src/main/java/app/vitalwatch/two/
  core/net        cliente HTTP (renova o token uma vez só, timeout de 70 s para o Render acordar)
  core/session    DataStore: tokens, usuário, servidor, canais ouvidos
  core/design     tema, Nunito, FloatingDock, cartões, folhas, segmentos
  data            Api (todas as rotas) e Board (retrato ao vivo, fonte do Início e do badge)
  domain          modelos e Words (as frases humanas)
  feature/        entry, home, alerts, account, patient, watch (ntfy)
```

A fonte Nunito é distribuída sob a SIL Open Font License
([`FONT-LICENSE-OFL.txt`](FONT-LICENSE-OFL.txt)).
