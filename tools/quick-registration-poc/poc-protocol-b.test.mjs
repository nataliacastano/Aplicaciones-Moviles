import { before, after, beforeEach, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { randomBytes } from 'node:crypto';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from '@firebase/rules-unit-testing';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  writeBatch,
} from 'firebase/firestore';

const projectId = 'demo-registro-rapido';
const firestorePort = Number(process.env.QUICK_REGISTRATION_FIRESTORE_PORT || 8080);
const authPort = Number(process.env.QUICK_REGISTRATION_AUTH_PORT || 9099);
const ownerUid = 'empresa-b-a';
const otherOwnerUid = 'empresa-b-b';
let env;

function base32(bytes) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let buffer = 0;
  let bits = 0;
  let output = '';
  for (const byte of bytes) {
    buffer = (buffer << 8) | byte;
    bits += 8;
    while (bits >= 5) { bits -= 5; output += alphabet[(buffer >> bits) & 31]; }
  }
  if (bits > 0) output += alphabet[(buffer << (5 - bits)) & 31];
  return output;
}

function code() { return base32(randomBytes(16)); }
function anon(uid = 'browser-b-1') {
  return env.authenticatedContext(uid, {
    email_verified: false,
    firebase: { sign_in_provider: 'anonymous' },
  }).firestore();
}
function owner(uid = ownerUid) {
  return env.authenticatedContext(uid, {
    email_verified: true,
    firebase: { sign_in_provider: 'password' },
  }).firestore();
}

async function seedOwner(uid = ownerUid) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'authProfiles', uid), { empresaId: uid });
  });
}

async function createInvite(uid = ownerUid, inviteCode = code(), durationMinutes = 120) {
  const db = owner(uid);
  const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
  const batch = writeBatch(db);
  batch.set(doc(db, 'quickInvitations', inviteCode), {
    companyUid: uid,
    ownerUid: uid,
    durationMinutes,
    createdAt: serverTimestamp(),
    expiresAt,
    status: 'READY',
    browserUid: '',
    claimedAt: null,
    confirmedBy: '',
    authorizedAt: null,
  });
  batch.set(doc(db, `companyData/${uid}/quickInvitationLocks/active`), {
    invitationId: inviteCode,
    expiresAt,
  });
  await batch.commit();
  return inviteCode;
}

async function claim(inviteCode, uid = 'browser-b-1') {
  await updateDoc(doc(anon(uid), 'quickInvitations', inviteCode), {
    status: 'CLAIMED', browserUid: uid, claimedAt: serverTimestamp(),
  });
}

async function approve(inviteCode, uid = ownerUid, browserUid = 'browser-b-1', durationMinutes = 120) {
  const db = owner(uid);
  const expiresAt = Timestamp.fromMillis(Date.now() + durationMinutes * 60 * 1000 - 5000);
  const inviteRef = doc(db, 'quickInvitations', inviteCode);
  const batch = writeBatch(db);
  batch.update(inviteRef, {
    status: 'AUTHORIZED', confirmedBy: uid, authorizedAt: serverTimestamp(),
  });
  batch.set(doc(db, `companyData/${uid}/quickSessions/${inviteCode}`), {
    companyUid: uid,
    ownerUid: uid,
    browserUid,
    invitationId: inviteCode,
    durationMinutes,
    startedAt: serverTimestamp(),
    expiresAt,
    active: true,
    clientClosed: false,
    recordCount: 0,
    lastSubmissionId: '',
  });
  await batch.commit();
}

function supplierData() {
  return { nombreEmpresa: 'Proveedor de prueba' };
}

async function submit(codeValue, submissionId, { uid = ownerUid, browserUid = 'browser-b-1', kind = 'supplier', data = supplierData() } = {}) {
  const db = anon(browserUid);
  const sessionRef = doc(db, `companyData/${uid}/quickSessions/${codeValue}`);
  const current = await getDoc(sessionRef);
  const count = current.data().recordCount;
  const batch = writeBatch(db);
  batch.set(doc(db, `companyData/${uid}/quickInbox/${submissionId}`), {
    companyUid: uid,
    sessionId: codeValue,
    browserUid,
    submissionId,
    kind,
    data,
    submittedAt: serverTimestamp(),
    status: 'PENDING',
  });
  batch.update(sessionRef, { recordCount: count + 1, lastSubmissionId: submissionId });
  await batch.commit();
}

