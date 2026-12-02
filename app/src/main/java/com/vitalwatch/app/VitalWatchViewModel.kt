package com.vitalwatch.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vitalwatch.app.data.AppSettings
import com.vitalwatch.app.data.BackendClient
import com.vitalwatch.app.data.FonteGateway
import com.vitalwatch.app.data.FonteNtfy
import com.vitalwatch.app.data.GatewayClient
import com.vitalwatch.app.data.GatewayDiscovery
import com.vitalwatch.app.data.NtfyClient
import com.vitalwatch.app.data.NtfyMessage
import com.vitalwatch.app.data.Pulseira
import com.vitalwatch.app.data.Sessao
import com.vitalwatch.app.data.SessaoStore
import com.vitalwatch.app.data.SettingsStore
import com.vitalwatch.app.data.Telemetria
import com.vitalwatch.app.data.Textos
import com.vitalwatch.app.simulacao.Simulador
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

sealed interface Conexao {
    data object Parado : Conexao
    data object Conectando : Conexao
    data object Ok : Conexao
    data class Erro(val mensagem: String) : Conexao
}

/** Evento do diário da pulseira, carimbado com a hora do celular (a pulseira não tem relógio). */
data class RegistroEvento(val uid: Long, val deviceId: Int, val horaMs: Long, val titulo: String, val texto: String)

