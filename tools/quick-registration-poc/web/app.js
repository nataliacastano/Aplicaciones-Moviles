import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-app.js';
import { getAuth, signInAnonymously } from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-auth.js';
import { clearSessionRecovery, readSessionRecovery, saveSessionRecovery } from './session-recovery.js';
import { normalizeQuickPhone, phoneCountryLabel, PHONE_COUNTRIES } from './phone-countries.js';
import { validEmployeeName, validSpanishDni, validOptionalEmployeeEmail, normalizeOptionalSocialSecurity } from './employee-validation.js';
import { suggestedQuickRegistrationKind } from './quick-registration-source.js';
import { isLocalEmulatorHost, validateHostedFirebaseConfig } from './firebase-runtime.js';
import { consumeInvitationToken } from './invitation-link.js';
import {
  collection, doc, getDoc, getDocFromServer, getDocs, getFirestore,
  onSnapshot, serverTimestamp, updateDoc, writeBatch
} from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-firestore.js';

const root = document.querySelector('#app');
const LOCAL_EMULATOR = isLocalEmulatorHost(location.hostname);
const localRuntime = LOCAL_EMULATOR ? await import('./local-emulator-runtime.js') : null;
const codePattern = /^[A-Z2-7]{26}$/;
const state = { code: null, uid: null, invitation: null, session: null, db: null, auth: null,
  suggestedKind: suggestedQuickRegistrationKind(location.search),
  firebaseConfig: null,
  invitationRef: null, sessionRef: null, stopInvitation: null, stopSession: null, submitBusy: false, statusTimer: null,
  pendingSubmissionId: null, pendingSubmissionKey: null, fieldsGeneration: 0, quickReferences: { trades: [], units: [] },
  stopQuickReferences: [] };
const environmentLabel = document.querySelector('#environment-label');
if (environmentLabel) environmentLabel.textContent = LOCAL_EMULATOR ? 'Emulador local' : 'HTTPS seguro';

function submissionStorageKey() { return state.code ? `quick-registration-submit:${state.code}` : ''; }
function readPendingSubmissionId() {
  const key = submissionStorageKey();
  if (!key) return null;
  try { return sessionStorage.getItem(key) || null; }
  catch { return state.pendingSubmissionKey === key ? state.pendingSubmissionId : null; }
}
function rememberPendingSubmissionId(id) {
  const key = submissionStorageKey();
  state.pendingSubmissionKey = key; state.pendingSubmissionId = id;
  try { sessionStorage.setItem(key, id); } catch { /* Keep the retry ID in memory if storage is unavailable. */ }
}
function clearPendingSubmissionId() {
  const key = submissionStorageKey();
  try { if (key) sessionStorage.removeItem(key); } catch { }
  state.pendingSubmissionKey = key; state.pendingSubmissionId = null;
}
function canonicalData(value) {
  return JSON.stringify(Object.fromEntries(Object.entries(value || {}).sort(([a], [b]) => a.localeCompare(b))));
}

const safe = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;' }[c]));
const formatDate = (timestamp) => timestamp?.toDate ? timestamp.toDate().toLocaleString('es-ES') : '—';
const timeLeft = (timestamp) => Math.max(0, Math.ceil(((timestamp?.toMillis?.() ?? 0) - Date.now()) / 1000));
function showStatus(message, type = '') {
  const box = document.querySelector('#status');
  if (!box) return;
  box.className = `status ${type}`;
  box.textContent = message;
}
function formatTime(seconds) {
  const total = Math.max(0, seconds);
  return `${String(Math.floor(total / 3600)).padStart(2, '0')}:${String(Math.floor(total % 3600 / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`;
}
function validIsoDate(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(String(value ?? ''))) return false;
  const parsed = new Date(`${value}T00:00:00.000Z`);
  return Number.isFinite(parsed.valueOf()) && parsed.toISOString().slice(0, 10) === value;
}
function stopStatusPolling() {
  if (state.statusTimer !== null) clearInterval(state.statusTimer);
  state.statusTimer = null;
}
function browserStorage() {
  try { return globalThis.localStorage; }
  catch { return null; }
}

async function localStatus() {
  return localRuntime.getStatus();
}

