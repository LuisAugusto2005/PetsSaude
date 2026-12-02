'use strict';

// --- Estado e sessão ----------------------------------------------------

const estado = {
  accessToken: sessionStorage.getItem('vw_access') || null,
  refreshToken: sessionStorage.getItem('vw_refresh') || null,
  usuario: JSON.parse(sessionStorage.getItem('vw_usuario') || 'null'),
};

function salvarSessao() {
  if (estado.accessToken) sessionStorage.setItem('vw_access', estado.accessToken);
  if (estado.refreshToken) sessionStorage.setItem('vw_refresh', estado.refreshToken);
  if (estado.usuario) sessionStorage.setItem('vw_usuario', JSON.stringify(estado.usuario));
}

function limparSessao() {
  estado.accessToken = null;
  estado.refreshToken = null;
  estado.usuario = null;
  sessionStorage.clear();
}

// --- Cliente HTTP ---------------------------------------------------------

class ErroApi extends Error {
  constructor(http, codigo, mensagem) {
    super(mensagem);
    this.http = http;
    this.codigo = codigo;
  }
}

async function chamar(method, path, body, semAuth) {
  const headers = { 'Content-Type': 'application/json' };
  if (!semAuth && estado.accessToken) headers.Authorization = 'Bearer ' + estado.accessToken;
  const resposta = await fetch(path, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const texto = await resposta.text();
  const json = texto ? JSON.parse(texto) : {};
  if (!resposta.ok) {
    throw new ErroApi(resposta.status, json?.erro?.codigo, json?.erro?.mensagem || `HTTP ${resposta.status}`);
  }
  return json;
}

/** Chama com o token atual; se vier 401, tenta renovar uma vez antes de desistir. */
async function api(method, path, body) {
  try {
    return await chamar(method, path, body, false);
  } catch (e) {
    if (e instanceof ErroApi && e.http === 401 && estado.refreshToken) {
      try {
        const r = await chamar('POST', '/api/auth/refresh', { refreshToken: estado.refreshToken }, true);
        estado.accessToken = r.accessToken;
        estado.refreshToken = r.refreshToken;
        salvarSessao();
        return await chamar(method, path, body, false);
      } catch {
        sair();
      }
    }
    throw e;
  }
}

// --- Login / logout --------------------------------------------------------

async function entrar(email, senha) {
  const r = await chamar('POST', '/api/auth/login', { email, password: senha }, true);
  if (!r.usuario.roles.includes('admin')) {
    throw new ErroApi(403, 'NOT_ADMIN', 'Esta conta não tem o papel admin.');
  }
  estado.accessToken = r.accessToken;
  estado.refreshToken = r.refreshToken;
  estado.usuario = r.usuario;
  salvarSessao();
}

function sair() {
  limparSessao();
  mostrarTela();
}

// --- Navegação de telas/abas ------------------------------------------------

function mostrarTela() {
  const logado = !!estado.accessToken && !!estado.usuario;
  document.getElementById('login-screen').hidden = logado;
  document.getElementById('app').hidden = !logado;
  if (logado) {
    document.getElementById('quem-sou').textContent =
      `${estado.usuario.name || estado.usuario.email} · admin`;
    trocarAba('usuarios');
  }
}

function trocarAba(nome) {
  for (const btn of document.querySelectorAll('.tabs button')) {
    btn.classList.toggle('ativa', btn.dataset.tab === nome);
  }
  for (const sec of document.querySelectorAll('main > section')) {
    sec.hidden = sec.id !== `tab-${nome}`;
  }
  if (nome === 'usuarios') carregarUsuarios();
  if (nome === 'pacientes') carregarPacientes();
  if (nome === 'dispositivos') carregarDispositivos();
}

function escapeHtml(s) {
  return String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function formatarData(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleString('pt-BR');
}

// --- Usuários ---------------------------------------------------------------

async function carregarUsuarios() {
  const status = document.getElementById('filtro-status').value;
  const q = document.getElementById('filtro-busca').value.trim();
  const params = new URLSearchParams({ limit: '100' });
  if (status) params.set('status', status);
  if (q) params.set('q', q);
  const corpo = document.getElementById('lista-usuarios');
  corpo.innerHTML = '<tr><td colspan="5" class="muted">Carregando…</td></tr>';
  try {
    const r = await api('GET', `/api/users?${params}`);
    renderUsuarios(r.itens);
  } catch (e) {
    corpo.innerHTML = `<tr><td colspan="5" class="erro">${escapeHtml(e.message)}</td></tr>`;
  }
}

function renderUsuarios(itens) {
  const corpo = document.getElementById('lista-usuarios');
  if (itens.length === 0) {
    corpo.innerHTML = '<tr><td colspan="5" class="muted">Nenhum usuário encontrado.</td></tr>';
    return;
  }
  corpo.innerHTML = itens.map((u) => {
    const souEu = u.id === estado.usuario.id;
    const podeAprovar = u.status !== 'active';
    const podeDesativar = u.status === 'active' && !souEu;
    return `
      <tr>
        <td>${escapeHtml(u.name)}${souEu ? ' <span class="muted">(você)</span>' : ''}</td>
        <td>${escapeHtml(u.email)}</td>
        <td>${u.roles.join(', ')}</td>
        <td><span class="badge ${u.status}">${rotuloStatusUsuario(u.status)}</span></td>
        <td class="acoes">
          ${podeAprovar ? `<button data-aprovar="${u.id}">Aprovar</button>` : ''}
          ${podeDesativar ? `<button data-desativar="${u.id}" class="danger">Desativar</button>` : ''}
        </td>
      </tr>`;
  }).join('');

  corpo.querySelectorAll('[data-aprovar]').forEach((btn) => {
    btn.addEventListener('click', () => aprovarOuDesativar(btn.dataset.aprovar, 'approve'));
  });
  corpo.querySelectorAll('[data-desativar]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (confirm('Desativar esta conta? Os tokens dela são revogados imediatamente.')) {
        aprovarOuDesativar(btn.dataset.desativar, 'disable');
      }
    });
  });
}

