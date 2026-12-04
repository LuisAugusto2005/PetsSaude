# Simulador de pulseira

    node simulador.mjs            # envia para o Render
    node simulador.mjs --url http://localhost:3000

Abra http://localhost:8787.

1. **+ nova** pulseira: número + token `vwd_...` (painel /admin → Pulseiras → Abrir → Emitir token).
2. Escolha um modelo na Coleção (Queda, Pânico, Lote, Erros…), edite o JSON se quiser e **Enviar** (Ctrl+Enter).
3. "O que a pulseira faria" mostra o ack (destrava queda/pânico), os comandos (bip) e a config que o server mandou de volta.

O mini servidor existe só por causa do CORS: o navegador não deixa a página falar
direto com o Render, então o Node repassa. Tudo fica salvo no localStorage do navegador.