class VitalWatchViewModel(private val app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    var settings by mutableStateOf(store.load())
        private set

    // Gateway: fluxo ao vivo pelo WebSocket
    var gateway by mutableStateOf<Conexao>(Conexao.Conectando)
        private set
    var telemetria by mutableStateOf<Telemetria?>(null)
        private set
    var ultimoQuadro by mutableStateOf<Long?>(null)
        private set
    var pulseiras by mutableStateOf<List<Pulseira>>(emptyList())
        private set
    // A pulseira e o gateway guardam só os últimos 8 eventos; o histórico longo fica no app
    val historico = mutableStateListOf<RegistroEvento>()
    var enviando by mutableStateOf(false)
        private set
    var mensagemComando by mutableStateOf<String?>(null)
        private set

    // ntfy (avisos push)
    var ntfy by mutableStateOf<Conexao>(Conexao.Parado)
        private set
    val alertas = mutableStateListOf<NtfyMessage>()
    var naoLidos by mutableIntStateOf(0)
        private set

    // Backend (opcional: vazio em settings.backendUrl = desligado)
    private val sessaoStore = SessaoStore(app)
    var sessao by mutableStateOf<Sessao>(Sessao.Desligada)
        private set
    var pacientes by mutableStateOf<List<BackendClient.PacienteBackend>>(emptyList())
        private set
    /** O paciente que a aba do backend está mostrando. */
    var pacienteDoBackend by mutableStateOf<BackendClient.PacienteBackend?>(null)
        private set
    var carregandoBackend by mutableStateOf(false)
        private set
    var alertasDoBackend by mutableStateOf<List<BackendClient.AlertaBackend>>(emptyList())
        private set
    var historicoDoBackend by mutableStateOf<List<BackendClient.EventoBackend>>(emptyList())
        private set
    var mensagemBackend by mutableStateOf<String?>(null)
        private set
    /** Resumo do último repasse de telemetria, para a tela mostrar que está vivo. */
    var ultimoRepasse by mutableStateOf<String?>(null)
        private set

    /**
     * A pulseira no cadastro do servidor, aprendida ao entregar telemetria.
     *
     * Nula até o primeiro repasse dar certo. Enquanto for nula não há contra
     * quem mandar comando, e os botões ficam desligados - o que é honesto,
     * porque nesse ponto o servidor também ainda não conhece esta pulseira.
     */
    var pulseiraNoBackend by mutableStateOf<String?>(null)
        private set

    /**
     * O que o servidor mandou de volta no último repasse.
     *
     * Existe para o circuito ser VISÍVEL sem pulseira nenhuma: você aperta um
     * comando, ele sobe, e aparece aqui quando desce de volta. É a única
     * forma de testar o canal enquanto o firmware não lê o bloco.
     */
    var ultimaDescida by mutableStateOf<String?>(null)
        private set

    // Tela de configurações
    var procurando by mutableStateOf(false)
        private set
    var encontrados by mutableStateOf<List<GatewayDiscovery.Encontrado>>(emptyList())
        private set
    var mensagemConfig by mutableStateOf<String?>(null)
        private set

    private var aoVivoJob: Job? = null
    private var pulseirasJob: Job? = null
    private var ntfyJob: Job? = null
    private var backendJob: Job? = null
    private var repasseJob: Job? = null
    /**
     * Fila de frames esperando repasse.
     *
     * O WebSocket entrega 4 quadros por segundo; mandar um POST por quadro
     * seria 240 requests por minuto por pulseira, e o servidor amostra quase
     * todos. A fila junta o que chegou e envia em lote de poucos em poucos
     * segundos — que é também o formato que o buffer da pulseira vai usar.
     */
    private val filaDeRepasse = ArrayDeque<String>()
    private val fonte: FonteGateway = if (BuildConfig.SIMULADO) Simulador else GatewayClient
    private val ntfyClient: FonteNtfy = if (BuildConfig.SIMULADO) Simulador.ntfy else NtfyClient()
    private val ultimoSeq = mutableMapOf<Int, Int>()
    private var proximoUid = 0L
    private var alertasAvisados = emptySet<String>()

    init {
        iniciarGateway()
        iniciarNtfy()
        retomarSessao()
    }

    fun salvar(novas: AppSettings) {
        val trocouGateway = novas.gatewayUrl != settings.gatewayUrl
        val trocouBackend = novas.backendUrl != settings.backendUrl
        settings = novas
        store.save(novas)
        mensagemConfig = "Configurações salvas"
        if (trocouGateway) {
            telemetria = null
            ultimoQuadro = null
            iniciarGateway()
        }
        iniciarNtfy()
        if (trocouBackend) retomarSessao()
    }

    fun marcarAlertasLidos() {
        naoLidos = 0
    }

    fun limparAlertas() {
        alertas.clear()
        naoLidos = 0
    }

    fun procurarGateway() {
        if (procurando) return
        procurando = true
        mensagemConfig = "Procurando na rede…"
        viewModelScope.launch {
            encontrados = if (BuildConfig.SIMULADO) Simulador.procurarNaRede() else GatewayDiscovery.procurar(app)
            mensagemConfig = if (encontrados.isEmpty()) {
                "Nada encontrado. Confira se o celular está no mesmo Wi-Fi do gateway ou digite o IP."
            } else {
                "Toque em um item para usar o endereço e depois em Salvar."
            }
            procurando = false
        }
    }

    fun reconhecerAlertas() =
        comando(GatewayClient.Comando.RECONHECER, "Alertas reconhecidos. Em até 1 s eles somem da tela.")

    fun testar(comando: GatewayClient.Comando, nivelBeep: Int = 2) =
        comando(comando, "Teste enviado à pulseira.", nivelBeep)

    private fun comando(comando: GatewayClient.Comando, sucesso: String, nivelBeep: Int = 2) {
        if (enviando) return
        enviando = true
        mensagemComando = null
        viewModelScope.launch {
            mensagemComando = try {
                when (val codigo = fonte.enviar(settings.gatewayUrl, comando, nivelBeep)) {
                    in 200..299 -> sucesso
                    409 -> "Nenhuma pulseira no ar para receber o comando."
                    else -> "O gateway respondeu HTTP $codigo."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Falha ao enviar: ${GatewayClient.descreverErro(e)}"
            }
            enviando = false
            val mostrada = mensagemComando
            delay(6000)
            if (mensagemComando == mostrada) mensagemComando = null
        }
    }

    private fun iniciarGateway() {
        aoVivoJob?.cancel()
        pulseirasJob?.cancel()
        val url = settings.gatewayUrl
        gateway = Conexao.Conectando
        aoVivoJob = viewModelScope.launch {
            while (isActive) {
                try {
                    conectarAoVivo(url)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    gateway = Conexao.Erro(GatewayClient.descreverErro(e))
                }
                delay(3000)
            }
        }
        pulseirasJob = viewModelScope.launch {
            while (isActive) {
                // A pulseira em modo wifi não tem /api/bands: aí a lista fica vazia
                pulseiras = runCatching { fonte.pulseiras(url) }.getOrDefault(emptyList())
                delay(5000)
            }
        }
    }

    private suspend fun conectarAoVivo(url: String) = coroutineScope {
        var ultimaAtividade = System.currentTimeMillis()
        val coleta = launch {
            fonte.aoVivo(url).collect { ao ->
                ultimaAtividade = System.currentTimeMillis()
                when (ao) {
                    GatewayClient.Ao.Aberto -> gateway = Conexao.Ok
                    is GatewayClient.Ao.Quadro -> receber(ao.telemetria)
                }
            }
            gateway = Conexao.Erro("O gateway fechou a conexão")
        }
        // Sem pulseira no ar o gateway fica em silêncio. Se o silêncio for longo, reconecta,
        // porque o gateway pode ter sido desligado sem fechar o socket.
        val vigia = launch {
            while (true) {
                delay(5000)
                if (System.currentTimeMillis() - ultimaAtividade > 20_000) {
                    coleta.cancel()
                    break
                }
            }
        }
        coleta.join()
        vigia.cancel()
    }

    private fun receber(t: Telemetria) {
        telemetria = t
        ultimoQuadro = System.currentTimeMillis()
        registrarEventos(t)
        avisarAlertas(t)
        enfileirarParaRepasse(t)
    }

    private fun registrarEventos(t: Telemetria) {
        if (t.eventos.isEmpty()) return
        val maior = t.eventos.maxOf { it.seq }
        var ultimo = ultimoSeq[t.deviceId] ?: 0
        if (maior < ultimo) ultimo = 0 // a pulseira reiniciou e a numeração recomeçou
        val agora = System.currentTimeMillis()
        t.eventos.filter { it.seq > ultimo }.sortedBy { it.seq }.forEach { e ->
            val hora = agora - (t.timestampMs - e.tMs).coerceAtLeast(0)
            historico.add(0, RegistroEvento(proximoUid++, t.deviceId, hora, Textos.evento(e), e.texto))
        }
        ultimoSeq[t.deviceId] = maior
        while (historico.size > 200) historico.removeAt(historico.lastIndex)
    }

    // Com ntfy configurado o aviso chega por ele (funciona também fora de casa e com o app fechado)
    private fun avisarAlertas(t: Telemetria) {
        val ativos = t.alertas.filter { it.ativo }
        val chaves = ativos.associateBy { "${t.deviceId}:${it.id}:${it.sinceMs}" }
        if (settings.ntfyTopic.isBlank()) {
            val paciente = t.paciente.nome.ifBlank { t.deviceName }
            for ((chave, a) in chaves) {
                if (chave in alertasAvisados) continue
                Notifications.alerta(app, "${Textos.tituloAlerta(a)} - $paciente", Textos.detalheAlerta(a), chave.hashCode())
            }
        }
        alertasAvisados = chaves.keys
    }

    private fun iniciarNtfy() {
        ntfyJob?.cancel()
        ntfyClient.fechar()
        val s = settings
        if (s.ntfyTopic.isBlank()) {
            ntfy = Conexao.Parado
            return
        }
        val inicio = System.currentTimeMillis() / 1000
        ntfyJob = viewModelScope.launch {
            // Na primeira vez traz os avisos das últimas 12 h; depois continua do último recebido
            var desde = "12h"
            while (isActive) {
                ntfy = Conexao.Conectando
                try {
                    ntfyClient.assinar(s.ntfyServer, s.ntfyTopic, desde).collect { evento ->
                        when (evento) {
                            NtfyClient.Evento.Aberto -> ntfy = Conexao.Ok
                            is NtfyClient.Evento.Mensagem -> {
                                desde = evento.msg.id
                                receberAviso(evento.msg, inicio)
                            }
                        }
                    }
                    ntfy = Conexao.Erro("Conexão encerrada pelo servidor")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ntfy = Conexao.Erro(e.message ?: e.javaClass.simpleName)
                }
                delay(5000)
            }
        }
    }

    private val sufixoRepeticao = Regex("""\s*\(\d+/\d+\)\s*$""")

    private fun receberAviso(msg: NtfyMessage, inicio: Long) {
        if (alertas.any { it.id == msg.id }) return
        // O gateway manda cada alerta 3 vezes (0 s, 7 s e 14 s, com "(1/3)" no título): repetição não vira aviso novo
        val titulo = msg.title?.replace(sufixoRepeticao, "")
        if (alertas.any { it.title == titulo && abs(it.time - msg.time) <= 30 }) return
        alertas.add(0, msg.copy(title = titulo))
        // Mensagens antigas (do histórico do ntfy) entram na lista, mas não tocam notificação
        if (msg.time >= inicio) {
            naoLidos++
            Notifications.alerta(app, titulo ?: "VitalWatch", msg.message, msg.id.hashCode())
        }
    }

    // --- Backend ----------------------------------------------------------

    /**
     * Decide o estado da sessão na abertura e quando a URL do backend muda.
     *
     * Não valida o token contra o servidor aqui de propósito: o app tem de
     * abrir mesmo sem internet. Se o token estiver vencido, a primeira chamada
     * de verdade recebe 401 e [comSessao] renova sozinho.
     */
    private fun retomarSessao() {
        backendJob?.cancel()
        repasseJob?.cancel()
        pacientes = emptyList()
        pacienteDoBackend = null
        alertasDoBackend = emptyList()
        historicoDoBackend = emptyList()
        if (settings.backendUrl.isBlank()) {
            sessao = Sessao.Desligada
            return
        }
        val guardado = sessaoStore.carregar()
        if (guardado == null) {
            sessao = Sessao.Deslogado
            return
        }
        sessao = Sessao.Ativa(guardado.email, guardado.nome, guardado.papeis)
        iniciarBackend()
    }

    fun entrar(email: String, senha: String) {
        val url = settings.backendUrl
        if (url.isBlank()) {
            mensagemBackend = "Configure o endereço do backend antes de entrar."
            return
        }
        if (sessao is Sessao.Entrando) return
        sessao = Sessao.Entrando
        mensagemBackend = null
        viewModelScope.launch {
            try {
                val c = BackendClient.login(url, email.trim(), senha)
                sessaoStore.salvar(
                    SessaoStore.Guardado(c.accessToken, c.refreshToken, c.email, c.nome, c.papeis)
                )
                sessao = Sessao.Ativa(c.email, c.nome, c.papeis)
                mensagemBackend = "Conectado como ${c.nome.ifBlank { c.email }}"
                iniciarBackend()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // ACCOUNT_PENDING existe no backend para a tela não dizer
                // "senha incorreta" a quem só está esperando aprovação: vira
                // a tela de espera dedicada em vez de erro genérico.
                sessao = if (e is BackendClient.ErroApi && e.codigo == "ACCOUNT_PENDING") {
                    Sessao.PendenteAprovacao(email.trim(), "")
                } else {
                    Sessao.Erro(BackendClient.descreverErro(e))
                }
            }
        }
    }

    fun cadastrar(nome: String, email: String, senha: String, papel: String) {
        val url = settings.backendUrl
        if (url.isBlank()) {
            mensagemBackend = "Configure o endereço do backend antes de cadastrar."
            return
        }
        if (sessao is Sessao.Cadastrando) return
        sessao = Sessao.Cadastrando
        mensagemBackend = null
        viewModelScope.launch {
            try {
                when (val r = BackendClient.registrar(url, nome.trim(), email.trim(), senha, papel)) {
                    is BackendClient.ResultadoRegistro.Criado -> {
                        val c = r.credenciais
                        sessaoStore.salvar(
                            SessaoStore.Guardado(c.accessToken, c.refreshToken, c.email, c.nome, c.papeis)
                        )
                        sessao = Sessao.Ativa(c.email, c.nome, c.papeis)
                        mensagemBackend = "Conta criada. Bem-vindo(a), ${c.nome.ifBlank { c.email }}!"
                        iniciarBackend()
                    }
                    is BackendClient.ResultadoRegistro.Pendente -> {
                        sessao = Sessao.PendenteAprovacao(r.email, r.nome)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sessao = Sessao.Erro(BackendClient.descreverErro(e))
            }
        }
    }

    /** Sai de uma tela de espera/erro de volta para o login, sem tocar em tokens guardados. */
    fun voltarAoLogin() {
        sessao = if (settings.backendUrl.isBlank()) Sessao.Desligada else Sessao.Deslogado
    }

    fun sair() {
        val url = settings.backendUrl
        val guardado = sessaoStore.carregar()
        backendJob?.cancel()
        repasseJob?.cancel()
        sessaoStore.limpar()
        pacientes = emptyList()
        pacienteDoBackend = null
        alertasDoBackend = emptyList()
        historicoDoBackend = emptyList()
        ultimoRepasse = null
        sessao = if (url.isBlank()) Sessao.Desligada else Sessao.Deslogado
        mensagemBackend = "Sessão encerrada."
        if (guardado != null && url.isNotBlank()) {
            // Revoga o refresh token no servidor. Se falhar, a sessão local já
            // foi apagada de todo jeito: sair tem de funcionar offline.
            viewModelScope.launch {
                BackendClient.logout(url, guardado.refreshToken, guardado.accessToken)
            }
        }
    }

    fun selecionarPaciente(id: String) {
        pacienteDoBackend = pacientes.firstOrNull { it.id == id } ?: return
        atualizarDoBackend()
    }

    var careLinks by mutableStateOf<List<BackendClient.CareLinkBackend>>(emptyList())
    var carregandoCareLinks by mutableStateOf(false)
    var mensagemCareLinks by mutableStateOf<String?>(null)

    fun carregarCareLinks(pacienteId: String) {
        viewModelScope.launch {
            carregandoCareLinks = true
            try {
                careLinks = comSessao { BackendClient.careLinks(settings.backendUrl, it, pacienteId) } ?: careLinks
            } finally {
                carregandoCareLinks = false
            }
        }
    }

    fun convidarCuidador(pacienteId: String, email: String, relacao: String) {
        viewModelScope.launch {
            try {
                comSessao { BackendClient.convidarCuidador(settings.backendUrl, it, pacienteId, email, relacao) }
                mensagemCareLinks = "Convite enviado para $email."
                carregarCareLinks(pacienteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mensagemCareLinks = BackendClient.descreverErro(e)
            }
        }
    }

    fun revogarCuidador(pacienteId: String, careLinkId: String) {
        viewModelScope.launch {
            try {
                comSessao { BackendClient.revogarCuidador(settings.backendUrl, it, careLinkId) }
                carregarCareLinks(pacienteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mensagemCareLinks = BackendClient.descreverErro(e)
            }
        }
    }

    var dispositivoDoPaciente by mutableStateOf<BackendClient.DeviceBackend?>(null)
    var carregandoDispositivo by mutableStateOf(false)

    fun carregarDispositivo(deviceId: String) {
        viewModelScope.launch {
            carregandoDispositivo = true
            try {
                dispositivoDoPaciente = comSessao { BackendClient.dispositivo(settings.backendUrl, it, deviceId) }
            } finally {
                carregandoDispositivo = false
            }
        }
    }

    /**
     * Roda um pedido ao backend com o token guardado, renovando uma vez em 401.
     *
     * Feito aqui e não num `Authenticator` do OkHttp porque a API do
     * Authenticator é síncrona: ela exigiria um refresh bloqueante e um lugar
     * próprio para guardar o token, duplicando o que já mora aqui. Em troca,
     * toda chamada ao backend passa por este ponto.
     *
     * Devolve null quando não há sessão, em vez de lançar: quase todo chamador
     * é um loop de fundo, e "não está logado" não é erro.
     */
    private suspend fun <T> comSessao(bloco: suspend (String) -> T): T? {
        val url = settings.backendUrl
        if (url.isBlank()) return null
        val guardado = sessaoStore.carregar() ?: return null
        return try {
            bloco(guardado.accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendClient.ErroApi) {
            if (e.http != 401) throw e
            try {
                val (access, refresh) = BackendClient.refresh(url, guardado.refreshToken)
                sessaoStore.atualizarTokens(access, refresh)
                bloco(access)
            } catch (r: CancellationException) {
                throw r
            } catch (r: Exception) {
                // O refresh também caiu: a sessão morreu de verdade (vencida,
                // revogada, ou conta desativada). Pedir login é o único
                // caminho, e insistir só gastaria bateria.
                sessaoStore.limpar()
                sessao = Sessao.Deslogado
                mensagemBackend = "Sua sessão expirou. Entre de novo."
                null
            }
        }
    }

    private fun iniciarBackend() {
        backendJob?.cancel()
        backendJob = viewModelScope.launch {
            while (isActive) {
                atualizar()
                delay(30_000)
            }
        }
        iniciarRepasse()
    }

    fun atualizarDoBackend() {
        viewModelScope.launch { atualizar() }
    }

    private suspend fun atualizar() {
        if (sessao !is Sessao.Ativa) return
        carregandoBackend = true
        try {
            val lista = comSessao { BackendClient.pacientes(settings.backendUrl, it) }
            if (lista != null) {
                pacientes = lista
                // Com um paciente só, escolher é ruído: a enfermeira com vários
                // escolhe na tela, o familiar com um não precisa fazer nada.
                if (pacienteDoBackend == null || pacientes.none { it.id == pacienteDoBackend?.id }) {
                    pacienteDoBackend = lista.firstOrNull()
                }
            }
            val id = pacienteDoBackend?.id
            if (id != null) {
                comSessao { BackendClient.alertas(settings.backendUrl, it, id) }
                    ?.let { alertasDoBackend = it }
                comSessao { BackendClient.historico(settings.backendUrl, it, id) }
                    ?.let { historicoDoBackend = it }
            }
            mensagemBackend = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mensagemBackend = BackendClient.descreverErro(e)
        } finally {
            carregandoBackend = false
        }
    }

    /**
     * Reconhece o alerta nos DOIS lugares, e não em um ou outro.
     *
     * O gateway apaga a luz da pulseira mas não registra quem foi; o backend
     * registra quem atendeu e quando, mas não alcança a pulseira (não existe
     * canal de descida). Cada um faz metade.
     */
    /**
     * Atende um alerta nos dois mundos, que são duas coisas diferentes.
     *
     * O backend registra QUEM atendeu e arma a marca d'água que vai apagar a
     * luz pela nuvem - no ritmo da telemetria, e funciona de qualquer lugar.
     * O gateway apaga a luz AGORA, mas só se este celular estiver na mesma
     * rede, e não registra autoria nenhuma.
     *
     * Os dois são disparados de forma independente, cada um com seu try: o
     * sucesso de um não depende do outro. Estar fora da rede do gateway não
     * pode impedir o registro de quem atendeu, e o servidor fora do ar não
     * pode impedir a luz de apagar para quem está do lado do paciente.
     */
    fun reconhecerNoBackend(alertaId: String) {
        viewModelScope.launch {
            mensagemBackend = try {
                comSessao { BackendClient.reconhecer(settings.backendUrl, it, alertaId) }
                atualizar()
                "Alerta reconhecido. Ficou registrado quem atendeu."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BackendClient.descreverErro(e)
            }

            // Atalho pela LAN: apaga a luz na hora em vez de esperar o ciclo
            // de telemetria. Se falhar, não é erro - a marca d'água já está
            // armada no servidor e desce no próximo frame de qualquer jeito.
            val url = settings.gatewayUrl
            if (url.isNotBlank()) {
                try {
                    fonte.enviar(url, GatewayClient.Comando.RECONHECER)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Silêncio de propósito: ver acima.
                }
            }
        }
    }

    /**
     * Repassa ao backend os frames que chegaram do gateway.
     *
     * É o caminho que vale enquanto o ESP32 não fala com o servidor sozinho, e
     * é o mesmo caminho que o BLE vai usar quando existir. O limite é honesto:
     * só grava com o app aberto e na rede do gateway, então o histórico tem
     * buracos. Ver docs/contrato-firmware.md no backend.
     */
    private fun iniciarRepasse() {
        repasseJob?.cancel()
        synchronized(filaDeRepasse) { filaDeRepasse.clear() }
        repasseJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                val lote = synchronized(filaDeRepasse) {
                    val copia = filaDeRepasse.toList()
                    filaDeRepasse.clear()
                    copia
                }
                if (lote.isEmpty() || sessao !is Sessao.Ativa) continue
                try {
                    val r = comSessao {
                        BackendClient.enviarTelemetria(settings.backendUrl, it, lote)
                    } ?: continue
                    ultimoRepasse =
                        "${lote.size} frames enviados · ${r.gravadas} gravados, ${r.amostradas} amostrados"
                    if (r.pulseiraId.isNotBlank()) pulseiraNoBackend = r.pulseiraId
                    r.descida?.let {
                        ultimaDescida = descrever(it)
                        executarDescida(it)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Frames perdidos não voltam: a fila já foi limpa. É
                    // deliberado - reenfileirar faria a fila crescer sem teto
                    // com o servidor fora, e a pulseira é a dona do dado, não
                    // este app. Quando o ESP32 falar direto, o buffer dele é
                    // que garante a entrega.
                    ultimoRepasse = "Falha ao enviar: ${BackendClient.descreverErro(e)}"
                }
            }
        }
    }

    /** Em português, para a tela mostrar o que desceu. */
    private fun descrever(d: BackendClient.Descida): String {
        val partes = mutableListOf<String>()
        d.ack?.let { partes.add("reconhecer alertas até ${it.ateMs} ms") }
        for (c in d.comandos) {
            partes.add(if (c.arg != null) "${c.cmd} (nível ${c.arg})" else c.cmd)
        }
        return if (partes.isEmpty()) "nada" else partes.joinToString(" · ")
    }

    /**
     * Manda um comando para a pulseira PELO SERVIDOR.
     *
     * Diferente de [testar], que fala com o gateway na rede local: isto sobe
     * para a nuvem, fica guardado, e desce na resposta do próximo repasse de
     * telemetria - de qualquer lugar do mundo, e sem a pulseira precisar
     * manter conexão nenhuma.
     *
     * Em compensação não é instantâneo, e pode nunca chegar: se a pulseira
     * estiver desligada, o comando expira em 5 minutos. Por isso a mensagem
     * fala em "na fila", não em "enviado".
     */
    fun mandarComandoPeloServidor(cmd: String, arg: Int? = null) {
        val pulseira = pulseiraNoBackend
        if (pulseira == null) {
            mensagemBackend = "Ainda não sei qual pulseira é no servidor. Espere um repasse."
            return
        }
        viewModelScope.launch {
            mensagemBackend = try {
                comSessao {
                    BackendClient.enfileirarComando(settings.backendUrl, it, pulseira, cmd, arg)
                }
                "\"$cmd\" na fila. Desce no próximo repasse de telemetria."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BackendClient.descreverErro(e)
            }
        }
    }

    /**
     * Repassa ao gateway o que o servidor mandou para a pulseira.
     *
     * Este é o caminho que fecha o circuito HOJE, sem nenhuma mudança de
     * firmware: o celular já entrega a telemetria, já recebe a resposta, e o
     * gateway já aceita estes comandos. Enquanto a pulseira não aprender a
     * ler o bloco de descida sozinha, é o app que faz a ponte.
     *
     * A trava da banda não é paranoia. As rotas do gateway agem na "pulseira
     * em destaque" dele, e não há `?band=N` ainda (está pedido na seção 8.6
     * do contrato). Se a pulseira em destaque não for a que o comando
     * endereça, executar apagaria o alerta da pulseira ERRADA - o alerta de
     * um paciente sumindo porque o de outro foi atendido. Não executar é
     * ruim; executar na errada é perigoso.
     */
    private suspend fun executarDescida(d: BackendClient.Descida) {
        val url = settings.gatewayUrl
        if (url.isBlank()) return

        val aoVivo = telemetria
        if (aoVivo == null || aoVivo.deviceId != d.band) {
            ultimoRepasse = "Comando para a pulseira ${d.band} ignorado: não é a do gateway"
            return
        }

        try {
            if (d.ack != null) fonte.enviar(url, GatewayClient.Comando.RECONHECER)
            for (c in d.comandos) {
                when (c.code) {
                    2 -> fonte.enviar(url, GatewayClient.Comando.TESTE_PANICO)
                    3 -> fonte.enviar(url, GatewayClient.Comando.TESTE_QUEDA)
                    4 -> fonte.enviar(url, GatewayClient.Comando.TESTE_BEEP, c.arg ?: 2)
                    // Código que este app não conhece: ignorar em silêncio é
                    // o certo. O servidor pode ganhar comandos novos antes do
                    // app, e travar aqui transformaria isso em bug de campo.
                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // O gateway sumiu da rede. O servidor continua mandando a marca
            // d'água na próxima resposta, então isto se resolve sozinho
            // quando a rede voltar - não há nada a reenfileirar aqui.
            ultimoRepasse = "Comando não chegou ao gateway: ${GatewayClient.descreverErro(e)}"
        }
    }

    /** Teto na fila: 10 s de quadros conflatados, com folga. */
    private fun enfileirarParaRepasse(t: Telemetria) {
        if (t.cru.isBlank() || sessao !is Sessao.Ativa) return
        synchronized(filaDeRepasse) {
            filaDeRepasse.addLast(t.cru)
            while (filaDeRepasse.size > 120) filaDeRepasse.removeFirst()
        }
    }

    override fun onCleared() {
        ntfyClient.fechar()
    }
}
