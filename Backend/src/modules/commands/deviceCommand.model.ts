import { Schema, model, type HydratedDocument, type InferSchemaType } from 'mongoose';
import { CODIGOS_PONTUAIS, NOMES_DE_COMANDO, VALIDADE_DO_COMANDO_MS } from '../../shared/types.js';

/**
 * Um comando pontual esperando para descer ate a pulseira.
 *
 * Existe em oposicao a Device.desired, e a diferenca e de SEMANTICA, nao de
 * implementacao:
 *
 *   - desired e estado. "Este alerta esta reconhecido" continua verdade
 *     depois de entregue, e entregar de novo nao faz mal. Nao precisa de
 *     fila: o servidor publica, a pulseira reconcilia.
 *   - isto aqui e acao. "Toque o buzzer" precisa acontecer UMA vez. Entregar
 *     de novo e um apito a mais no pulso de um paciente.
 *
 * Tentar forcar os dois no mesmo mecanismo da errado nas duas pontas: ou o
 * ack vira uma fila que precisa de confirmacao que nao existe, ou o beep vira
 * estado e toca para sempre.
 */
const deviceCommandSchema = new Schema(
  {
    deviceId: { type: Schema.Types.ObjectId, ref: 'Device', required: true, index: true },

    /**
     * O nome e para humano ler em log e tela; o CODIGO e o que vai para a
     * pulseira, da tabela da secao 4 do VitalWatch_Comunicacao.pdf.
     *
     * Pedido explicito no contrato: o firmware chaveia por `code`, nunca por
     * `cmd`. A alocacao de codigos continua sendo da equipe de firmware - nos
     * so repetimos o que ela documentou, e nunca inventamos codigo novo.
     */
    cmd: { type: String, enum: NOMES_DE_COMANDO, required: true },
    code: { type: Number, enum: CODIGOS_PONTUAIS, required: true },
    /** Argumento do comando. Hoje so o TEST_BEEP usa: nivel de 1 a 4. */
    arg: { type: Number, min: 0, max: 255, default: null },

    /**
     * Gerado pelo servidor, entregue a pulseira, e e o MESMO campo nonce que
     * o quadro ESP-NOW CMD ja carrega hoje.
     *
     * E por isso que a idempotencia atravessa a cadeia inteira sem nada novo:
     * o firmware ja sabe descartar um nonce repetido, porque o gateway ja
     * repete o comando ate 20 vezes para vencer a janela de escuta de 40 ms a
     * cada 200 ms do radio.
     */
    nonce: { type: String, required: true, unique: true },

    status: {
      type: String,
      enum: ['pending', 'sent', 'expired'],
      default: 'pending',
      index: true,
    },

    createdBy: { type: Schema.Types.ObjectId, ref: 'User', required: true },
    sentAt: { type: Date, default: null },
    /**
     * Quantas vezes foi entregue. Nao ha confirmacao possivel para um beep -
     * ele nao deixa rastro na telemetria -, entao entregamos uma vez e
     * paramos, e o nonce cobre o caso de a resposta ter se perdido no
     * caminho.
     */
    attempts: { type: Number, min: 0, default: 0 },

    /**
     * TTL do Mongo: o documento some sozinho depois disto.
     *
     * Serve para dois casos ao mesmo tempo: o comando que foi entregue e nao
     * interessa mais, e o que nunca chegou porque a pulseira estava
     * desligada. Nos dois, guardar nao ajuda ninguem.
     */
    expiresAt: {
      type: Date,
      required: true,
      default: () => new Date(Date.now() + VALIDADE_DO_COMANDO_MS),
    },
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

/** A busca de cada frame ingerido: pendentes de um aparelho. Por indice. */
deviceCommandSchema.index({ deviceId: 1, status: 1, createdAt: 1 });
/** TTL. expireAfterSeconds 0 = expira na hora marcada em expiresAt. */
deviceCommandSchema.index({ expiresAt: 1 }, { expireAfterSeconds: 0 });

export type DeviceCommandDoc = HydratedDocument<InferSchemaType<typeof deviceCommandSchema>>;
export const DeviceCommand = model('DeviceCommand', deviceCommandSchema);
