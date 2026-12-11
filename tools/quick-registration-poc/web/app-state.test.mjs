import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { clearSessionRecovery, readSessionRecovery, saveSessionRecovery, SESSION_RECOVERY_KEY } from './session-recovery.js';
import { consumeInvitationToken } from './invitation-link.js';

const source = await readFile(new URL('./app.js', import.meta.url), 'utf8');

function functionSource(name, nextName) {
  const start = source.indexOf(`function ${name}(`);
  const end = nextName.endsWith('();')
    ? source.indexOf(nextName, start + 1)
    : source.indexOf(`function ${nextName}(`, start + 1);
  assert.notEqual(start, -1, `${name} exists`);
  assert.notEqual(end, -1, `${nextName} exists after ${name}`);
  return source.slice(start, end);
}

test('screen transitions stop the startup health poll after invitation or session navigation', () => {
  for (const screen of ['renderReady', 'renderWaiting', 'renderActive', 'renderEnd']) {
    const body = functionSource(screen, {
      renderReady: 'watchInvitation', renderWaiting: 'watchSession',
      renderActive: 'updateFields', renderEnd: 'renderStart();'
    }[screen]);
    assert.match(body, /stopStatusPolling\(\);/, `${screen} stops polling`);
    assert.ok(body.indexOf('stopStatusPolling();') < body.indexOf('root.innerHTML'), `${screen} stops before replacing the DOM`);
  }
});

test('web prioritizes invitation links and keeps manual code entry collapsed', () => {
  const start = functionSource('renderStart', 'loadHostedFirebaseConfig');
  assert.match(start, /<details id="manual-code"><summary>Introducir código<\/summary>/);
  assert.match(start, /Abre el enlace de invitación que te compartió la empresa/);
  assert.match(start, /Código manual de invitación/);
  assert.match(source, /consumeInvitationToken\(location, history\)/);
  assert.match(source, /if \(codePattern\.test\(codeFromUrl\)\)[\s\S]*?Comprobando la invitación segura/);
  assert.equal(consumeInvitationToken({ hash: '#ABCDEFGHIJKLMNOPQRSTUVWXYZ', pathname: '/', search: '' }, { replaceState() {} }), 'ABCDEFGHIJKLMNOPQRSTUVWXYZ');
});

test('late health responses cannot touch the linked-session DOM or masquerade as network failures', () => {
  const body = functionSource('refreshServerStatus', 'connectAndClaim');
  const request = body.indexOf('status = await localStatus();');
  assert.ok(request > body.indexOf("if (!document.querySelector('#code-form')) return;"));
  assert.match(body, /if \(!document\.querySelector\('#code-form'\) \|\| !box\?\.isConnected\) return;/);
  assert.ok(body.indexOf('const form = document.querySelector(\'#code-form\');') > body.indexOf('} catch (error) {'));
  assert.match(body, /if \(inviteCode\) inviteCode\.disabled = false;/);
});

test('stopping an absent or active poll is safe and clears the timer reference', () => {
  const body = functionSource('stopStatusPolling', 'renderStart');
  assert.match(body, /if \(state\.statusTimer !== null\) clearInterval\(state\.statusTimer\);/);
  assert.match(body, /state\.statusTimer = null;/);
});

test('new invitations and already-authorized invitations follow their separate screen paths', () => {
  const claim = functionSource('connectAndClaim', 'renderReady');
  const invitationWatcher = functionSource('watchInvitation', 'renderWaiting');
  assert.match(claim, /state\.invitation\.status === 'READY'[\s\S]*?return renderReady\(\)/);
  assert.match(claim, /watchInvitation\(\);/);
  assert.match(invitationWatcher, /status === 'AUTHORIZED'[\s\S]*?watchSession\(\);/);
});

test('Android category links preselect a validated type while leaving the selector editable', () => {
  const active = functionSource('renderActive', 'updateFields');
  assert.match(source, /suggestedKind: suggestedQuickRegistrationKind\(location\.search\)/);
  assert.match(active, /document\.querySelector\('#kind'\)\.value = state\.suggestedKind \|\| 'employee';/);
  assert.ok(active.indexOf("document.querySelector('#kind').value =") < active.indexOf('updateFields();'));
  assert.match(active, /document\.querySelector\('#kind'\)\.addEventListener\('change', updateFields\);/);
});

test('late supplier responses cannot mutate fields after the user changes category or screen', () => {
  const body = functionSource('updateFields', 'submitEntry');
  assert.match(body, /const generation = \+\+state\.fieldsGeneration;/);
  assert.match(body, /generation !== state\.fieldsGeneration \|\| !container\.isConnected/);
  assert.match(body, /if \(select\) select\.innerHTML/);
});