function renderStart(message = 'Abre el enlace de invitación que te compartió la empresa. Si recibiste un código, introdúcelo aquí.') {
  const modeNotice = LOCAL_EMULATOR
    ? 'Este centro utiliza Firebase Emulator local de demostración. No introduzcas datos reales.'
    : 'La conexión se realiza mediante HTTPS con Firebase. Las altas quedan pendientes hasta que las revises en Android.';
  root.innerHTML = `<section class="card">
    <div class="eyebrow">Vinculación segura</div><h1>Registro rápido desde ordenador</h1>
    <p class="lead">Solicita acceso temporal para completar datos básicos. La empresa debe aprobar la vinculación desde Android.</p>
    <div id="status" class="status">${safe(message)}</div>
    <details id="manual-code"><summary>Introducir código</summary>
      <form id="code-form"><div class="field"><label for="invite-code">Código manual de invitación</label><input id="invite-code" name="code" autocomplete="one-time-code" maxlength="26" placeholder="Pega el código de 26 caracteres" required></div>
        <div class="actions"><button type="submit" disabled>Continuar</button></div></form>
    </details>
    <p class="notice">${modeNotice}</p>
  </section>`;
  const input = document.querySelector('#invite-code');
  input.disabled = true;
  // Invitation tokens stay in memory/session recovery, never rendered into the manual code field.
  input.value = '';
  document.querySelector('#code-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    state.code = input.value.trim().toUpperCase();
    if (!codePattern.test(state.code)) return showStatus('El código debe tener 26 letras Base32.', 'error');
    await connectAndClaim();
  });
  stopStatusPolling();
  if (LOCAL_EMULATOR) {
    refreshServerStatus();
    state.statusTimer = setInterval(refreshServerStatus, 1500);
  } else {
    prepareHostedStart(document.querySelector('#code-form'));
  }
}

async function loadHostedFirebaseConfig() {
  if (state.firebaseConfig) return state.firebaseConfig;
  const module = await import('./firebase-config.js');
  state.firebaseConfig = validateHostedFirebaseConfig(module.default ?? module.firebaseConfig);
  return state.firebaseConfig;
}

async function prepareHostedStart(form) {
  if (!form) return;
  try {
    await loadHostedFirebaseConfig();
    if (!form.isConnected) return;
    const input = form.querySelector('#invite-code');
    if (input) input.disabled = false;
    form.querySelector('button[type="submit"]')?.removeAttribute('disabled');
    showStatus('Sitio HTTPS listo. Introduce el código enviado por la empresa.', 'success');
  } catch (error) {
    if (!form.isConnected) return;
    showStatus(error?.message || 'La configuración Firebase del sitio está incompleta.', 'error');
  }
}

async function refreshServerStatus() {
  if (!LOCAL_EMULATOR) return;
  const box = document.querySelector('#status');
  if (!document.querySelector('#code-form')) return;
  let status;
  try {
    status = await localStatus();
  } catch (error) {
    // Only failures from the HTTP status request belong to this connectivity error.
    if (!document.querySelector('#code-form') || !box?.isConnected) return;
    const reason = error?.name === 'TimeoutError' ? 'se agotó el tiempo de espera'
      : (error?.message || error?.name || 'fallo de red');
    showStatus(`No se pudo leer ${localRuntime.statusUrl} (${reason}). Esta página no se ha cerrado; comprueba que siga abierta la ventana «Centro de registro local» y que el navegador permita localhost.`, 'error');
    return;
  }
  // The request may finish after navigation. Do not update another screen's DOM.
  const form = document.querySelector('#code-form');
  if (!form || !box?.isConnected) return;
  if (status.project !== localRuntime.projectId) return showStatus('El proyecto local no coincide con la demostración configurada.', 'error');
  if (status.startupError) {
    form.hidden = true;
    return showStatus(`Centro local no disponible: ${status.startupError} Revisa firebase-center.log.`, 'error');
  }
  if (!status.auth || !status.firestore) {
    showStatus(status.firebaseExitCode !== null
      ? `Firebase Emulator terminó con código ${status.firebaseExitCode}. Revisa firebase-center.log y vuelve a abrir el acceso local.`
      : 'Iniciando Firebase Emulator Suite. El formulario se habilitará al terminar.', status.firebaseExitCode !== null ? 'error' : '');
    return;
  }
  form.hidden = false;
  const inviteCode = document.querySelector('#invite-code');
  if (inviteCode) inviteCode.disabled = false;
  form.querySelector('button[type="submit"]')?.removeAttribute('disabled');
  showStatus(status.adb?.reverseReady
    ? 'Emuladores y puente USB listos. Introduce el código para vincular el ordenador.'
    : `Emuladores listos en el ordenador, pero ADB no confirma los puertos USB 8080 y 9099. ${status.adb?.error || 'Conecta y autoriza el teléfono por USB.'}`,
  status.adb?.reverseReady ? 'success' : 'error');
}

