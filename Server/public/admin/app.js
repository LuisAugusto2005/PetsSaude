'use strict';

const $ = (id) => document.getElementById(id);
const session = JSON.parse(sessionStorage.getItem('vw-admin') || 'null') || {};

function saveSession(s) {
  Object.assign(session, s);
  sessionStorage.setItem('vw-admin', JSON.stringify(session));
}
function clearSession() {
  for (const k of Object.keys(session)) delete session[k];
  sessionStorage.removeItem('vw-admin');
}

function esc(v) {
  return String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
}
function when(iso) {
  return iso ? new Date(iso).toLocaleString('pt-BR') : '—';
}
function toast(msg, isError = false) {
  const t = $('toast');
  t.textContent = msg;
  t.className = isError ? 'error' : '';
  t.style.display = 'block';
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => (t.style.display = 'none'), 4000);
}

class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function raw(method, path, body, token) {
  const res = await fetch(path, {
    method,
    headers: {
      ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (res.status === 204) return null;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(res.status, data.error?.code, data.error?.message || `Erro ${res.status}`);
  return data;
}

// Uma renovacao por vez: chamadas paralelas que tomam 401 esperam a mesma promessa,
// em vez de gastar o mesmo refresh token duas vezes.
let refreshing = null;
function refreshTokens() {
  refreshing ??= raw('POST', '/api/auth/refresh', { refreshToken: session.refreshToken })
    .then((t) => saveSession({ accessToken: t.accessToken, refreshToken: t.refreshToken }))
    .finally(() => (refreshing = null));
  return refreshing;
}

async function api(method, path, body) {
  try {
    return await raw(method, path, body, session.accessToken);
  } catch (err) {
    if (!(err instanceof ApiError) || err.status !== 401 || !session.refreshToken) throw err;
    try {
      await refreshTokens();
    } catch {
      logout();
      throw err;
    }
    return raw(method, path, body, session.accessToken);
  }
}

async function run(fn, okMsg) {
  try {
    const r = await fn();
    if (okMsg) toast(okMsg);
    return r;
  } catch (err) {
    toast(err.message, true);
    return undefined;
  }
}

// ---------- sessao ----------

async function login(email, password) {
  const r = await raw('POST', '/api/auth/admin-login', { email, password });
  saveSession({ accessToken: r.accessToken, refreshToken: r.refreshToken, user: r.user });
  if (r.created) toast('Conta de administrador criada. Use esta senha nos próximos acessos.');
}

function logout() {
  if (session.refreshToken) {
    raw('POST', '/api/auth/logout', { refreshToken: session.refreshToken }, session.accessToken).catch(() => {});
  }
  clearSession();
  render();
}

function render() {
  const logged = Boolean(session.accessToken);
  $('login').hidden = logged;
  $('app').hidden = !logged;
  if (logged) {
    $('whoami').textContent = session.user?.name ?? '';
    showTab(currentTab);
  }
}

let currentTab = 'users';
function showTab(name) {
  currentTab = name;
  for (const b of document.querySelectorAll('nav.tabs button')) b.setAttribute('aria-selected', String(b.dataset.tab === name));
  for (const t of ['users', 'patients', 'devices']) $(`tab-${t}`).hidden = t !== name;
  ({ users: loadUsers, patients: loadPatients, devices: loadDevices })[name]();
  // O detalhe aberto pode ter ficado velho (mudancas feitas pelo app nesse meio tempo).
  if (name === 'devices' && $('device-detail').innerHTML && $('device-detail').dataset.id) openDevice($('device-detail').dataset.id);
  if (name === 'patients' && $('patient-detail').innerHTML && $('patient-detail').dataset.id) openPatient($('patient-detail').dataset.id);
}

// ---------- contas ----------

const ROLE_LABEL = { admin: 'admin', enfermagem: 'enfermagem', responsavel: 'família' };
const STATUS_LABEL = { pending: 'aguardando', active: 'ativa', disabled: 'desativada' };

async function loadUsers() {
  const params = new URLSearchParams({ pageSize: '100' });
  if ($('users-status').value) params.set('status', $('users-status').value);
  if ($('users-q').value.trim()) params.set('q', $('users-q').value.trim());
  const data = await run(() => api('GET', `/api/users?${params}`));
  if (!data) return;
  const me = session.user?.id;
  $('users-body').innerHTML =
    data.items
      .map((u) => {
        const isAdmin = u.roles.includes('admin');
        const actions = [];
        if (u.status !== 'active') actions.push(`<button class="primary" data-act="approve" data-id="${esc(u.id)}">Aprovar</button>`);
        if (u.status !== 'disabled' && u.id !== me) actions.push(`<button class="danger" data-act="disable" data-id="${esc(u.id)}">Desativar</button>`);
        if (u.status === 'active' && u.id !== me) {
          actions.push(`<button data-act="${isAdmin ? 'unadmin' : 'admin'}" data-id="${esc(u.id)}">${isAdmin ? 'Tirar admin' : 'Tornar admin'}</button>`);
        }
        return `<tr>
          <td>${esc(u.name)}</td><td>${esc(u.email)}</td>
          <td>${u.roles.map((r) => esc(ROLE_LABEL[r] ?? r)).join(', ')}</td>
          <td><span class="badge ${esc(u.status)}">${esc(STATUS_LABEL[u.status] ?? u.status)}</span></td>
          <td class="actions">${actions.join('')}</td></tr>`;
      })
      .join('') || '<tr><td colspan="5" class="muted">Nenhuma conta.</td></tr>';
  usersById = new Map(data.items.map((u) => [u.id, u]));
}
let usersById = new Map();

$('users-body').addEventListener('click', async (e) => {
  const b = e.target.closest('button[data-act]');
  if (!b) return;
  const { act, id } = b.dataset;
  const u = usersById.get(id);
  if (act === 'approve') await run(() => api('POST', `/api/users/${id}/approve`), 'Conta aprovada');
  if (act === 'disable' && confirm(`Desativar ${u.name}? A pessoa perde o acesso na hora.`)) {
    await run(() => api('POST', `/api/users/${id}/disable`), 'Conta desativada');
  }
  if (act === 'admin' && confirm(`Tornar ${u.name} administrador?`)) {
    await run(() => api('PUT', `/api/users/${id}/roles`, { roles: [...u.roles, 'admin'] }), 'Agora é admin');
  }
  if (act === 'unadmin') {
    const roles = u.roles.filter((r) => r !== 'admin');
    if (!roles.length) return toast('A conta precisa de outro papel antes de deixar de ser admin.', true);
    await run(() => api('PUT', `/api/users/${id}/roles`, { roles }), 'Papel de admin removido');
  }
  loadUsers();
});

// ---------- pacientes ----------

async function loadPatients() {
  const data = await run(() => api('GET', '/api/patients?pageSize=100&includeInactive=true'));
  if (!data) return;
  $('patients-body').innerHTML =
    data.items
      .map(
        (p) => `<tr>
          <td>${esc(p.name)}</td>
          <td><span class="badge ${p.isActive ? '' : 'inactive'}">${p.isActive ? 'ativo' : 'inativo'}</span></td>
          <td>${p.ntfyTopic ? `<code>${esc(p.ntfyTopic)}</code>` : '<span class="muted">—</span>'}</td>
          <td><button class="link" data-open="${esc(p.id)}">Abrir</button></td></tr>`,
      )
      .join('') || '<tr><td colspan="4" class="muted">Nenhum paciente.</td></tr>';
}

$('patient-create').addEventListener('submit', async (e) => {
  e.preventDefault();
  const p = await run(() => api('POST', '/api/patients', { name: $('patient-name').value.trim() }), 'Paciente cadastrado');
  if (!p) return;
  $('patient-name').value = '';
  await loadPatients();
  openPatient(p.id);
});

$('patients-body').addEventListener('click', (e) => {
  const b = e.target.closest('button[data-open]');
  if (b) openPatient(b.dataset.open);
});

const RELATION_LABEL = { enfermagem: 'enfermagem', responsavel: 'família' };

async function openPatient(id) {
  const [p, links] = await Promise.all([
    run(() => api('GET', `/api/patients/${id}`)),
    run(() => api('GET', `/api/patients/${id}/carelinks?includeRevoked=true`)),
  ]);
  if (!p || !links) return;
  const hasOwner = links.items.some((l) => l.isOwner && l.status === 'active');
  $('patient-detail').dataset.id = id;
  $('patient-detail').innerHTML = `<div class="detail">
    <h3>${esc(p.name)} <button class="link" data-close>fechar</button></h3>
    <form class="row" id="patient-edit">
      <input id="edit-name" value="${esc(p.name)}" minlength="2" required>
      <input id="edit-topic" value="${esc(p.ntfyTopic ?? '')}" placeholder="Tópico ntfy do gateway" pattern="[A-Za-z0-9_-]{1,64}">
      <label><input type="checkbox" id="edit-active" ${p.isActive ? 'checked' : ''}> ativo</label>
      <button type="submit">Salvar</button>
    </form>
    <p class="muted">O tópico ntfy é o mesmo configurado no portal do gateway que atende este paciente. Use um nome difícil de adivinhar: quem souber o tópico lê os alertas.</p>
    <h3>Cuidadores</h3>
    <table><thead><tr><th>Pessoa</th><th>Vínculo</th><th>Status</th><th></th></tr></thead><tbody>
    ${
      links.items
        .map(
          (l) => `<tr>
            <td>${esc(l.caregiver.name)}<br><span class="muted">${esc(l.caregiver.email ?? '')}</span></td>
            <td>${esc(RELATION_LABEL[l.relation])}${l.isOwner ? ' · <strong>dono</strong>' : ''}</td>
            <td><span class="badge ${l.status === 'active' ? '' : 'disabled'}">${l.status === 'active' ? 'ativo' : 'revogado'}</span></td>
            <td>${l.status === 'active' && !l.isOwner ? `<button class="danger" data-revoke="${esc(l.id)}">Revogar</button>` : ''}</td></tr>`,
        )
        .join('') || '<tr><td colspan="4" class="muted">Ninguém vinculado.</td></tr>'
    }
    </tbody></table>
    <form class="row" id="invite" style="margin-top:12px">
      <input type="email" id="invite-email" placeholder="E-mail da pessoa" required style="flex:1">
      <select id="invite-relation"><option value="enfermagem">Enfermagem</option><option value="responsavel">Família</option></select>
      ${hasOwner ? '' : '<label><input type="checkbox" id="invite-owner" checked> dono do paciente</label>'}
      <button class="primary" type="submit">Vincular</button>
    </form>
  </div>`;

  $('patient-edit').addEventListener('submit', async (e) => {
    e.preventDefault();
    const ok = await run(
      () =>
        api('PATCH', `/api/patients/${id}`, {
          name: $('edit-name').value.trim(),
          ntfyTopic: $('edit-topic').value.trim() || null,
          isActive: $('edit-active').checked,
        }),
      'Paciente atualizado',
    );
    if (ok) loadPatients();
  });
  $('invite').addEventListener('submit', async (e) => {
    e.preventDefault();
    const relation = $('invite-relation').value;
    const owner = $('invite-owner')?.checked && relation === 'enfermagem';
    const ok = await run(
      () => api('POST', `/api/patients/${id}/carelinks`, { caregiverEmail: $('invite-email').value.trim(), relation, makeOwner: owner || undefined }),
      'Vínculo criado',
    );
    if (ok) openPatient(id);
  });
}

$('patient-detail').addEventListener('click', async (e) => {
  if (e.target.closest('[data-close]')) $('patient-detail').innerHTML = '';
  const r = e.target.closest('button[data-revoke]');
  if (r && confirm('Revogar este vínculo?')) {
    await run(() => api('DELETE', `/api/carelinks/${r.dataset.revoke}`), 'Vínculo revogado');
    openPatient($('patient-detail').dataset.id);
  }
});

// ---------- pulseiras ----------

const DEVICE_LABEL = { available: 'livre', assigned: 'em uso', maintenance: 'manutenção', retired: 'baixada' };

async function loadDevices() {
  const data = await run(() => api('GET', '/api/devices'));
  if (!data) return;
  $('devices-body').innerHTML =
    data.items
      .map(
        (d) => `<tr>
          <td><strong>${esc(d.bandNumber)}</strong> ${d.deviceName ? `<span class="muted">${esc(d.deviceName)}</span>` : ''}</td>
          <td><span class="badge ${esc(d.status)}">${esc(DEVICE_LABEL[d.status] ?? d.status)}</span></td>
          <td>${d.currentPatient ? esc(d.currentPatient.name) : '<span class="muted">—</span>'}</td>
          <td>${when(d.lastSeenAt)}${d.batteryPct != null ? ` · ${esc(d.batteryPct)}%` : ''}</td>
          <td><button class="link" data-open="${esc(d.id)}">Abrir</button></td></tr>`,
      )
      .join('') || '<tr><td colspan="5" class="muted">Nenhuma pulseira.</td></tr>';
}

$('device-create').addEventListener('submit', async (e) => {
  e.preventDefault();
  const body = { bandNumber: Number($('device-band').value) };
  if ($('device-name').value.trim()) body.deviceName = $('device-name').value.trim();
  const d = await run(() => api('POST', '/api/devices', body), 'Pulseira cadastrada');
  if (!d) return;
  $('device-band').value = '';
  $('device-name').value = '';
  await loadDevices();
  openDevice(d.id);
});

$('devices-body').addEventListener('click', (e) => {
  const b = e.target.closest('button[data-open]');
  if (b) openDevice(b.dataset.open);
});

async function openDevice(id, issuedToken) {
  const [d, hist, pats] = await Promise.all([
    run(() => api('GET', `/api/devices/${id}`)),
    run(() => api('GET', `/api/devices/${id}/assignments`)),
    run(() => api('GET', '/api/patients?pageSize=100')),
  ]);
  if (!d || !hist || !pats) return;
  const current = hist.items.find((a) => a.inUse);
  $('device-detail').innerHTML = `<div class="detail">
    <h3>Pulseira ${esc(d.bandNumber)} <button class="link" data-close>fechar</button></h3>
    <p class="muted">Firmware ${esc(d.firmware ?? '—')} · último contato ${when(d.lastSeenAt)} · bateria ${d.batteryPct ?? '—'}% · sinal ${d.rssi ?? '—'} dBm</p>
    ${
      issuedToken
        ? `<p><strong>Token de ingest (aparece só agora):</strong></p><div class="token">${esc(issuedToken)}</div>
           <p class="muted">Grave na NVS da pulseira. Emitir outro invalida este na hora.</p>`
        : ''
    }
    <div class="actions" style="margin-bottom:12px">
      <button data-token="issue">${d.ingestTokenCreatedAt ? 'Emitir token novo' : 'Emitir token de ingest'}</button>
      ${d.ingestTokenCreatedAt ? '<button class="danger" data-token="revoke">Revogar token</button>' : ''}
      ${d.status === 'assigned' ? '<button data-cmd="beep">Bipar</button>' : ''}
      ${d.status === 'available' ? '<button data-status="maintenance">Pôr em manutenção</button>' : ''}
      ${d.status === 'maintenance' ? '<button data-status="available">Voltar à operação</button>' : ''}
      ${d.status !== 'assigned' && d.status !== 'retired' ? '<button class="danger" data-status="retired">Dar baixa</button>' : ''}
    </div>
    ${
      current
        ? `<p>Com <strong>${esc(current.patient.name)}</strong> desde ${when(current.assignedAt)}.</p>
           <form class="row" id="release">
             <label><input type="checkbox" id="release-revoke"> encerrar o acesso da família</label>
             <button class="danger" type="submit">Liberar pulseira</button>
           </form>`
        : d.status === 'available'
          ? `<form class="row" id="assign">
               <select id="assign-patient" required>
                 <option value="">Atribuir a…</option>
                 ${pats.items.filter((p) => p.isActive).map((p) => `<option value="${esc(p.id)}">${esc(p.name)}</option>`).join('')}
               </select>
               <button class="primary" type="submit">Atribuir</button>
             </form>`
          : ''
    }
    <h3>Empréstimos</h3>
    <table><thead><tr><th>Paciente</th><th>De</th><th>Até</th></tr></thead><tbody>
      ${hist.items.map((a) => `<tr><td>${esc(a.patient.name)}</td><td>${when(a.assignedAt)}</td><td>${a.inUse ? 'em uso' : when(a.releasedAt)}</td></tr>`).join('') || '<tr><td colspan="3" class="muted">Nunca emprestada.</td></tr>'}
    </tbody></table>
  </div>`;

  $('assign')?.addEventListener('submit', async (e) => {
    e.preventDefault();
    const ok = await run(() => api('POST', `/api/devices/${id}/assign`, { patientId: $('assign-patient').value }), 'Pulseira atribuída');
    if (ok) refreshDevice(id);
  });
  $('release')?.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!confirm('Liberar a pulseira deste paciente?')) return;
    const ok = await run(
      () => api('POST', `/api/devices/${id}/release`, { revokeResponsaveis: $('release-revoke').checked }),
      'Pulseira liberada',
    );
    if (ok) refreshDevice(id);
  });
  $('device-detail').dataset.id = id;
}

