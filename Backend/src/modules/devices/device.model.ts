import { Schema, model, type HydratedDocument, type InferSchemaType } from 'mongoose';
import { DEVICE_STATUSES, LINK_MODES } from '../../shared/types.js';

/**
 * A pulseira como entidade propria, independente de paciente.
 *
 * Os documentos do projeto deixam claro que a pulseira e do hospital e passa
 * de paciente para paciente (emprestimo, devolucao na alta, higienizacao).
 * Por isso NAO existe patientId aqui: o vinculo vive em DeviceAssignment,
 * com intervalo de validade. Guardar o paciente dentro do Device faria a
 * queda de um aparecer no historico do proximo.
 */
const deviceSchema = new Schema(
  {
    /**
     * O <N> de 1 a 9999 do firmware. E ele que gera a identidade toda:
     * AP "VitalWatch12", nome BLE "VitalWatch12", mDNS vitalwatch12.local.
     */
    bandNumber: { type: Number, required: true, unique: true, min: 1, max: 9999 },
    /** O device_id que vem na telemetria. */
    deviceId: { type: String, trim: true, maxlength: 64, default: null },
    deviceName: { type: String, trim: true, maxlength: 64 },
    firmware: { type: String, trim: true, maxlength: 32 },
    linkMode: { type: String, enum: LINK_MODES, default: 'espnow' },
    status: { type: String, enum: DEVICE_STATUSES, default: 'available' },

    /** Ultimo estado conhecido, atualizado pela ingestao (etapa futura). */
    batteryPct: { type: Number, min: 0, max: 100, default: null },
    rssi: { type: Number, default: null },
    /**
     * Carimbo do SERVIDOR. A pulseira nao tem relogio: os campos
     * timestamp_ms / since_ms / t_ms do firmware sao uptime e zeram no
     * reboot, logo nao servem como hora.
     */
    lastSeenAt: { type: Date, default: null },

    /**
     * Ultimo uptime recebido, e o inicio da ligada atual da pulseira.
     *
     * Substituem a colecao BootSession. A ingestao compara o uptimeMs que
     * chegou com lastUptimeMs: se veio MENOR, a pulseira rebootou, e
     * currentBootAt passa a ser a hora atual do servidor. Esse carimbo vai
     * para cada Reading e Alert gravado.
     *
     * Existe porque a pulseira nao tem relogio: timestamp_ms, since_ms e t_ms
     * sao uptime e zeram no reboot, e events[].seq reinicia em 0. Sem ancorar
     * esses numeros a uma ligada, duas quedas em ligadas diferentes podem ter
     * since_ms identico - e a segunda seria descartada como duplicata.
     *
     * E a mesma deteccao que o app ja faz em
     * VitalWatchViewModel.registrarEventos (maior < ultimo), agora no servidor.
     */
    lastUptimeMs: { type: Number, min: 0, default: null },
    currentBootAt: { type: Date, default: null },
    /**
     * boot_id da ligada atual, quando o firmware manda esse campo.
     *
     * Com ele a deteccao de reboot deixa de ser inferencia: boot_id diferente
     * do guardado e uma ligada nova, mesmo que o uptime tenha subido. E o que
     * faz um lote bufferizado entregue depois de um reboot cair na ligada
     * certa, em vez de ser misturado com a atual.
     */
    currentBootId: { type: Number, min: 0, default: null },

    /**
     * Resumo da ULTIMA leitura gravada, usado pela amostragem.
     *
     * Mora aqui, e nao numa consulta a colecao Reading, porque a decisao
     * acontece a cada frame (a cada 2 s por pulseira) e ja existe uma escrita
     * no Device nesse mesmo caminho - lastSeenAt, lastUptimeMs, bateria. Ler
     * a ultima leitura do banco a cada frame seria uma consulta a mais por
     * amostra descartada, que e justamente o caso comum.
     */
    lastSample: {
      at: { type: Date, default: null },
      /** Ligada a que a ultima amostra pertence. Ver devoGravar. */
      bootAt: { type: Date, default: null },
      postureId: { type: String, default: null },
      movementClass: { type: String, default: null },
      fallDetected: { type: Boolean, default: null },
      panicActive: { type: Boolean, default: null },
      alertWorst: { type: String, default: null },
    },

    /**
     * O que o servidor QUER que a pulseira faca.
     *
     * Tudo acima e RELATADO pela pulseira; daqui para baixo e INTENCAO nossa.
     * A separacao importa: o relatado nunca e escrito por um humano, e o
     * desejado nunca e escrito pela ingestao. Misturar os dois e como um
     * termostato que sobrescreve a temperatura pedida com a temperatura lida.
     *
     * A pulseira nao recebe isto por uma conexao aberta - ela nao tem bateria
     * para manter uma. Ela recebe na RESPOSTA do proprio POST de telemetria,
     * que ela ja faz. Custo de energia: zero.
     */
    desired: {
      /**
       * Ate onde os alertas latched ja foram atendidos, NESTA ligada.
       *
       * panic e fall ficam acesos no firmware ate serem reconhecidos.
       * Reconhecer no app hoje registra quem atendeu mas nao apaga a luz,
       * porque nao havia caminho de volta.
       *
       * E uma MARCA D'AGUA, nao uma lista de ocorrencias, e a razao e o
       * firmware: o comando que existe na pulseira e ACK_ALERTS, que
       * reconhece TODOS os alertas de uma vez e limpa a lista (secao 4 do
       * VitalWatch_Comunicacao.pdf). Nao ha comando "reconheca esta
       * ocorrencia". Uma lista de ocorrencias seria uma precisao que o
       * aparelho nao sabe executar.
       *
       * Semantica: destrave todo alerta latched com since_ms <= untilUptimeMs.
       * Monotona - reconhecer uma ocorrencia mais antiga nunca abaixa a
       * marca, senao um alerta ja atendido voltaria a acender.
       *
       * Vale SO para a ligada em bootAt/bootId. Um reboot ja destrava tudo
       * sozinho, e uma marca herdada da ligada anterior destravaria em
       * silencio o primeiro panico da ligada nova. Por isso e zerada quando a
       * ligada muda.
       */
      ack: {
        bootAt: { type: Date, default: null },
        /** O boot_id que a pulseira entende. Nulo ate o firmware mandar. */
        bootId: { type: Number, min: 0, default: null },
        untilUptimeMs: { type: Number, min: 0, default: null },
        setAt: { type: Date, default: null },
        setBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
      },

      /**
       * Limiares de deteccao, que hoje sao fixos no firmware.
       *
       * version incrementa a cada mudanca. A pulseira devolve a versao que
       * esta aplicando em cada frame (reportedConfigVersion); enquanto as
       * duas diferirem, o servidor reenvia. Quando igualam, para. E isso que
       * faz a config se curar sozinha depois de uma resposta perdida, sem
       * fila e sem confirmacao explicita.
       *
       * Os NOMES destes campos ainda precisam ser combinados com quem cuida
       * do firmware - estao no contrato como pedido, nao como fato.
       */
      config: {
        version: { type: Number, min: 0, default: 0 },
        fallSensitivity: { type: Number, min: 1, max: 5, default: null },
        tremorSensitivity: { type: Number, min: 1, max: 5, default: null },
        sampleIntervalMs: { type: Number, min: 500, max: 60_000, default: null },
        updatedAt: { type: Date, default: null },
        updatedBy: { type: Schema.Types.ObjectId, ref: 'User', default: null },
      },
    },

    /**
     * A versao de config que a pulseira diz estar aplicando.
     *
     * Fica fora de desired porque e relatado, nao desejado. E a unica metade
     * da reconciliacao que a pulseira escreve.
     */
    reportedConfigVersion: { type: Number, min: 0, default: null },

    /**
     * SHA-256 do token de ingestao do aparelho, nunca o token em si - mesma
     * logica da senha e do refresh token: se o banco vazar, o que vazou nao
     * abre nada.
     *
     * select: false para nao sair em nenhuma resposta por descuido: as rotas
     * de device devolvem o documento inteiro com toJSON.
     *
     * Nulo significa que a pulseira nao pode ingerir sozinha. Isso e o padrao:
     * o token e emitido por um admin quando o aparelho vai para campo.
     */
    ingestTokenHash: { type: String, default: null, select: false },
    ingestTokenCreatedAt: { type: Date, default: null },

    /** Instituicao dona do aparelho, para o cenario de emprestimo. */
    ownerOrg: { type: String, trim: true, maxlength: 120 },
    notes: { type: String, trim: true, maxlength: 1000 },
  },
  {
    timestamps: true,
    toJSON: {
      transform(_doc, ret: Record<string, unknown>) {
        ret.id = ret._id;
        delete ret._id;
        delete ret.__v;
        return ret;
      },
    },
  },
);

deviceSchema.index(
  { deviceId: 1 },
  { unique: true, partialFilterExpression: { deviceId: { $type: 'string' } } },
);
deviceSchema.index({ status: 1 });
// Busca do aparelho pelo token em cada frame ingerido: precisa ser por indice.
// Unico para que dois aparelhos nunca compartilhem credencial.
deviceSchema.index(
  { ingestTokenHash: 1 },
  { unique: true, partialFilterExpression: { ingestTokenHash: { $type: 'string' } } },
);

export type DeviceDoc = HydratedDocument<InferSchemaType<typeof deviceSchema>>;
export const Device = model('Device', deviceSchema);