async function connectAndClaim(expectedBrowserUid = null) {
  try {
    if (LOCAL_EMULATOR) {
      const status = await localStatus();
      if (!status.auth || !status.firestore || status.project !== localRuntime.projectId) {
        renderStart('El emulador local no está listo. Abre «Centro de registro local» y vuelve a intentarlo.');
        return;
      }
    }
    if (!state.auth) {
      const options = LOCAL_EMULATOR ? localRuntime.firebaseConfig : await loadHostedFirebaseConfig();
      const app = initializeApp(options, LOCAL_EMULATOR ? 'quick-registration-local' : 'quick-registration-hosted');
      state.auth = getAuth(app);
      state.db = getFirestore(app);
      if (LOCAL_EMULATOR) localRuntime.connect(state.auth, state.db);
    }
    await state.auth.authStateReady();
    const user = state.auth.currentUser ?? (await signInAnonymously(state.auth)).user;
    state.uid = user.uid;
    if (expectedBrowserUid && expectedBrowserUid !== state.uid) {
      clearSessionRecovery(browserStorage(), state.code);
      state.code = null;
      renderStart('Este navegador ya no conserva la identidad que autorizó la sesión. Solicita un nuevo acceso desde Android.');
      return;
    }
    state.invitationRef = doc(state.db, 'quickInvitations', state.code);
    const invitation = await getDoc(state.invitationRef);
    if (!invitation.exists()) throw new Error('No se encuentra la invitación. Puede haber caducado o no ser válida.');
    state.invitation = { ...invitation.data(), id: state.code };
    if (state.invitation.status === 'READY') {
      if (state.invitation.expiresAt?.toMillis?.() <= Date.now())
        throw new Error('La invitación ha caducado. Pide una nueva desde Android.');
      saveSessionRecovery(browserStorage(), state.code, state.uid);
      return renderReady();
    }
    if (state.invitation.browserUid !== state.uid) throw new Error('Este acceso ya se utilizó o pertenece a otro navegador. Solicita una invitación nueva.');
    saveSessionRecovery(browserStorage(), state.code, state.uid);
    watchInvitation();
  } catch (error) {
    if (error?.code === 'permission-denied' || error?.code === 'not-found'
      || error?.message?.startsWith('No se encuentra la invitación.')) {
      clearSessionRecovery(browserStorage(), state.code);
    }
    const message = error?.code === 'permission-denied'
      ? 'La invitación ha caducado, ya se utilizó o dejó de estar disponible. Pide una nueva desde Android.'
      : (error?.code ? `No se pudo abrir la invitación (${error.code}). El código se ha conservado; puedes volver a intentarlo.`
      : (error?.message || (LOCAL_EMULATOR
          ? 'No se pudo abrir la invitación. Comprueba que los emuladores locales estén activos.'
          : 'No se pudo abrir la invitación. Comprueba la conexión e inténtalo de nuevo.')));
    renderStart(message);
    showStatus(document.querySelector('#status')?.textContent || 'No se pudo abrir la invitación.', 'error');
  }
}

function renderReady() {
  stopStatusPolling();
  root.innerHTML = `<section class="card"><div class="eyebrow">Invitación disponible</div><h1>Solicita la vinculación</h1>
    <p class="lead">La empresa recibirá tu solicitud en Android. No tendrás acceso hasta que la persona administradora la confirme.</p>
    <div id="status" class="status">La invitación caduca a las ${safe(formatDate(state.invitation.expiresAt))}.</div>
    <div class="actions"><button id="claim">Solicitar acceso</button><button class="secondary" id="back">Volver</button></div>
    <p class="notice">Confirma solo si tú has iniciado esta vinculación y estás usando el ordenador previsto.</p></section>`;
  document.querySelector('#back').addEventListener('click', () => { state.invitation = null; renderStart(); });
  document.querySelector('#claim').addEventListener('click', async (event) => {
    const button = event.currentTarget;
    button.disabled = true;
    try {
      if (state.invitation.expiresAt?.toMillis?.() <= Date.now()) {
        renderStart('La invitación ha caducado. Pide una nueva desde Android.');
        return;
      }
      await updateDoc(state.invitationRef, { status: 'CLAIMED', browserUid: state.uid, claimedAt: serverTimestamp() });
      watchInvitation();
    } catch (error) {
      button.disabled = false;
      showStatus(error?.code === 'permission-denied' ? 'La invitación ya se utilizó, caducó o dejó de estar disponible. Pide un nuevo acceso desde Android.' : 'No se pudo enviar la solicitud. Comprueba la conexión e inténtalo otra vez.', 'error');
    }
  });
}