test('submission errors identify the failed stage and preserve the entered form', () => {
  const body = functionSource('submitEntry', 'closeSession');
  assert.match(body, /let operation = 'comprobar si el registro ya se había enviado';/);
  assert.match(body, /operation = 'crear el pendiente y actualizar el contador';/);
  assert.match(body, /Firebase rechazó «\$\{operation\}»/);
  assert.match(body, /La sesión, el límite o algún dato no cumple las reglas/);
  assert.match(body, /No se creó el pendiente ni cambió el contador/);
  assert.match(body, /El formulario se conserva/);
});

test('a successfully sent quick record clears fields and does not persist form contents as a draft', () => {
  const submit = functionSource('submitEntry', 'closeSession');
  const success = submit.indexOf("showStatus('Registro enviado a la bandeja de revisión de Android.'");
  assert.notEqual(success, -1);
  assert.ok(submit.lastIndexOf('form.reset();', success) >= 0, 'reset happens only on confirmed success');
  const failure = submit.indexOf('} catch (error) {');
  assert.ok(failure > success, 'the error handler follows the successful reset path');
  assert.equal(submit.slice(failure).includes('form.reset();'), false, 'failed submissions preserve what the user typed');
  assert.match(submit, /rememberPendingSubmissionId\(submissionId\)/);
  assert.doesNotMatch(submit, /localStorage\.setItem|sessionStorage\.setItem\([^,]+,\s*JSON\.stringify\(data\)/);
});

test('employee web form keeps email and social security optional and uses shared formats', () => {
  const employeeFields = functionSource('updateFields', 'submitEntry');
  const submit = functionSource('submitEntry', 'closeSession');
  assert.match(employeeFields, /Correo electrónico \(opcional\)', 'email', false/);
  assert.match(employeeFields, /Número de Seguridad Social \(opcional\)', 'text', false/);
  assert.match(submit, /validOptionalEmployeeEmail\(data\.email\)/);
  assert.match(submit, /normalizeOptionalSocialSecurity\(data\.numeroSeguridadSocial\)/);
  assert.match(submit, /validSpanishDni\(data\.dni\)/);
  assert.match(submit, /normalizeQuickPhone\(data\.telefono, data\.telefonoRegion \|\| 'ES'\)/);
  assert.match(submit, /data\.telefono = phone\.e164/);
});

test('all six entry forms trim text and enforce required fields, lengths, finite amounts and real dates', () => {
  const fields = functionSource('updateFields', 'submitEntry');
  const submit = functionSource('submitEntry', 'closeSession');
  for (const name of ['nombreComercial', 'nombreEmpresa', 'nombreMaterial', 'ubicacion']) assert.match(fields, new RegExp(`field\\('${name}'[\\s\\S]{0,100}maxlength=`));
  assert.match(submit, /for \(const \[key, value\] of Object\.entries\(data\)\)[\s\S]*?const trimmed = value\.trim\(\);/);
  assert.match(submit, /requiredByKind/);
  assert.match(submit, /Number\.isFinite\(data\[key\]\)/);
  assert.match(submit, /validIsoDate\(data\.fechaInicio\)/);
  assert.match(submit, /data\.fechaFin < data\.fechaInicio/);
});

test('real web classifications offer authorized reusable options and allow new values', () => {
  const fields = functionSource('updateFields', 'submitEntry');
  const referenceStart = source.indexOf('function watchQuickReferences()');
  const referenceEnd = source.indexOf('\nconst phoneField =', referenceStart);
  assert.notEqual(referenceStart, -1);
  assert.notEqual(referenceEnd, -1);
  const references = source.slice(referenceStart, referenceEnd);
  assert.match(fields, /classificationField\('oficio', 'Oficio', 'quick-trade-options', true, undefined, 100\)/);
  assert.match(fields, /classificationField\('unidadMedida', 'Unidad de medida', 'quick-unit-options', true, undefined, 80\)/);
  assert.match(fields, /kind === 'service' \|\| kind === 'project'/);
  assert.match(fields, /typeField\?\.classList\.toggle\('classification-field', hasWorkType\)/);
  assert.match(fields, /quickSupplierReferences/);
  assert.match(fields, /Selecciona proveedor/);
  assert.match(references, /quickTradeReferences/);
  assert.match(references, /quickUnitReferences/);
  assert.match(references, /companyData\/\$\{state\.invitation\.companyUid\}/);
  assert.match(source, /const name = typeof item\.data\(\)\?\.name === 'string'/);
  assert.match(source, /list="\$\{safe\(listId\)\}"/);
  assert.match(source, /escribe una nueva/);
  assert.match(source, /function stopQuickReferenceWatchers\(\)[\s\S]*?state\.quickReferences = \{ trades: \[\], units: \[\] \}/);
  assert.doesNotMatch(references, /salarioBase|numeroSeguridadSocial|email|telefono|direccion/);
});

test('web does not add classification fields to entities without one in their model/form', () => {
  const fields = functionSource('updateFields', 'submitEntry');
  const supplier = fields.slice(fields.indexOf("kind === 'supplier'"), fields.indexOf("kind === 'material'"));
  const serviceProject = fields.slice(fields.indexOf("} else {", fields.indexOf("kind === 'material'")));
  assert.doesNotMatch(supplier, /classificationField/);
  assert.doesNotMatch(serviceProject, /classificationField/);
});

test('phone country choice uses one native selector without a separate search field', () => {
  const start = source.indexOf('const phoneField =');
  const end = source.indexOf('\nfunction renderActive(', start);
  assert.notEqual(start, -1);
  assert.notEqual(end, -1);
  const phoneField = source.slice(start, end);
  assert.match(phoneField, /<select id="f-telefonoRegion" name="telefonoRegion"/);
  assert.match(phoneField, /PHONE_COUNTRIES\.map/);
  assert.doesNotMatch(phoneField, /type="search"|Buscar país o prefijo/);
  assert.doesNotMatch(source, /f-phone-country-search|bindPhoneCountrySearch/);
});

test('session recovery persists only a valid opaque invitation and browser identity', () => {
  const values = new Map();
  const storage = {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: (key) => values.delete(key)
  };
  const code = 'A'.repeat(26);
  assert.equal(saveSessionRecovery(storage, code, 'anon-browser-1'), true);
  assert.deepEqual(readSessionRecovery(storage), { code, browserUid: 'anon-browser-1' });
  assert.deepEqual(Object.keys(JSON.parse(values.get(SESSION_RECOVERY_KEY))).sort(), ['browserUid', 'code', 'version']);
  assert.equal(saveSessionRecovery(storage, 'bad-code', 'anon-browser-1'), false);
  clearSessionRecovery(storage, 'B'.repeat(26));
  assert.notEqual(readSessionRecovery(storage), null);
  clearSessionRecovery(storage, code);
  assert.equal(readSessionRecovery(storage), null);
});

test('a fresh page resumes the saved invitation only after reusing the matching anonymous identity', () => {
  const startup = source.slice(source.indexOf('const codeFromUrl ='));
  const connect = functionSource('connectAndClaim', 'renderReady');
  assert.match(startup, /readSessionRecovery\(browserStorage\(\)\)/);
  assert.match(startup, /connectAndClaim\(savedSession\.browserUid\)/);
  assert.match(connect, /expectedBrowserUid && expectedBrowserUid !== state\.uid/);
  assert.match(connect, /state\.invitation\.browserUid !== state\.uid/);
});

test('hosted web connects directly to the configured Firebase project and never polls the local center', () => {
  const connect = functionSource('connectAndClaim', 'renderReady');
  const start = functionSource('renderStart', 'refreshServerStatus');
  assert.match(connect, /if \(LOCAL_EMULATOR\)\s*\{\s*const status = await localStatus\(\);[\s\S]*?\}\s*if \(!state\.auth\)/);
  assert.match(connect, /: await loadHostedFirebaseConfig\(\)/);
  assert.match(connect, /if \(LOCAL_EMULATOR\) localRuntime\.connect\(state\.auth, state\.db\)/);
  assert.doesNotMatch(source, /connectAuthEmulator|connectFirestoreEmulator|127\.0\.0\.1|10\.0\.2\.2|demo-registro-rapido/);
  assert.match(start, /prepareHostedStart\(document\.querySelector\('#code-form'\)\)/);
  assert.match(source, /function refreshServerStatus\(\)\s*\{\s*if \(!LOCAL_EMULATOR\) return;/);
  assert.match(source, /validateHostedFirebaseConfig\(module\.default \?\? module\.firebaseConfig\)/);
});

test('hosted connection errors do not claim that localhost or the emulators failed', () => {
  const invitation = functionSource('watchInvitation', 'renderWaiting');
  const session = functionSource('watchSession', 'normalizedReferenceNames');
  const submit = functionSource('submitEntry', 'closeSession');
  assert.match(invitation, /LOCAL_EMULATOR \? 'Se perdió la conexión con Firebase Emulator\.[\s\S]*?'Se perdió la conexión con Firebase\./);
  assert.match(session, /LOCAL_EMULATOR \? 'No se pudo actualizar la sesión de Firebase Emulator\.[\s\S]*?'No se pudo actualizar la sesión de Firebase\./);
  assert.match(submit, /LOCAL_EMULATOR \? 'Firebase Emulator' : 'Firebase'/);
});

test('malformed or inaccessible browser storage disables recovery without throwing', () => {
  const inaccessible = { getItem() { throw new Error('storage disabled'); }, setItem() { throw new Error('storage disabled'); } };
  assert.equal(readSessionRecovery(inaccessible), null);
  assert.equal(saveSessionRecovery(inaccessible, 'A'.repeat(26), 'anon-browser-1'), false);
  const malformed = { getItem: () => '{not json}', removeItem() {} };
  assert.equal(readSessionRecovery(malformed), null);
});