function rotuloStatusUsuario(s) {
  return { pending: 'Pendente', active: 'Ativo', disabled: 'Desativado' }[s] || s;
}

async function aprovarOuDesativar(id, acao) {
  try {
    await api('POST', `/api/users/${id}/${acao}`);
    carregarUsuarios();
  } catch (e) {
    alert(e.message);
  }
}

// --- Pacientes ---------------------------------------------------------------

async function carregarPacientes() {
  const corpo = document.getElementById('lista-pacientes');
  corpo.innerHTML = '<tr><td colspan="4" class="muted">Carregando…</td></tr>';
  try {
    const r = await api('GET', '/api/patients?limit=100&includeInactive=true');
    renderPacientes(r.itens);
  } catch (e) {
    corpo.innerHTML = `<tr><td colspan="4" class="erro">${escapeHtml(e.message)}</td></tr>`;
  }
}

function renderPacientes(itens) {
  const corpo = document.getElementById('lista-pacientes');
  if (itens.length === 0) {
    corpo.innerHTML = '<tr><td colspan="4" class="muted">Nenhum paciente cadastrado.</td></tr>';
    return;
  }
  corpo.innerHTML = itens.map((p) => `
    <tr>
      <td>${escapeHtml(p.name)}</td>
      <td><span class="badge ${p.isActive ? 'active' : 'disabled'}">${p.isActive ? 'Ativo' : 'Inativo'}</span></td>
      <td>${formatarData(p.createdAt)}</td>
      <td><button data-abrir-paciente="${p.id}">Cuidadores</button></td>
    </tr>`).join('');

  corpo.querySelectorAll('[data-abrir-paciente]').forEach((btn) => {
    btn.addEventListener('click', () => abrirDetalhePaciente(btn.dataset.abrirPaciente));
  });
}

document.getElementById('form-novo-paciente').addEventListener('submit', async (ev) => {
  ev.preventDefault();
  const nome = document.getElementById('novo-paciente-nome').value.trim();
  const msg = document.getElementById('pacientes-msg');
  msg.innerHTML = '';
  try {
    await api('POST', '/api/patients', { name: nome });
    document.getElementById('novo-paciente-nome').value = '';
    msg.innerHTML = '<div class="msg">Paciente cadastrado.</div>';
    carregarPacientes();
  } catch (e) {
    msg.innerHTML = `<div class="erro">${escapeHtml(e.message)}</div>`;
  }
});

async function abrirDetalhePaciente(id) {
  const painel = document.getElementById('detalhe-paciente');
  painel.innerHTML = '<div class="detalhe muted">Carregando cuidadores…</div>';
  try {
    const [paciente, links] = await Promise.all([
      api('GET', `/api/patients/${id}`),
      api('GET', `/api/patients/${id}/carelinks?includeRevoked=true`),
    ]);
    renderDetalhePaciente(id, paciente, links.itens);
  } catch (e) {
    painel.innerHTML = `<div class="detalhe erro">${escapeHtml(e.message)}</div>`;
  }
}