function watchInvitation() {
  state.stopInvitation?.();
  state.stopInvitation = onSnapshot(state.invitationRef, (snapshot) => {
    if (!snapshot.exists()) return renderStart('La invitación ya no está disponible.');
    state.invitation = { ...snapshot.data(), id: state.code };
    const status = state.invitation.status;
    if (status === 'AUTHORIZED') {
      state.stopInvitation?.();
      state.stopInvitation = null;
      watchSession();
    }
    else if (status === 'CLAIMED') renderWaiting();
    else if (status === 'REJECTED') renderEnd('Solicitud rechazada', 'La empresa ha rechazado la vinculación. Solicita otra invitación si necesitas continuar.');
    else if (status === 'REVOKED') renderEnd('Vinculación finalizada', 'La sesión ya no está activa. Puedes cerrar esta página.');
    else if (status === 'READY') renderReady();
  }, (error) => {
    renderEnd('Invitación no disponible', error?.code === 'permission-denied'
      ? 'La invitación pudo caducar o ser revocada. Solicita otra desde Android.'
      : (LOCAL_EMULATOR ? 'Se perdió la conexión con Firebase Emulator. Comprueba el centro local e inténtalo de nuevo.'
        : 'Se perdió la conexión con Firebase. Comprueba Internet e inténtalo de nuevo.'));
  });
}

function renderWaiting() {
  stopStatusPolling();
  root.innerHTML = `<section class="card"><div class="eyebrow">Solicitud enviada</div><h1>Esperando confirmación</h1>
    <div id="status" class="status">Mantén esta página abierta. La empresa debe confirmar la vinculación desde Android.</div>
    <p class="notice">Cuando se confirme, aparecerán aquí el tiempo disponible y el límite de registros.</p></section>`;
}

function watchSession() {
  const ownerUid = state.invitation.companyUid;
  if (!ownerUid || state.sessionRef) return;
  state.sessionRef = doc(state.db, `companyData/${ownerUid}/quickSessions/${state.code}`);
  state.stopSession = onSnapshot(state.sessionRef, (snapshot) => {
    if (!snapshot.exists()) return renderWaiting();
    state.session = snapshot.data();
    if (state.session.clientClosed) return renderEnd('Sesión cerrada', 'Has cerrado el acceso desde este ordenador.');
    if (state.session.active !== true) return renderEnd('Sesión finalizada', 'La empresa ha finalizado el acceso.');
    if (state.session.expiresAt?.toMillis?.() <= Date.now()) return renderEnd('Sesión caducada', 'El tiempo de acceso ha terminado.');
    if (Number(state.session.recordCount) >= 200) return renderEnd('Límite alcanzado', 'Se han utilizado los 200 registros permitidos en esta sesión.');
    watchQuickReferences();
    renderActive();
  }, (error) => renderEnd('Sesión no disponible', error?.code === 'permission-denied'
    ? 'El acceso ya no está autorizado. Vuelve a solicitar una invitación desde Android.'
    : (LOCAL_EMULATOR ? 'No se pudo actualizar la sesión de Firebase Emulator. Comprueba que los emuladores sigan activos.'
      : 'No se pudo actualizar la sesión de Firebase. Comprueba Internet e inténtalo de nuevo.')));
}

const field = (name, label, type = 'text', required = false, extra = '') =>
  `<div class="field"><label for="f-${name}">${safe(label)}${required ? ' *' : ''}</label><input id="f-${name}" name="${safe(name)}" type="${safe(type)}" ${required ? 'required' : ''} ${extra}></div>`;

const classificationField = (name, label, listId, required = false, helper = 'Selecciona una opción guardada o escribe una nueva.', maxLength = 120) =>
  `<div class="field full classification-field"><label for="f-${safe(name)}"><span class="classification-kicker">Clasificación</span><span>${safe(label)}${required ? ' *' : ''}</span></label><input id="f-${safe(name)}" name="${safe(name)}" type="text" list="${safe(listId)}" maxlength="${maxLength}" ${required ? 'required' : ''}><datalist id="${safe(listId)}">${referenceOptions(name).map((value) => `<option value="${safe(value)}"></option>`).join('')}</datalist><small>${safe(helper)}</small></div>`;

function referenceOptions(kind) {
  return kind === 'oficio' ? state.quickReferences.trades : kind === 'unidadMedida' ? state.quickReferences.units : [];
}

function normalizedReferenceNames(snapshot) {
  const unique = new Map();
  snapshot.docs.forEach((item) => {
    const name = typeof item.data()?.name === 'string' ? item.data().name.trim() : '';
    const key = name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/\s+/g, ' ').toLocaleLowerCase('es');
    if (name && name.length <= 100) unique.set(key, name);
  });
  return [...unique.values()].sort((a, b) => a.localeCompare(b, 'es', { sensitivity: 'base' }));
}

