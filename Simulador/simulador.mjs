// Simulador de pulseira VitalWatch: serve a pagina e repassa as requisicoes ao server.
// O repasse existe por causa do CORS: o navegador nao deixa a pagina chamar o Render
// direto, mas aqui (Node) isso nao se aplica.
//
//   node simulador.mjs                          -> Render
//   node simulador.mjs --url http://localhost:3000
//   node simulador.mjs --port 9000

import http from 'node:http';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const arg = (name, fallback) => {
  const i = process.argv.indexOf(`--${name}`);
  return i > 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback;
};
const TARGET = arg('url', 'https://vitalwatchserver.onrender.com').replace(/\/+$/, '');
const PORT = Number(arg('port', '8787'));
const PAGE = join(dirname(fileURLToPath(import.meta.url)), 'index.html');

const readBody = (req) =>
  new Promise((resolve, reject) => {
    const chunks = [];
    req.on('data', (c) => chunks.push(c));
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });

const send = (res, status, type, body) => {
  res.writeHead(status, { 'Content-Type': type, 'Cache-Control': 'no-store' });
  res.end(body);
};

http
  .createServer(async (req, res) => {
    try {
      if (req.method === 'GET' && (req.url === '/' || req.url === '/index.html')) {
        return send(res, 200, 'text/html; charset=utf-8', await readFile(PAGE));
      }
      if (req.url === '/config') return send(res, 200, 'application/json', JSON.stringify({ target: TARGET }));

      if (req.url.startsWith('/proxy/')) {
        // A pagina recebe sempre 200 com um envelope: status, tempo, cabecalhos e corpo reais.
        const path = req.url.slice('/proxy'.length);
        const body = ['GET', 'HEAD'].includes(req.method) ? undefined : await readBody(req);
        const headers = {};
        if (req.headers['content-type']) headers['Content-Type'] = req.headers['content-type'];
        if (req.headers['authorization']) headers['Authorization'] = req.headers['authorization'];
        const started = performance.now();
        try {
          const r = await fetch(TARGET + path, { method: req.method, headers, body, signal: AbortSignal.timeout(75_000) });
          const text = await r.text();
          return send(res, 200, 'application/json', JSON.stringify({
            status: r.status,
            ms: Math.round(performance.now() - started),
            headers: Object.fromEntries(r.headers),
            body: text,
          }));
        } catch (e) {
          return send(res, 200, 'application/json', JSON.stringify({
            status: 0,
            ms: Math.round(performance.now() - started),
            error: e.name === 'TimeoutError' ? 'Tempo esgotado (75 s)' : `Sem conexao: ${e.cause?.code ?? e.message}`,
          }));
        }
      }
      send(res, 404, 'text/plain', 'Nao encontrado');
    } catch (e) {
      send(res, 500, 'text/plain', String(e));
    }
  })
  .listen(PORT, '127.0.0.1', () => {
    console.log(`Simulador de pulseira: http://localhost:${PORT}`);
    console.log(`Enviando para: ${TARGET}`);
  });
