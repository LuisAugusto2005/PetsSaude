# VitalWatch Android

App para família e enfermagem acompanharem quem usa a pulseira. Kotlin + Jetpack Compose, pacote `app.vitalwatch`, Android 8.0+ (minSdk 26).

```bash
# JDK 17 ou 21 (o Gradle 8.10 não roda no JDK 27)
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew assembleDebug        # build/outputs/apk/debug/VitalWatch-debug.apk
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew testDebugUnitTest
```

## Telas

- **Entrada**: login, cadastro (família entra na hora; enfermagem espera aprovação), conta pendente, endereço do servidor.
- **Início**: um cartão por paciente com o estado ao vivo (alerta em andamento, pulseira sem sinal, postura e movimento, bateria). Quem precisa de atenção aparece primeiro. Atualiza a cada 10 s com a tela aberta.
- **Alertas**: os que precisam de atenção, depois os recentes, com o botão **Atendi** para quem tem permissão.
- **Pacientes**: lista e ficha do paciente com quatro abas: Agora, Histórico, Cuidadores (vincular, remover, permissões, tópico de alertas) e Pulseira (colocar, bipar, retirar).
- **Conta**: notificações, perfil e sair.

## Notificações

O gateway publica cada alerta num tópico do [ntfy](https://ntfy.sh). O app busca no servidor os tópicos dos pacientes em que você recebe alertas e um serviço em primeiro plano os escuta, inclusive com o app fechado. Queda e pânico tocam como alerta de alta prioridade.

## Arquitetura

- `data/`: `ApiClient` (OkHttp, renovação de token única entre chamadas simultâneas, timeout de 70 s pelo cold start do Render), `Repository` (todas as rotas), `SessionStore` (DataStore) e os modelos.
- `ui/MainViewModel`: estado compartilhado pelas abas (pacientes, status, alertas). `ui/patients/PatientViewModel`: a ficha.
- `notifications/`: canais e o `AlertListenerService`.
- `src/test/resources/fixtures`: respostas reais do server; `ContractTest` garante que o app continua lendo a API.