function syncReferenceDatalist(fieldName) {
  const listId = fieldName === 'oficio' ? 'quick-trade-options' : 'quick-unit-options';
  const datalist = document.getElementById(listId);
  if (!datalist) return;
  datalist.innerHTML = referenceOptions(fieldName).map((value) => `<option value="${safe(value)}"></option>`).join('');
}

function stopQuickReferenceWatchers() {
  state.stopQuickReferences.forEach((stop) => stop());
  state.stopQuickReferences = [];
  state.quickReferences = { trades: [], units: [] };
}

function watchQuickReferences() {
  if (state.stopQuickReferences.length || !state.db || !state.invitation?.companyUid || state.session?.active !== true) return;
  const companyPath = `companyData/${state.invitation.companyUid}`;
  const watch = (path, key, fieldName) => onSnapshot(collection(state.db, `${companyPath}/${path}`), (snapshot) => {
    state.quickReferences[key] = normalizedReferenceNames(snapshot);
    syncReferenceDatalist(fieldName);
  }, () => {
    // The form remains usable for a new value when the optional, least-privilege catalog is unavailable.
    state.quickReferences[key] = [];
    syncReferenceDatalist(fieldName);
  });
  state.stopQuickReferences = [
    watch('quickTradeReferences', 'trades', 'oficio'),
    watch('quickUnitReferences', 'units', 'unidadMedida')
  ];
}

const phoneField = (required = false) => `<div class="field full"><label for="f-telefonoRegion">País y prefijo</label>
  <select id="f-telefonoRegion" name="telefonoRegion" aria-label="País y prefijo telefónico">${PHONE_COUNTRIES.map((country) =>
    `<option value="${country.region}" ${country.region === 'ES' ? 'selected' : ''}>${safe(phoneCountryLabel(country))}</option>`).join('')}</select></div>
  ${field('telefono', 'Teléfono', 'tel', required, 'inputmode="tel" maxlength="64" autocomplete="tel-national"')}`;

function renderActive(message = '') {
  stopStatusPolling();
  const count = Number(state.session?.recordCount || 0);
  if (document.querySelector('#entry-form')) {
    const counter = document.querySelector('#session-count');
    if (counter) counter.textContent = `${count} de 200 registros utilizados`;
    updateClock();
    if (count >= 200) renderEnd('Límite alcanzado', 'Se han utilizado los 200 registros permitidos en esta sesión.');
    if (message) showStatus(message, message.startsWith('No se pudo') ? 'error' : 'success');
    return;
  }
  root.innerHTML = `<section class="card"><div class="eyebrow">Ordenador vinculado</div><h1>Registro rápido</h1>
    <div class="counter"><strong id="time-left">Tiempo restante: —</strong><br><span id="session-count">${count} de 200 registros utilizados</span></div>
    <div id="status" class="status ${message ? 'success' : ''}">${safe(message || 'Las altas quedan pendientes de revisión en Android.')}</div>
    <h2>Nuevo registro</h2><form id="entry-form"><div class="fields">
      <div id="kind-classification-field" class="field full"><label for="kind"><span class="classification-kicker">Clasificación</span><span id="kind-label">Tipo de registro</span></label><select id="kind" name="kind"><option value="employee">Empleado</option><option value="subcontractor">Subcontratado</option><option value="supplier">Proveedor</option><option value="material">Material</option><option value="service">Servicio</option><option value="project">Proyecto</option></select></div>
      <div id="fields" class="fields field full"></div>
    </div><div class="actions"><button id="send-entry" type="submit">Enviar registro</button><button id="close-session" type="button" class="danger">Cerrar sesión</button></div></form>
    <p class="notice">Cada alta aparece en la bandeja de revisión Android. La empresa debe revisarla y guardarla antes de incorporarla a sus listados.</p></section>`;
  document.querySelector('#kind').addEventListener('change', updateFields);
  document.querySelector('#entry-form').addEventListener('submit', submitEntry);
  document.querySelector('#close-session').addEventListener('click', closeSession);
  document.querySelector('#kind').value = state.suggestedKind || 'employee';
  updateFields(); updateClock();
}