async function seedActiveSession({ inviteCode = code(), uid = ownerUid, browserUid = 'browser-b-1', durationMinutes = 120,
  active = true, clientClosed = false, recordCount = 0, expiresAt = Timestamp.fromMillis(Date.now() + 60 * 60 * 1000),
  lockExpiresAt = expiresAt,
} = {}) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'quickInvitations', inviteCode), {
      companyUid: uid, ownerUid: uid, durationMinutes,
      createdAt: Timestamp.fromMillis(Date.now() - 10 * 60 * 1000),
      expiresAt: Timestamp.fromMillis(Date.now() - 5 * 60 * 1000),
      status: 'AUTHORIZED', browserUid, claimedAt: Timestamp.fromMillis(Date.now() - 9 * 60 * 1000),
      confirmedBy: uid, authorizedAt: Timestamp.fromMillis(Date.now() - 8 * 60 * 1000),
    });
    await setDoc(doc(db, `companyData/${uid}/quickInvitationLocks/active`), { invitationId: inviteCode, expiresAt: lockExpiresAt });
    await setDoc(doc(db, `companyData/${uid}/quickSessions/${inviteCode}`), {
      companyUid: uid, ownerUid: uid, browserUid, invitationId: inviteCode, durationMinutes,
      startedAt: Timestamp.fromMillis(Date.now() - 1000), expiresAt,
      active, clientClosed, recordCount, lastSubmissionId: '',
    });
  });
  return inviteCode;
}

before(async () => {
  const rulesFile = process.env.QUICK_REGISTRATION_RULES || '../../firestore.rules';
  const rules = await readFile(new URL(rulesFile, import.meta.url), 'utf8');
  env = await initializeTestEnvironment({
    projectId,
    firestore: { host: process.env.QUICK_REGISTRATION_FIRESTORE_HOST || '127.0.0.1', port: firestorePort, rules },
  });
});
beforeEach(async () => env.clearFirestore());
after(async () => env?.cleanup());