function renderDetalhePaciente(patientId, paciente, links) {
  const painel = document.getElementById('detalhe-paciente');
  const linhas = links.map((l) => `
    <tr>
      <td>${escapeHtml(l.cuidador?.nome || l.cuidador?.email || '—')}</td>
      <td>${escapeHtml(l.relation)}${l.isOwner ? ' · dono' : ''}</td>
      <td><span class="badge ${l.status === 'active' ? 'active' : 'disabled'}">${l.status}</span></td>
      <td>${l.status === 'active' && !l.isOwner ? `<button data-revogar="${l.id}" class="danger">Revogar</button>` : ''}</td>
    </tr>`).join('') || '<tr><td colspan="4" class="muted">Nenhum cuidador vinculado ainda.</td></tr>';

  painel.innerHTML = `
    <div class="detalhe">
      <button class="fechar" data-fechar>Fechar</button>
      <h3>${escapeHtml(paciente.name)} · cuidadores</h3>
      <form class="linha" id="form-convidar">
        <input type="email" id="convite-email" placeholder="E-mail do cuidador" required style="flex:1">
        <select id="convite-relacao">
          <option value="responsavel">Cuidador/família</option>
          <option value="enfermagem">Enfermagem</option>
        </select>
        <button type="submit" class="primary">Convidar</button>
      </form>
      <div id="convite-msg"></div>
      <table>
        <thead><tr><th>Cuidador</th><th>Relação</th><th>Status</th><th></th></tr></thead>
        <tbody>${linhas}</tbody>
      </table>
    </div>`;

  painel.querySelector('[data-fechar]').addEventListener('click', () => { painel.innerHTML = ''; });
  painel.querySelectorAll('[data-revogar]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      if (!confirm('Revogar este vínculo?')) return;
      try {
        await api('DELETE', `/api/carelinks/${btn.dataset.revogar}`);
        abrirDetalhePaciente(patientId);
      } catch (e) {
        alert(e.message);
      }
    });
  });
  painel.querySelector('#form-convidar').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const email = document.getElementById('convite-email').value.trim();
    const relacao = document.getElementById('convite-relacao').value;
    const msg = document.getElementById('convite-msg');
    try {
      await api('POST', `/api/patients/${patientId}/carelinks`, { caregiverEmail: email, relation: relacao });
      msg.innerHTML = '<div class="msg">Convite criado.</div>';
      abrirDetalhePaciente(patientId);
    } catch (e) {
      msg.innerHTML = `<div class="erro">${escapeHtml(e.message)}</div>`;
    }
  });
}

// --- Dispositivos ---------------------------------------------------------------

async function carregarDispositivos() {
  const corpo = document.getElementById('lista-dispositivos');
  corpo.innerHTML = '<tr><td colspan="5" class="muted">Carregando…</td></tr>';
  try {
    const r = await api('GET', '/api/devices?limit=100');
    renderDispositivos(r.itens);
  } catch (e) {
    corpo.innerHTML = `<tr><td colspan="5" class="erro">${escapeHtml(e.message)}</td></tr>`;
  }
}

function renderDispositivos(itens) {
  const corpo = document.getElementById('lista-dispositivos');
  if (itens.length === 0) {
    corpo.innerHTML = '<tr><td colspan="5" class="muted">Nenhum dispositivo cadastrado.</td></tr>';
    return;
  }
  corpo.innerHTML = itens.map((d) => `
    <tr>
      <td>${escapeHtml(d.deviceName || `Pulseira nº ${d.bandNumber}`)}</td>
      <td><span class="badge ${d.status}">${d.status}</span></td>
      <td>${d.pacienteAtual ? escapeHtml(d.pacienteAtual.nome) : '—'}</td>
      <td>${d.batteryPct != null ? d.batteryPct + '%' : '—'}</td>
      <td><button data-abrir-device="${d.id}">Gerenciar</button></td>
    </tr>`).join('');

  corpo.querySelectorAll('[data-abrir-device]').forEach((btn) => {
    btn.addEventListener('click', () => abrirDetalheDispositivo(btn.dataset.abrirDevice));
  });
}