async function updateFields() {
  const generation = ++state.fieldsGeneration;
  const kind = document.querySelector('#kind').value;
  const typeField = document.querySelector('#kind-classification-field');
  const typeLabel = document.querySelector('#kind-label');
  const hasWorkType = kind === 'service' || kind === 'project';
  typeField?.classList.toggle('classification-field', hasWorkType);
  if (typeLabel) typeLabel.textContent = hasWorkType ? 'Tipo de trabajo' : 'Tipo de registro';
  const container = document.querySelector('#fields');
  if (!container) return;
  if (kind === 'employee') container.innerHTML = [
    field('nombre', 'Nombre', 'text', true, 'autocomplete="given-name" maxlength="100"'), field('apellidos', 'Apellidos', 'text', true, 'autocomplete="family-name" maxlength="100"'),
    field('dni', 'DNI / NIE', 'text', true, 'maxlength="9"'), classificationField('oficio', 'Oficio', 'quick-trade-options', true, undefined, 100),
    `<div class="field"><label for="f-jornada">Jornada *</label><select id="f-jornada" name="jornada" required><option value="COMPLETO">Completa</option><option value="PARCIAL">Parcial</option></select></div>`,
    phoneField(true), field('email', 'Correo electrónico (opcional)', 'email', false, 'maxlength="254" autocomplete="email"'),
    field('salarioBase', 'Salario base (€)', 'number', true, 'min="0" step="0.01"'), field('numeroSeguridadSocial', 'Número de Seguridad Social (opcional)', 'text', false, 'inputmode="numeric" maxlength="14" placeholder="0000 0000 0000"'),
    field('lugarResidencia', 'Lugar de residencia', 'text', true, 'maxlength="160"'), field('direccionPersonal', 'Dirección personal', 'text', true, 'maxlength="240"')
  ].join('');
  else if (kind === 'subcontractor') container.innerHTML = [field('nombreComercial', 'Nombre comercial', 'text', true, 'maxlength="120"'), classificationField('oficio', 'Oficio', 'quick-trade-options', true, undefined, 100), field('personaContacto', 'Persona de contacto', 'text', false, 'maxlength="120"'), field('cifDni', 'CIF / DNI', 'text', false, 'maxlength="20"'), phoneField(false), field('email', 'Correo (opcional)', 'email', false, 'maxlength="254"'), field('tarifaHoraPorDefecto', 'Tarifa hora (€)', 'number', false, 'min="0" max="1000000000" step="0.01"')].join('');
  else if (kind === 'supplier') container.innerHTML = [field('nombreEmpresa', 'Nombre de empresa', 'text', true, 'maxlength="120"'), field('cif', 'CIF', 'text', false, 'maxlength="20"'), phoneField(false), field('email', 'Correo (opcional)', 'email', false, 'maxlength="254"'), field('personaContacto', 'Persona de contacto', 'text', false, 'maxlength="120"')].join('');
  else if (kind === 'material') {
    container.innerHTML = `<div class="field full"><label for="f-proveedorId">Proveedor *</label><select id="f-proveedorId" name="proveedorId" required><option value="">Cargando proveedores…</option></select></div>${field('nombreMaterial', 'Material', 'text', true, 'maxlength="160"')}${classificationField('unidadMedida', 'Unidad de medida', 'quick-unit-options', true, undefined, 80)}${field('precioUnitario', 'Precio unitario (€)', 'number', true, 'min="0" max="1000000000" step="0.01"')}`;
    try {
      const refs = await getDocs(collection(state.db, `companyData/${state.invitation.companyUid}/quickSupplierReferences`));
      if (generation !== state.fieldsGeneration || !container.isConnected) return;
      const select = container.querySelector('#f-proveedorId');
      if (!select) return;
      select.innerHTML = '<option value="">Selecciona proveedor</option>' + refs.docs.map((item) => `<option value="${safe(item.id)}">${safe(item.data().name)}</option>`).join('');
      if (!refs.size) select.innerHTML = '<option value="">No hay proveedores disponibles</option>';
    } catch {
      if (generation !== state.fieldsGeneration || !container.isConnected) return;
      const select = container.querySelector('#f-proveedorId');
      if (select) select.innerHTML = '<option value="">No se pudieron cargar proveedores</option>';
    }
  } else {
    container.innerHTML = [field('nombre', kind === 'service' ? 'Nombre del servicio' : 'Nombre del proyecto', 'text', true, 'maxlength="160"'), field('ubicacion', 'Ubicación', 'text', true, 'maxlength="240"'), field('fechaInicio', 'Fecha de inicio', 'date', true), field('cliente', 'Cliente (opcional)', 'text', false, 'maxlength="120"'), field('fechaFin', 'Fecha prevista de fin (opcional)', 'date')].join('');
  }
  syncReferenceDatalist('oficio');
  syncReferenceDatalist('unidadMedida');
}