describe('PoC protocolo B — invitación generada por Android', () => {
  it('01 Auth Emulator entrega una identidad anónima para el navegador', async () => {
    const response = await fetch(`http://127.0.0.1:${authPort}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key`, {
      method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ returnSecureToken: true }),
    });
    assert.equal(response.status, 200);
    const account = await response.json();
    assert.ok(account.localId);
    const payload = JSON.parse(Buffer.from(account.idToken.split('.')[1], 'base64url').toString('utf8'));
    assert.equal(payload.firebase.sign_in_provider, 'anonymous');
  });

  it('02 el código tiene 128 bits aleatorios efectivos en 26 caracteres Base32', () => {
    const first = code();
    assert.match(first, /^[A-Z2-7]{26}$/);
    assert.notEqual(first, code());
  });

  it('03 el enlace usa el fragmento para no enviar el token en la petición HTTP', () => {
    const token = code();
    const link = new URL(`https://hosting.example.test/registro#${token}`);
    assert.equal(link.hash.slice(1), token);
    assert.equal(link.pathname, '/registro');
  });

  it('04 propietario verificado crea invitación y bloqueo en una escritura atómica', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    const invite = await getDoc(doc(owner(), 'quickInvitations', inviteCode));
    const lock = await getDoc(doc(owner(), `companyData/${ownerUid}/quickInvitationLocks/active`));
    assert.equal(invite.data().status, 'READY');
    assert.equal(lock.data().invitationId, inviteCode);
  });

  it('05 identidad anónima no puede crear invitaciones ni solicitudes públicas', async () => {
    await assertFails(setDoc(doc(anon(), 'quickInvitations', code()), { status: 'READY' }));
    await assertFails(setDoc(doc(anon(), 'quickLinkRequests', code()), { browserUid: 'browser-b-1' }));
    await assertFails(setDoc(doc(anon(), `companyData/${ownerUid}/quickInvitationLocks/active`), { invitationId: code() }));
  });

  it('06 invitaciones no se pueden enumerar, solo leer mediante el código exacto', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await assertSucceeds(getDoc(doc(anon(), 'quickInvitations', inviteCode)));
    await assertFails(getDocs(collection(anon(), 'quickInvitations')));
    await assertFails(getDoc(doc(anon(), 'quickInvitations', code())));
  });

  it('07 QR/enlace temporal y código manual conducen a la misma invitación', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    const qrFragment = new URL(`https://hosting.example.test/registro#${inviteCode}`).hash.slice(1);
    const manualEntry = inviteCode;
    assert.equal(qrFragment, manualEntry);
    await assertSucceeds(getDoc(doc(anon(), 'quickInvitations', manualEntry)));
  });

  it('08 reclamación anónima válida cambia READY a CLAIMED una sola vez', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await assertSucceeds(claim(inviteCode));
    await assertFails(claim(inviteCode, 'browser-b-2'));
  });

  it('09 identidad anónima no puede aprobarse a sí misma', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    const db = anon();
    await assertFails(updateDoc(doc(db, 'quickInvitations', inviteCode), {
      status: 'AUTHORIZED', confirmedBy: 'browser-b-1', authorizedAt: serverTimestamp(),
    }));
  });

  it('10 antes de confirmar desde Android no existen permisos de sesión, bandeja ni referencias', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await assertFails(getDoc(doc(anon(), `companyData/${ownerUid}/quickSessions/${inviteCode}`)));
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickSupplierReferences`)));
    await assertFails(submit(inviteCode, 'premature-entry').then(() => assert.fail('debe denegarse')));
  });

  it('11 propietario confirma desde Android y crea la sesión vinculada en el mismo batch', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await assertSucceeds(approve(inviteCode));
    const session = await getDoc(doc(anon(), `companyData/${ownerUid}/quickSessions/${inviteCode}`));
    assert.equal(session.data().browserUid, 'browser-b-1');
    assert.equal(session.data().active, true);
  });

  it('12 administrador de otra empresa no puede confirmar ni leer la invitación', async () => {
    await seedOwner();
    await seedOwner(otherOwnerUid);
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await assertFails(approve(inviteCode, otherOwnerUid));
    await assertFails(getDoc(doc(owner(otherOwnerUid), 'quickInvitations', inviteCode)));
  });

  it('13 dos navegadores que reclaman a la vez no pueden consumir dos veces la invitación', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    const outcomes = await Promise.allSettled([
      claim(inviteCode, 'race-browser-a'),
      claim(inviteCode, 'race-browser-b'),
    ]);
    assert.equal(outcomes.filter((result) => result.status === 'fulfilled').length, 1);
    assert.equal(outcomes.filter((result) => result.status === 'rejected').length, 1);
  });

  it('14 invitación caducada no se puede reclamar ni aprobar', async () => {
    await seedOwner();
    const inviteCode = code();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'quickInvitations', inviteCode), {
        companyUid: ownerUid, ownerUid, durationMinutes: 120,
        createdAt: Timestamp.fromMillis(Date.now() - 10 * 60 * 1000),
        expiresAt: Timestamp.fromMillis(Date.now() - 5 * 60 * 1000),
        status: 'READY', browserUid: '', claimedAt: null, confirmedBy: '', authorizedAt: null,
      });
    });
    await assertFails(getDoc(doc(anon(), 'quickInvitations', inviteCode)));
    await assertFails(claim(inviteCode));
  });

  it('15 invitación rechazada no habilita sesión y permite emitir una nueva', async () => {
    await seedOwner();
    const oldCode = await createInvite();
    await claim(oldCode);
    await assertSucceeds(updateDoc(doc(owner(), 'quickInvitations', oldCode), { status: 'REJECTED' }));
    const newCode = code();
    const db = owner();
    const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
    const batch = writeBatch(db);
    batch.set(doc(db, 'quickInvitations', newCode), {
      companyUid: ownerUid, ownerUid, durationMinutes: 120, createdAt: serverTimestamp(), expiresAt,
      status: 'READY', browserUid: '', claimedAt: null, confirmedBy: '', authorizedAt: null,
    });
    batch.update(doc(db, `companyData/${ownerUid}/quickInvitationLocks/active`), { invitationId: newCode, expiresAt });
    await assertSucceeds(batch.commit());
    await assertFails(getDoc(doc(anon(), `companyData/${ownerUid}/quickSessions/${oldCode}`)));
  });

  it('16 una reclamación que caduca antes de confirmarse ya no puede aprobarse', async () => {
    await seedOwner();
    const inviteCode = code();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'quickInvitations', inviteCode), {
        companyUid: ownerUid, ownerUid, durationMinutes: 120,
        createdAt: Timestamp.fromMillis(Date.now() - 10 * 60 * 1000),
        expiresAt: Timestamp.fromMillis(Date.now() - 1000), status: 'CLAIMED',
        browserUid: 'browser-b-1', claimedAt: Timestamp.fromMillis(Date.now() - 6 * 60 * 1000),
        confirmedBy: '', authorizedAt: null,
      });
    });
    await assertFails(approve(inviteCode));
  });

  it('17 una empresa no puede tener dos invitaciones pendientes simultáneas', async () => {
    await seedOwner();
    await createInvite();
    const second = code();
    const db = owner();
    const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
    const batch = writeBatch(db);
    batch.set(doc(db, 'quickInvitations', second), {
      companyUid: ownerUid, ownerUid, durationMinutes: 60, createdAt: serverTimestamp(), expiresAt,
      status: 'READY', browserUid: '', claimedAt: null, confirmedBy: '', authorizedAt: null,
    });
    batch.update(doc(db, `companyData/${ownerUid}/quickInvitationLocks/active`), { invitationId: second, expiresAt });
    await assertFails(batch.commit());
  });

  it('18 acepta las duraciones acordadas de 30, 60 y 120 minutos', async () => {
    for (const [index, duration] of [30, 60, 120].entries()) {
      const uid = `empresa-duracion-${duration}`;
      await seedOwner(uid);
      const inviteCode = await createInvite(uid, undefined, duration);
      await claim(inviteCode, `browser-duration-${index}`);
      await assertSucceeds(approve(inviteCode, uid, `browser-duration-${index}`, duration));
    }
  });

  it('19 duración queda limitada a las opciones permitidas y a dos horas como máximo', async () => {
    await seedOwner();
    const inviteCode = code();
    const db = owner();
    const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
    const batch = writeBatch(db);
    batch.set(doc(db, 'quickInvitations', inviteCode), {
      companyUid: ownerUid, ownerUid, durationMinutes: 90, createdAt: serverTimestamp(), expiresAt,
      status: 'READY', browserUid: '', claimedAt: null, confirmedBy: '', authorizedAt: null,
    });
    batch.set(doc(db, `companyData/${ownerUid}/quickInvitationLocks/active`), { invitationId: inviteCode, expiresAt });
    await assertFails(batch.commit());
  });

  it('20 no permite extender la caducidad de la invitación desde navegador o dueño', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await assertFails(updateDoc(doc(anon(), 'quickInvitations', inviteCode), {
      expiresAt: Timestamp.fromMillis(Date.now() + 24 * 60 * 60 * 1000),
    }));
    await assertFails(updateDoc(doc(owner(), 'quickInvitations', inviteCode), {
      expiresAt: Timestamp.fromMillis(Date.now() + 24 * 60 * 60 * 1000),
    }));
  });

  it('21 invitación con código desconocido no crea solicitud ni produce escrituras', async () => {
    const db = anon('no-invite-1');
    await assertFails(setDoc(doc(db, `companyData/${ownerUid}/quickInbox/no-invite`), {
      companyUid: ownerUid, sessionId: code(), browserUid: 'no-invite-1', submissionId: 'no-invite',
      kind: 'supplier', data: supplierData(), submittedAt: serverTimestamp(), status: 'PENDING',
    }));
    await assertFails(setDoc(doc(db, 'quickLinkRequests', code()), { browserUid: 'no-invite-1' }));
  });

  it('22 múltiples identidades anónimas sin invitación no pueden crear solicitudes', async () => {
    const attempts = [];
    for (let i = 0; i < 12; i += 1) {
      const db = anon(`no-invite-${i}`);
      attempts.push(assertFails(setDoc(doc(db, 'quickLinkRequests', code()), { browserUid: `no-invite-${i}` })));
      attempts.push(assertFails(setDoc(doc(db, 'quickInvitations', code()), { ownerUid: `no-invite-${i}` })));
    }
    await Promise.all(attempts);
  });

  it('23 crear un proveedor, servicio o empleado solo es posible tras confirmación', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await assertFails(submit(inviteCode, 'not-authorized').then(() => assert.fail('debe denegarse')));
    await approve(inviteCode);
    await assertSucceeds(submit(inviteCode, 'authorized-supplier'));
  });

  it('24 el navegador no puede consultar registros de su empresa ni de otra empresa', async () => {
    await seedOwner();
    await seedOwner(otherOwnerUid);
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await approve(inviteCode);
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/records/private-a`), { value: 'A' });
      await setDoc(doc(ctx.firestore(), `companyData/${otherOwnerUid}/records/private-b`), { value: 'B' });
    });
    await assertFails(getDoc(doc(anon(), `companyData/${ownerUid}/records/private-a`)));
    await assertFails(getDoc(doc(anon(), `companyData/${otherOwnerUid}/records/private-b`)));
    await assertFails(setDoc(doc(anon(), `companyData/${ownerUid}/records/browser-write`), { value: 'X' }));
    await assertFails(updateDoc(doc(anon(), `companyData/${ownerUid}/records/private-a`), { value: 'changed' }));
    await assertFails((await import('firebase/firestore')).deleteDoc(doc(anon(), `companyData/${ownerUid}/records/private-a`)));
  });

  it('25 bandeja solo acepta claves y tipos expresamente permitidos', async () => {
    const inviteCode = await seedActiveSession();
    await assertFails(submit(inviteCode, 'extra-field', { data: { nombreEmpresa: 'X', admin: true } }));
    await assertFails(submit(inviteCode, 'unknown-kind', { kind: 'hours', data: { hours: 2 } }));
  });

  it('26 contador rechaza manipulación independiente y lote con dos altas', async () => {
    const inviteCode = await seedActiveSession();
    const db = anon();
    const sessionRef = doc(db, `companyData/${ownerUid}/quickSessions/${inviteCode}`);
    await assertFails(updateDoc(sessionRef, { recordCount: 1, lastSubmissionId: 'fake' }));
    const batch = writeBatch(db);
    for (const id of ['bulk-b1', 'bulk-b2']) batch.set(doc(db, `companyData/${ownerUid}/quickInbox/${id}`), {
      companyUid: ownerUid, sessionId: inviteCode, browserUid: 'browser-b-1', submissionId: id,
      kind: 'supplier', data: supplierData(), submittedAt: serverTimestamp(), status: 'PENDING',
    });
    batch.update(sessionRef, { recordCount: 2, lastSubmissionId: 'bulk-b2' });
    await assertFails(batch.commit());
  });

  it('27 límite de 200: permite la última alta y rechaza la 201', async () => {
    const inviteCode = await seedActiveSession({ recordCount: 199 });
    await assertSucceeds(submit(inviteCode, 'submission-200'));
    await assertFails(submit(inviteCode, 'submission-201'));
  });

  it('27b sesión autorizada acepta un empleado válido con correo y NSS omitidos', async () => {
    const inviteCode = await seedActiveSession();
    await assertSucceeds(submit(inviteCode, 'employee-optional-fields', {
      kind: 'employee',
      data: {
        nombre: 'Ana', apellidos: 'Pérez', dni: '12345678Z', oficio: 'Peluquera',
        jornada: 'COMPLETO', telefono: '+34600111222', telefonoRegion: 'ES', salarioBase: 1200,
        lugarResidencia: 'Murcia', direccionPersonal: 'Calle Mayor 1',
      },
    }));
  });

  it('27c valida los seis tipos y rechaza payloads manipulados sin alterar el contador', async () => {
    await seedOwner();
    const inviteCode = await seedActiveSession();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSupplierReferences/1`), { name: 'Proveedor válido' });
    });
    const records = [
      ['employee', {
        nombre: 'Ana', apellidos: 'Pérez', dni: '12345678Z', oficio: 'Peluquera', jornada: 'COMPLETO',
        telefono: '+34600111222', telefonoRegion: 'ES', salarioBase: 1200, lugarResidencia: 'Murcia', direccionPersonal: 'Calle Mayor 1',
      }],
      ['subcontractor', { nombreComercial: 'Electricidad Sur', oficio: 'Electricista', telefono: '+34600111222', tarifaHoraPorDefecto: 45 }],
      ['supplier', { nombreEmpresa: 'Suministros Murcia', email: 'ventas@example.test' }],
      ['material', { proveedorId: '1', nombreMaterial: 'Cable', unidadMedida: 'metro', precioUnitario: 2.5 }],
      ['service', { nombre: 'Mantenimiento semanal', ubicacion: 'Murcia', fechaInicio: '2026-12-11' }],
      ['project', { nombre: 'Apertura peluquería', ubicacion: 'Murcia', fechaInicio: '2024-02-29', fechaFin: '2024-03-01' }],
    ];
    for (const [index, [kind, data]] of records.entries()) {
      await assertSucceeds(submit(inviteCode, `valid-${index}`, { kind, data }));
    }
    const invalidRecords = [
      ['employee', { ...records[0][1], direccionPersonal: 'x'.repeat(241) }],
      ['subcontractor', { ...records[1][1], oficio: 'x'.repeat(101) }],
      ['supplier', { nombreEmpresa: 'x'.repeat(121) }],
      ['material', { ...records[3][1], precioUnitario: 1_000_000_001 }],
      ['service', { ...records[4][1], fechaInicio: '2026-02-31' }],
      ['project', { ...records[5][1], fechaFin: '2025-02-29' }],
      ['project', { ...records[5][1], fechaFin: '2024-02-28' }],
    ];
    for (const [index, [kind, data]] of invalidRecords.entries()) {
      await assertFails(submit(inviteCode, `invalid-${index}`, { kind, data }));
    }
    assert.equal((await getDoc(doc(owner(), `companyData/${ownerUid}/quickSessions/${inviteCode}`))).data().recordCount, 6);
  });

  it('28 revocación del administrador y cierre del navegador detienen escrituras', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await approve(inviteCode);
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSupplierReferences/supplier-revoked`), { name: 'Referencia de prueba' });
    });
    const db = owner();
    const batch = writeBatch(db);
    batch.update(doc(db, 'quickInvitations', inviteCode), { status: 'REVOKED' });
    batch.update(doc(db, `companyData/${ownerUid}/quickSessions/${inviteCode}`), {
      active: false, revokedAt: serverTimestamp(),
    });
    await assertSucceeds(batch.commit());
    await assertFails(submit(inviteCode, 'revoked-write'));
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickSupplierReferences`)));

    const second = await seedActiveSession({ inviteCode: 'BBBBBBBBBBBBBBBBBBBBBBBBBB', clientClosed: false });
    await assertSucceeds(updateDoc(doc(anon(), `companyData/${ownerUid}/quickSessions/${second}`), { clientClosed: true }));
    await assertFails(submit(second, 'closed-write'));
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickSupplierReferences`)));
  });

  it('29 mismo código no puede volver a reclamarse tras autorizar', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await approve(inviteCode);
    await assertFails(claim(inviteCode, 'replay-browser'));
  });

  it('30 navegador activo solo lee nombres mínimos de proveedores', async () => {
    await seedOwner();
    const inviteCode = await seedActiveSession();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSupplierReferences/supplier-b1`), { name: 'Suministros A' });
      await setDoc(doc(ctx.firestore(), `companyData/${otherOwnerUid}/quickSupplierReferences/secret`), { name: 'Privado B' });
    });
    const refs = await getDocs(collection(anon(), `companyData/${ownerUid}/quickSupplierReferences`));
    assert.equal(refs.size, 1);
    assert.equal(refs.docs[0].id, 'supplier-b1');
    assert.deepEqual(Object.keys(refs.docs[0].data()), ['name']);
    const ownerReference = doc(anon(), `companyData/${ownerUid}/quickSupplierReferences/supplier-b1`);
    await assertFails(getDoc(doc(anon(), `companyData/${otherOwnerUid}/quickSupplierReferences/secret`)));
    await assertFails(setDoc(doc(anon(), `companyData/${ownerUid}/quickSupplierReferences/browser-added`), { name: 'No autorizado' }));
    await assertFails(updateDoc(ownerReference, { name: 'Nombre alterado' }));
    await assertFails(deleteDoc(ownerReference));
    await assertFails(setDoc(doc(owner(), `companyData/${ownerUid}/quickSupplierReferences/excess-data`), {
      name: 'Suministros A', cif: 'B00000000', telefono: '600000000', email: 'proveedor@example.test',
    }));
    await assertSucceeds(submit(inviteCode, 'material-b1', {
      kind: 'material',
      data: { proveedorId: 'supplier-b1', nombreMaterial: 'Pintura', unidadMedida: 'litro', precioUnitario: 8.5 },
    }));
    await assertFails(submit(inviteCode, 'material-b2', {
      kind: 'material',
      data: { proveedorId: 'secret', nombreMaterial: 'Pintura', unidadMedida: 'litro', precioUnitario: 8.5 },
    }));
    await assertSucceeds(deleteDoc(doc(owner(), `companyData/${ownerUid}/quickSupplierReferences/supplier-b1`)));
  });

  it('30b referencias exigen invitación autorizada y el bloqueo vigente', async () => {
    const inviteCode = await seedActiveSession();
    const referencePath = `companyData/${ownerUid}/quickSupplierReferences/supplier-safe`;
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), referencePath), { name: 'Suministros A' });
    });
    await assertSucceeds(getDoc(doc(anon(), referencePath)));
    assert.equal((await getDocs(collection(anon(), `companyData/${ownerUid}/quickSupplierReferences`))).size, 1);

    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickInvitationLocks/active`), {
        invitationId: 'CCCCCCCCCCCCCCCCCCCCCCCCCC',
      });
    });
    await assertFails(getDoc(doc(anon(), referencePath)));

    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickInvitationLocks/active`), {
        invitationId: inviteCode,
      });
      await updateDoc(doc(ctx.firestore(), `quickInvitations/${inviteCode}`), { status: 'REVOKED' });
    });
    await assertFails(getDoc(doc(anon(), referencePath)));
  });

  it('30c navegador autorizado solo consulta oficios y unidades mínimos de su empresa', async () => {
    await seedOwner();
    const inviteCode = await seedActiveSession();
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, `companyData/${ownerUid}/quickTradeReferences/trade-a`), { name: 'Electricista' });
      await setDoc(doc(db, `companyData/${ownerUid}/quickUnitReferences/unit-a`), { name: 'm²' });
      await setDoc(doc(db, `companyData/${ownerUid}/quickSupplierReferences/supplier-b1`), { name: 'Suministros A' });
      await setDoc(doc(db, `companyData/${otherOwnerUid}/quickTradeReferences/private`), { name: 'Privado B' });
    });

    const trades = await getDocs(collection(anon(), `companyData/${ownerUid}/quickTradeReferences`));
    const units = await getDocs(collection(anon(), `companyData/${ownerUid}/quickUnitReferences`));
    assert.deepEqual(trades.docs.map((item) => item.data()), [{ name: 'Electricista' }]);
    assert.deepEqual(units.docs.map((item) => item.data()), [{ name: 'm²' }]);
    await assertFails(getDoc(doc(anon(), `companyData/${otherOwnerUid}/quickTradeReferences/private`)));
    await assertFails(setDoc(doc(anon(), `companyData/${ownerUid}/quickUnitReferences/browser`), { name: 'No autorizado' }));
    await assertFails(setDoc(doc(owner(), `companyData/${ownerUid}/quickUnitReferences/excess-write`), { name: 'kg', precio: 4 }));
    const ownerReference = doc(owner(), `companyData/${ownerUid}/quickTradeReferences/owner-added`);
    await assertSucceeds(setDoc(ownerReference, { name: 'Albañil' }));
    await assertFails(deleteDoc(ownerReference));
    await assertSucceeds(submit(inviteCode, 'material-with-reused-unit', {
      kind: 'material',
      data: { proveedorId: 'supplier-b1', nombreMaterial: 'Mortero', unidadMedida: 'm²', precioUnitario: 8.5 },
    }));

    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSessions/${inviteCode}`), {
        expiresAt: Timestamp.fromMillis(Date.now() - 1000),
      });
    });
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickTradeReferences`)));
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickUnitReferences`)));
    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSessions/${inviteCode}`), {
        expiresAt: Timestamp.fromMillis(Date.now() + 60 * 60 * 1000),
      });
      await updateDoc(doc(ctx.firestore(), `quickInvitations/${inviteCode}`), { status: 'REVOKED' });
    });
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickTradeReferences`)));
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickUnitReferences`)));
  });

  it('30d recupera una invitación autorizada vencida solo con sesión activa del mismo navegador', async () => {
    const activeCode = await seedActiveSession();
    await assertSucceeds(getDoc(doc(anon(), `quickInvitations/${activeCode}`)));
    await assertFails(getDoc(doc(anon('other-browser'), `quickInvitations/${activeCode}`)));

    const expiredCode = await seedActiveSession({
      uid: 'expired-company', expiresAt: Timestamp.fromMillis(Date.now() - 1000),
    });
    await assertFails(getDoc(doc(anon(), `quickInvitations/${expiredCode}`)));

    const closedCode = await seedActiveSession({ uid: 'closed-company', clientClosed: true });
    await assertFails(getDoc(doc(anon(), `quickInvitations/${closedCode}`)));

    const revokedCode = await seedActiveSession({ uid: 'revoked-company', active: false });
    await assertFails(getDoc(doc(anon(), `quickInvitations/${revokedCode}`)));
  });

  it('31 dueño no verificado no puede generar invitaciones', async () => {
    await seedOwner();
    const unverifiedOwner = env.authenticatedContext(ownerUid, {
      email_verified: false, firebase: { sign_in_provider: 'password' },
    }).firestore();
    const inviteCode = code();
    const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
    const batch = writeBatch(unverifiedOwner);
    batch.set(doc(unverifiedOwner, 'quickInvitations', inviteCode), {
      companyUid: ownerUid, ownerUid, durationMinutes: 120, createdAt: serverTimestamp(), expiresAt,
      status: 'READY', browserUid: '', claimedAt: null, confirmedBy: '', authorizedAt: null,
    });
    batch.set(doc(unverifiedOwner, `companyData/${ownerUid}/quickInvitationLocks/active`), {
      invitationId: inviteCode, expiresAt,
    });
    await assertFails(batch.commit());
  });

  it('32 un propietario no puede generar otra invitación mientras su sesión esté activa', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await approve(inviteCode);
    await assertFails(createInvite());
  });

  it('33 una invitación caducada permite generar otra invitación nueva', async () => {
    await seedOwner();
    const oldCode = code();
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      const expiredAt = Timestamp.fromMillis(Date.now() - 60_000);
      await setDoc(doc(db, 'quickInvitations', oldCode), {
        companyUid: ownerUid, ownerUid, durationMinutes: 120,
        createdAt: Timestamp.fromMillis(Date.now() - 10 * 60 * 1000), expiresAt: expiredAt,
        status: 'READY', browserUid: '', claimedAt: null, confirmedBy: '', authorizedAt: null,
      });
      await setDoc(doc(db, `companyData/${ownerUid}/quickInvitationLocks/active`), { invitationId: oldCode, expiresAt: expiredAt });
    });
    await assertSucceeds(createInvite());
  });

  it('34 una sesión activa impide sustituir la invitación aunque el código de invitación caduque', async () => {
    const inviteCode = await seedActiveSession({
      expiresAt: Timestamp.fromMillis(Date.now() + 60 * 60 * 1000),
      lockExpiresAt: Timestamp.fromMillis(Date.now() - 1000),
    });
    await assertFails(createInvite());
    assert.ok(inviteCode);
  });

  it('35 una sesión caducada permite crear una nueva invitación', async () => {
    await seedOwner();
    const expiredSession = await seedActiveSession({
      expiresAt: Timestamp.fromMillis(Date.now() - 1000),
      lockExpiresAt: Timestamp.fromMillis(Date.now() - 1000),
    });
    await assertFails(submit(expiredSession, 'expired-session-write'));
    await assertFails(getDocs(collection(anon(), `companyData/${ownerUid}/quickSupplierReferences`)));
    await assertSucceeds(createInvite());
  });

  it('36 no se puede ampliar la sesión desde navegador o administrador', async () => {
    await seedOwner();
    const inviteCode = await createInvite();
    await claim(inviteCode);
    await approve(inviteCode);
    const extendedExpiry = Timestamp.fromMillis(Date.now() + 24 * 60 * 60 * 1000);
    await assertFails(updateDoc(doc(anon(), `companyData/${ownerUid}/quickSessions/${inviteCode}`), { expiresAt: extendedExpiry }));
    await assertFails(updateDoc(doc(owner(), `companyData/${ownerUid}/quickSessions/${inviteCode}`), { expiresAt: extendedExpiry }));
  });

  it('37 envío repetido con el mismo ID no permite duplicar ni actualizar la bandeja', async () => {
    const inviteCode = await seedActiveSession();
    await assertSucceeds(submit(inviteCode, 'same-id'));
    await assertFails(submit(inviteCode, 'same-id'));
  });

  it('37b el navegador consulta un ID de reintento solo durante su sesión y nunca lee altas ajenas', async () => {
    const inviteCode = await seedActiveSession();
    const db = anon();
    const missing = doc(db, `companyData/${ownerUid}/quickInbox/not-created-yet`);
    await assertSucceeds(getDoc(missing));
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickInbox/another-browser`), {
        companyUid: ownerUid, sessionId: inviteCode, browserUid: 'different-browser',
        submissionId: 'another-browser', kind: 'supplier', data: { nombreEmpresa: 'Privado' },
        submittedAt: new Date(), status: 'PENDING',
      });
    });
    await assertFails(getDoc(doc(db, `companyData/${ownerUid}/quickInbox/another-browser`)));
    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSessions/${inviteCode}`), { recordCount: 200 });
    });
    await assertFails(getDoc(missing));
    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSessions/${inviteCode}`), {
        active: false, revokedAt: new Date(), recordCount: 0,
      });
    });
    await assertFails(getDoc(missing));
  });

  it('38 el dueño no puede consultar o modificar invitaciones de otra empresa', async () => {
    await seedOwner();
    await seedOwner(otherOwnerUid);
    const inviteCode = await createInvite();
    await assertFails(getDoc(doc(owner(otherOwnerUid), 'quickInvitations', inviteCode)));
    await assertFails(updateDoc(doc(owner(otherOwnerUid), 'quickInvitations', inviteCode), { status: 'REVOKED' }));
  });
});