document.getElementById('form-novo-dispositivo').addEventListener('submit', async (ev) => {
  ev.preventDefault();
  const banda = Number(document.getElementById('novo-device-banda').value);
  const nome = document.getElementById('novo-device-nome').value.trim();
  const msg = document.getElementById('dispositivos-msg');
  msg.innerHTML = '';
  try {
    const body = { bandNumber: banda };
    if (nome) body.deviceName = nome;
    await api('POST', '/api/devices', body);
    document.getElementById('novo-device-banda').value = '';
    document.getElementById('novo-device-nome').value = '';
    msg.innerHTML = '<div class="msg">Dispositivo cadastrado.</div>';
    carregarDispositivos();
  } catch (e) {
    msg.innerHTML = `<div class="erro">${escapeHtml(e.message)}</div>`;
  }
});

async function abrirDetalheDispositivo(id) {
  const painel = document.getElementById('detalhe-dispositivo');
  painel.innerHTML = '<div class="detalhe muted">Carregando…</div>';
  try {
    const d = await api('GET', `/api/devices/${id}`);
    renderDetalheDispositivo(d);
  } catch (e) {
    painel.innerHTML = `<div class="detalhe erro">${escapeHtml(e.message)}</div>`;
  }
}

function renderDetalheDispositivo(d) {
  const painel = document.getElementById('detalhe-dispositivo');
  const atribuido = d.status === 'assigned';
  painel.innerHTML = `
    <div class="detalhe">
      <button class="fechar" data-fechar>Fechar</button>
      <h3>${escapeHtml(d.deviceName || `Pulseira nº ${d.bandNumber}`)}</h3>
      <p class="muted">Firmware ${escapeHtml(d.firmware || '—')} · ${d.rssi != null ? d.rssi + ' dBm' : 'sem sinal'} · visto por último ${formatarData(d.lastSeenAt)}</p>

      ${atribuido ? `
        <form class="linha" id="form-liberar">
          <label><input type="checkbox" id="liberar-revoga"> revogar cuidadores responsáveis ao liberar</label>
          <button type="submit" class="danger">Liberar pulseira</button>
        </form>
      ` : `
        <form class="linha" id="form-atribuir">
          <input type="text" id="atribuir-patient-id" placeholder="ID do paciente" required style="flex:1">
          <button type="submit" class="primary">Atribuir a um paciente</button>
        </form>
      `}
      <div id="device-acao-msg"></div>
    </div>`;

  painel.querySelector('[data-fechar]').addEventListener('click', () => { painel.innerHTML = ''; });

  const formAtribuir = painel.querySelector('#form-atribuir');
  if (formAtribuir) {
    formAtribuir.addEventListener('submit', async (ev) => {
      ev.preventDefault();
      const patientId = document.getElementById('atribuir-patient-id').value.trim();
      const msg = document.getElementById('device-acao-msg');
      try {
        await api('POST', `/api/devices/${d.id}/assign`, { patientId });
        abrirDetalheDispositivo(d.id);
        carregarDispositivos();
      } catch (e) {
        msg.innerHTML = `<div class="erro">${escapeHtml(e.message)}</div>`;
      }
    });
  }

  const formLiberar = painel.querySelector('#form-liberar');
  if (formLiberar) {
    formLiberar.addEventListener('submit', async (ev) => {
      ev.preventDefault();
      const revoga = document.getElementById('liberar-revoga').checked;
      const msg = document.getElementById('device-acao-msg');
      try {
        await api('POST', `/api/devices/${d.id}/release`, { revokeResponsaveis: revoga });
        abrirDetalheDispositivo(d.id);
        carregarDispositivos();
      } catch (e) {
        msg.innerHTML = `<div class="erro">${escapeHtml(e.message)}</div>`;
      }
    });
  }
}

// --- Ligações iniciais ---------------------------------------------------------------

document.getElementById('form-login').addEventListener('submit', async (ev) => {
  ev.preventDefault();
  const email = document.getElementById('login-email').value.trim();
  const senha = document.getElementById('login-senha').value;
  const erro = document.getElementById('login-erro');
  erro.textContent = '';
  try {
    await entrar(email, senha);
    mostrarTela();
  } catch (e) {
    erro.textContent = e.message;
  }
});

document.getElementById('btn-sair').addEventListener('click', sair);

document.getElementById('form-filtro-usuarios').addEventListener('submit', (ev) => {
  ev.preventDefault();
  carregarUsuarios();
});

document.querySelectorAll('.tabs button').forEach((btn) => {
  btn.addEventListener('click', () => trocarAba(btn.dataset.tab));
});

mostrarTela();