async function submitEntry(event) {
  event.preventDefault();
  if (state.submitBusy) return;
  const form = event.currentTarget;
  if (!form.reportValidity()) return;
  const kind = document.querySelector('#kind').value;
  if (Number(state.session?.recordCount || 0) >= 200) return showStatus('Se alcanzó el límite de registros.', 'error');
  const data = Object.fromEntries(new FormData(form).entries());
  delete data.kind;
  for (const [key, value] of Object.entries(data)) {
    const input = form.elements.namedItem(key);
    if (input?.type === 'number' && value !== '') data[key] = Number(value);
    else if (typeof value === 'string') {
      const trimmed = value.trim();
      if (!trimmed) delete data[key];
      else data[key] = trimmed;
    }
  }
  const requiredByKind = {
    employee: ['nombre', 'apellidos', 'dni', 'oficio', 'jornada', 'telefono', 'salarioBase', 'lugarResidencia', 'direccionPersonal'],
    subcontractor: ['nombreComercial', 'oficio'], supplier: ['nombreEmpresa'],
    material: ['proveedorId', 'nombreMaterial', 'unidadMedida', 'precioUnitario'],
    service: ['nombre', 'ubicacion', 'fechaInicio'], project: ['nombre', 'ubicacion', 'fechaInicio']
  };
  if ((requiredByKind[kind] || []).some((key) => data[key] == null || String(data[key]).trim() === ''))
    return showStatus('Completa todos los campos obligatorios antes de enviar.', 'error');
  const maxLengths = {
    nombre: kind === 'employee' ? 100 : 160, apellidos: 100, nombreComercial: 120, nombreEmpresa: 120,
    dni: 9, oficio: 100, telefono: 64, email: 254, numeroSeguridadSocial: 14,
    lugarResidencia: 160, direccionPersonal: 240, personaContacto: 120, cifDni: 20, cif: 20,
    nombreMaterial: 160, unidadMedida: 80, ubicacion: 240, cliente: 120, fechaInicio: 10, fechaFin: 10
  };
  for (const [key, max] of Object.entries(maxLengths)) {
    if (data[key] != null && String(data[key]).length > max)
      return showStatus(`El campo «${key}» supera el máximo de ${max} caracteres.`, 'error');
  }
  if (!String(data.telefono ?? '').trim()) {
    delete data.telefono;
    delete data.telefonoRegion;
  } else {
    const phone = normalizeQuickPhone(data.telefono, data.telefonoRegion || 'ES');
    if (!phone) return showStatus('Introduce un número de teléfono válido para el país seleccionado.', 'error');
    data.telefono = phone.e164;
    data.telefonoRegion = phone.region;
  }
  if ('email' in data) {
    if (!validOptionalEmployeeEmail(data.email)) return showStatus('Introduce un correo válido o deja el campo vacío.', 'error');
    data.email = String(data.email).trim();
    if (!data.email) delete data.email;
  }
  for (const key of ['salarioBase', 'tarifaHoraPorDefecto', 'precioUnitario']) {
    if (key in data && (!Number.isFinite(data[key]) || data[key] < 0 || data[key] > 1_000_000_000))
      return showStatus('Introduce un importe válido entre 0 y 1.000.000.000.', 'error');
  }
  if (kind === 'employee') {
    if (!validEmployeeName(data.nombre) || !validEmployeeName(data.apellidos))
      return showStatus('Nombre y apellidos solo pueden contener letras, espacios, guiones o apóstrofos (máximo 100 caracteres).', 'error');
    if (!validSpanishDni(data.dni)) return showStatus('Revisa el DNI/NIE y su letra de control.', 'error');
    const nss = normalizeOptionalSocialSecurity(data.numeroSeguridadSocial);
    if (nss === null) return showStatus('El número de Seguridad Social debe tener 12 dígitos o dejarse vacío.', 'error');
    if (nss) data.numeroSeguridadSocial = nss;
    else delete data.numeroSeguridadSocial;
    if (!Number.isFinite(data.salarioBase) || data.salarioBase < 0)
      return showStatus('Introduce un salario base válido, igual o superior a cero.', 'error');
  }
  if (kind === 'service' || kind === 'project') {
    if (!validIsoDate(data.fechaInicio) || (data.fechaFin && !validIsoDate(data.fechaFin)))
      return showStatus('Introduce fechas reales en formato AAAA-MM-DD.', 'error');
    if (data.fechaFin && data.fechaFin < data.fechaInicio)
      return showStatus('La fecha prevista no puede ser anterior a la fecha de inicio.', 'error');
  }
  const button = document.querySelector('#send-entry');
  state.submitBusy = true; button.disabled = true;
  let operation = 'comprobar si el registro ya se había enviado';
  try {
    let submissionId = readPendingSubmissionId();
    if (!submissionId) { submissionId = crypto.randomUUID(); rememberPendingSubmissionId(submissionId); }
    let submissionRef = doc(state.db, `companyData/${state.invitation.companyUid}/quickInbox/${submissionId}`);
    const previous = await getDocFromServer(submissionRef);
    if (previous.exists()) {
      const saved = previous.data();
      const sameAttempt = saved.companyUid === state.invitation.companyUid && saved.sessionId === state.code
        && saved.browserUid === state.uid && saved.kind === kind && canonicalData(saved.data) === canonicalData(data);
      if (sameAttempt && ['PENDING', 'IMPORTED', 'REJECTED', 'INVALID'].includes(saved.status)) {
        clearPendingSubmissionId(); form.reset();
        showStatus(saved.status === 'PENDING' ? 'El registro ya se había enviado; no se ha creado una copia.' : 'El registro ya estaba procesado; no se ha creado una copia.', 'success');
        return;
      }
      // The key was reused for different content or an old attempt; never overwrite that record.
      submissionId = crypto.randomUUID(); rememberPendingSubmissionId(submissionId);
      submissionRef = doc(state.db, `companyData/${state.invitation.companyUid}/quickInbox/${submissionId}`);
    }
    const count = Number(state.session.recordCount || 0);
    const batch = writeBatch(state.db);
    batch.set(submissionRef, {
      companyUid: state.invitation.companyUid, sessionId: state.code, browserUid: state.uid,
      submissionId, kind, data, submittedAt: serverTimestamp(), status: 'PENDING'
    });
    batch.update(state.sessionRef, { recordCount: count + 1, lastSubmissionId: submissionId });
    operation = 'crear el pendiente y actualizar el contador';
    await batch.commit();
    clearPendingSubmissionId();
    form.reset();
    showStatus('Registro enviado a la bandeja de revisión de Android.', 'success');
  } catch (error) {
    showStatus(error?.code === 'permission-denied'
      ? `Firebase rechazó «${operation}» (permission-denied). No se creó el pendiente ni cambió el contador. La sesión, el límite o algún dato no cumple las reglas; revisa el estado en Android y los campos del formulario.`
      : error?.code === 'unavailable' || error?.code === 'deadline-exceeded'
        ? `${LOCAL_EMULATOR ? 'Firebase Emulator' : 'Firebase'} no respondió (${error.code}). El formulario se conserva; vuelve a enviar para reintentar sin duplicarlo.`
        : `No se pudo enviar${error?.code ? ` (${error.code})` : ''}. El formulario se conserva; revisa la conexión e inténtalo de nuevo.`, 'error');
  } finally { state.submitBusy = false; document.querySelector('#send-entry')?.removeAttribute('disabled'); }
}