function refreshDevice(id, token) {
  loadDevices();
  openDevice(id, token);
}

$('device-detail').addEventListener('click', async (e) => {
  const id = $('device-detail').dataset.id;
  if (e.target.closest('[data-close]')) return ($('device-detail').innerHTML = '');
  const t = e.target.closest('button[data-token]');
  if (t?.dataset.token === 'issue') {
    if (!confirm('Emitir um token novo? O anterior para de funcionar na hora.')) return;
    const r = await run(() => api('POST', `/api/devices/${id}/ingest-token`));
    if (r) refreshDevice(id, r.ingestToken);
  }
  if (t?.dataset.token === 'revoke' && confirm('Revogar o token? A pulseira para de enviar dados.')) {
    if (await run(() => api('DELETE', `/api/devices/${id}/ingest-token`), 'Token revogado')) refreshDevice(id);
  }
  const s = e.target.closest('button[data-status]');
  if (s) {
    if (s.dataset.status === 'retired' && !confirm('Dar baixa nesta pulseira? Ela deixa de aceitar dados.')) return;
    if (await run(() => api('PATCH', `/api/devices/${id}`, { status: s.dataset.status }), 'Status atualizado')) refreshDevice(id);
  }
  if (e.target.closest('button[data-cmd]')) {
    await run(() => api('POST', `/api/devices/${id}/commands`, { cmd: 'beep', arg: 2 }), 'Bipe enviado; sai no próximo envio da pulseira');
  }
});

// ---------- inicio ----------

$('login-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    await login($('login-email').value.trim(), $('login-password').value);
    $('login-password').value = '';
    render();
  } catch (err) {
    toast(err.message, true);
  }
});
$('logout').addEventListener('click', logout);
$('users-filter').addEventListener('submit', (e) => {
  e.preventDefault();
  loadUsers();
});
for (const b of document.querySelectorAll('nav.tabs button')) b.addEventListener('click', () => showTab(b.dataset.tab));

render();