async function closeSession() {
  const button = document.querySelector('#close-session');
  button.disabled = true;
  try {
    await updateDoc(state.sessionRef, { clientClosed: true });
    renderEnd('Sesión cerrada', 'Has cerrado el acceso desde este ordenador.');
  } catch {
    button.disabled = false;
    showStatus('No se pudo cerrar la sesión. Si no hay conexión, finalízala desde Android.', 'error');
  }
}

function updateClock() {
  const target = document.querySelector('#time-left');
  if (!target) return;
  const remaining = timeLeft(state.session?.expiresAt);
  target.textContent = `Tiempo restante: ${formatTime(remaining)}`;
  if (remaining === 0) return renderEnd('Sesión caducada', 'El tiempo de acceso ha terminado.');
  setTimeout(updateClock, 1000);
}

function renderEnd(title, message) {
  stopStatusPolling();
  stopQuickReferenceWatchers();
  clearSessionRecovery(browserStorage(), state.code);
  root.innerHTML = `<section class="card"><div class="eyebrow">Registro rápido</div><h1>${safe(title)}</h1><div id="status" class="status">${safe(message)}</div><p class="notice">Puedes cerrar esta pestaña. Para volver a intentarlo, solicita una nueva invitación desde Android.</p></section>`;
}

const codeFromUrl = consumeInvitationToken(location, history);
if (codePattern.test(codeFromUrl)) {
  state.code = codeFromUrl;
  renderStart('Comprobando la invitación segura…');
  connectAndClaim();
} else {
  const savedSession = readSessionRecovery(browserStorage());
  if (savedSession) {
    state.code = savedSession.code;
    renderStart('Comprobando si la sesión sigue activa…');
    connectAndClaim(savedSession.browserUid);
  } else renderStart();
}
