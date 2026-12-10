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
  doc,
  getDoc,
  getDocs,
  getFirestore,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
} from 'firebase/firestore';

const projectId = 'demo-registro-rapido';
const ownerUid = 'empresa-a';
const otherOwnerUid = 'empresa-b';
let env;

function base32(bytes) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let buffer = 0;
  let bits = 0;
  let output = '';
  for (const byte of bytes) {
    buffer = (buffer << 8) | byte;
    bits += 8;
    while (bits >= 5) {
      bits -= 5;
      output += alphabet[(buffer >> bits) & 31];
    }
  }
  if (bits > 0) output += alphabet[(buffer << (5 - bits)) & 31];
  return output;
}

function newCode() {
  return base32(randomBytes(16));
}

function browser(uid = 'browser-a') {
  return env.authenticatedContext(uid, {
    firebase: { sign_in_provider: 'anonymous' },
    email_verified: false,
  }).firestore();
}

function owner(uid = ownerUid) {
  return env.authenticatedContext(uid, {
    firebase: { sign_in_provider: 'password' },
    email_verified: true,
  }).firestore();
}

function stranger(uid = 'browser-b') {
  return env.authenticatedContext(uid, {
    firebase: { sign_in_provider: 'anonymous' },
    email_verified: false,
  }).firestore();
}

async function seedOwner(uid = ownerUid) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'authProfiles', uid), { empresaId: uid });
  });
}

async function createRequest(uid = 'browser-a', code = newCode()) {
  const db = browser(uid);
  const ref = doc(db, 'quickLinkRequests', code);
  const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
  const batch = writeBatch(db);
  batch.set(ref, {
    browserUid: uid,
    createdAt: serverTimestamp(),
    expiresAt,
    status: 'PENDING',
  });
  batch.set(doc(db, 'quickLinkRequestSlots', uid), { requestId: code, createdAt: serverTimestamp(), expiresAt });
  await batch.commit();
  return code;
}

async function authorize(code, uid = ownerUid, expiryMs = Date.now() + 60 * 60 * 1000) {
  const db = owner(uid);
  const expiresAt = Timestamp.fromMillis(expiryMs);
  const requestRef = doc(db, 'quickLinkRequests', code);
  const sessionRef = doc(db, `companyData/${uid}/quickSessions`, code);
  const lockRef = doc(db, `companyData/${uid}/quickSessionLocks/active`);
  const batch = writeBatch(db);
  batch.update(requestRef, {
    status: 'AUTHORIZED', ownerUid: uid, sessionId: code, authorizedAt: serverTimestamp(),
  });
  batch.set(sessionRef, {
    ownerUid: uid,
    browserUid: 'browser-a',
    requestId: code,
    startedAt: serverTimestamp(),
    expiresAt,
    active: true,
    recordCount: 0,
    lastSubmissionId: '',
  });
  batch.set(lockRef, { sessionId: code, expiresAt });
  await batch.commit();
  return code;
}

function entryData(kind = 'supplier') {
  const data = {
    supplier: { nombreEmpresa: 'Proveedor de prueba' },
    subcontractor: { nombreComercial: 'Subcontrata', oficio: 'Pintura' },
    material: { proveedorId: 'p-1', nombreMaterial: 'Pintura', unidadMedida: 'litro', precioUnitario: 8.5 },
    service: { nombre: 'Limpieza semanal', ubicacion: 'Murcia', fechaInicio: '2026-12-01' },
    project: { nombre: 'Reforma local', ubicacion: 'Murcia', fechaInicio: '2026-12-01' },
    employee: {
      nombre: 'Ana', apellidos: 'Pérez', dni: '12345678Z', oficio: 'Limpieza', jornada: 'COMPLETO',
      telefono: '+34600111222', email: 'ana@example.test', salarioBase: 1200,
      numeroSeguridadSocial: '123456789012', lugarResidencia: 'Murcia', direccionPersonal: 'Calle Uno 1',
    },
  };
  return data[kind];
}

async function createInboxEntry(code, submissionId, kind = 'supplier', data = entryData(kind), uid = ownerUid) {
  const db = browser();
  const sessionRef = doc(db, `companyData/${uid}/quickSessions`, code);
  const entryRef = doc(db, `companyData/${uid}/quickInbox`, submissionId);
  const sessionSnap = await getDoc(sessionRef);
  const oldCount = sessionSnap.data().recordCount;
  const batch = writeBatch(db);
  batch.set(entryRef, {
    companyUid: uid,
    sessionId: code,
    browserUid: 'browser-a',
    submissionId,
    kind,
    data,
    submittedAt: serverTimestamp(),
    status: 'PENDING',
  });
  batch.update(sessionRef, { recordCount: oldCount + 1, lastSubmissionId: submissionId });
  await batch.commit();
  return entryRef;
}

async function seedSession({
  code = newCode(), browserUid = 'browser-a', active = true,
  expiresAt = Timestamp.fromMillis(Date.now() + 60 * 60 * 1000), recordCount = 0,
  uid = ownerUid,
} = {}) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, `companyData/${uid}/quickSessions`, code), {
      ownerUid: uid, browserUid, requestId: code,
      startedAt: Timestamp.fromMillis(Date.now() - 1000), expiresAt,
      active, recordCount, lastSubmissionId: '',
    });
    await setDoc(doc(db, `companyData/${uid}/quickSessionLocks/active`), { sessionId: code, expiresAt });
  });
  return code;
}

before(async () => {
  const rules = await readFile(new URL('./firestore.rules', import.meta.url), 'utf8');
  env = await initializeTestEnvironment({
    projectId,
    firestore: { host: '127.0.0.1', port: 8080, rules },
  });
});

beforeEach(async () => env.clearFirestore());
after(async () => env?.cleanup());

describe('PoC de registro rápido — Emulator Suite', () => {
  it('01 obtiene una identidad anónima real del Auth Emulator', async () => {
    const response = await fetch('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key', {
      method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ returnSecureToken: true }),
    });
    assert.equal(response.status, 200);
    const account = await response.json();
    assert.ok(account.localId);
    const payload = JSON.parse(Buffer.from(account.idToken.split('.')[1], 'base64url').toString('utf8'));
    assert.equal(payload.firebase.sign_in_provider, 'anonymous');
  });

  it('02 genera un código manual aleatorio de 26 caracteres, no un PIN de seis cifras', () => {
    const code = newCode();
    assert.match(code, /^[A-Z2-7]{26}$/);
    assert.notEqual(code, newCode());
  });

  it('03 QR y entrada manual resuelven al mismo documento de solicitud', async () => {
    const codeShownInQr = newCode();
    const codeTypedManually = codeShownInQr;
    await assertSucceeds(createRequest('browser-a', codeShownInQr));
    assert.equal(codeTypedManually, codeShownInQr);
    await assertSucceeds(getDoc(doc(browser(), 'quickLinkRequests', codeTypedManually)));
  });

  it('04 anónimo puede crear solicitud pero no listar las de otros navegadores', async () => {
    const code = newCode();
    await assertSucceeds(createRequest('browser-a', code));
    await assertFails(getDocs(collection(stranger(), 'quickLinkRequests')));
  });

  it('05 propietario verificado autoriza solicitud y crea sesión enlazada atómicamente', async () => {
    await seedOwner();
    const code = await createRequest();
    await assertSucceeds(authorize(code));
    const request = await getDoc(doc(owner(), 'quickLinkRequests', code));
    assert.equal(request.data().ownerUid, ownerUid);
    assert.equal(request.data().status, 'AUTHORIZED');
  });

  it('06 usuario no verificado no puede autorizar', async () => {
    await seedOwner();
    const code = await createRequest();
    const db = env.authenticatedContext(ownerUid, { firebase: { sign_in_provider: 'password' }, email_verified: false }).firestore();
    await assertFails(updateDoc(doc(db, 'quickLinkRequests', code), {
      status: 'AUTHORIZED', ownerUid, sessionId: code, authorizedAt: serverTimestamp(),
    }));
  });

  it('07 navegador no lee registros empresariales existentes', async () => {
    await seedOwner();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/records/employee-1`), { kind: 'employee' });
    });
    await assertFails(getDoc(doc(browser(), `companyData/${ownerUid}/records/employee-1`)));
  });

  it('08 empresa B no puede consultar registros de empresa A', async () => {
    await seedOwner();
    await seedOwner(otherOwnerUid);
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/records/secret`), { kind: 'employee' });
    });
    await assertFails(getDoc(doc(owner(otherOwnerUid), `companyData/${ownerUid}/records/secret`)));
  });

  it('09 navegador no consulta otras empresas ni crea registros directamente', async () => {
    const code = await seedSession();
    await assertFails(getDoc(doc(browser(), `companyData/${otherOwnerUid}/quickSessions/${code}`)));
    await assertFails(setDoc(doc(browser(), `companyData/${ownerUid}/records/new`), { kind: 'employee' }));
  });

  it('10 alta estructurada autorizada entra solo en la bandeja y aumenta contador atómicamente', async () => {
    await seedOwner();
    const code = await seedSession();
    const entry = await createInboxEntry(code, 'submission-001', 'supplier');
    assert.equal((await getDoc(entry)).data().status, 'PENDING');
    assert.equal((await getDoc(doc(browser(), `companyData/${ownerUid}/quickSessions/${code}`))).data().recordCount, 1);
  });

  it('11 rechaza campos arbitrarios y tipos de entidad no permitidos', async () => {
    const code = await seedSession();
    await assertFails(createInboxEntry(code, 'unexpected', 'supplier', { nombreEmpresa: 'X', admin: true }));
    await assertFails(createInboxEntry(code, 'unknown-kind', 'hours', { horas: 8 }));
  });

  it('12 no permite omitir campos obligatorios de empleado ni subir adjuntos', async () => {
    const code = await seedSession();
    const { email, ...incomplete } = entryData('employee');
    await assertFails(createInboxEntry(code, 'incomplete-employee', 'employee', incomplete));
    await assertFails(createInboxEntry(code, 'with-file', 'supplier', { nombreEmpresa: 'X', fileUrl: 'https://example.test/a.pdf' }));
  });

  it('13 exige que alta y contador se escriban en el mismo batch', async () => {
    const code = await seedSession();
    await assertFails(setDoc(doc(browser(), `companyData/${ownerUid}/quickInbox/loose`), {
      companyUid: ownerUid, sessionId: code, browserUid: 'browser-a', submissionId: 'loose',
      kind: 'supplier', data: entryData('supplier'), submittedAt: serverTimestamp(), status: 'PENDING',
    }));
  });

  it('14 bloquea la escritura al llegar a 200 y permite la número 200', async () => {
    const code = await seedSession({ recordCount: 199 });
    await assertSucceeds(createInboxEntry(code, 'submission-200', 'supplier'));
    await assertFails(createInboxEntry(code, 'submission-201', 'supplier'));
  });

  it('15 bloquea sesión caducada y no permite al navegador ampliar su duración', async () => {
    const expired = await seedSession({ expiresAt: Timestamp.fromMillis(Date.now() - 60_000) });
    await assertFails(createInboxEntry(expired, 'expired-write', 'supplier'));
    const active = await seedSession({ code: 'ABCDEFGHIJKLMNOPQRSTUVWXYZ' });
    await assertFails(updateDoc(doc(browser(), `companyData/${ownerUid}/quickSessions/${active}`), {
      expiresAt: Timestamp.fromMillis(Date.now() + 24 * 60 * 60 * 1000),
    }));
  });

  it('16 revocación del propietario detiene nuevas altas', async () => {
    await seedOwner();
    const code = await seedSession();
    await assertSucceeds(updateDoc(doc(owner(), `companyData/${ownerUid}/quickSessions/${code}`), {
      active: false, revokedAt: serverTimestamp(),
    }));
    await assertFails(createInboxEntry(code, 'after-revoke', 'supplier'));
  });

  it('17 no permite dos sesiones activas simultáneas para una empresa', async () => {
    await seedOwner();
    const first = await createRequest('browser-a');
    await assertSucceeds(authorize(first));
    // A different anonymous identity can submit another request; the company lock, rather than
    // the per-browser cooldown, must be what prevents the owner from authorizing it.
    const second = await createRequest('browser-b');
    const db = owner();
    const expiresAt = Timestamp.fromMillis(Date.now() + 60 * 60 * 1000);
    const batch = writeBatch(db);
    batch.update(doc(db, 'quickLinkRequests', second), {
      status: 'AUTHORIZED', ownerUid, sessionId: second, authorizedAt: serverTimestamp(),
    });
    batch.set(doc(db, `companyData/${ownerUid}/quickSessions/${second}`), {
      ownerUid, browserUid: 'browser-b', requestId: second, startedAt: serverTimestamp(),
      expiresAt, active: true, recordCount: 0, lastSubmissionId: '',
    });
    batch.update(doc(db, `companyData/${ownerUid}/quickSessionLocks/active`), { sessionId: second, expiresAt });
    await assertFails(batch.commit());
  });

  it('18 una solicitud solo se puede consumir una vez', async () => {
    await seedOwner();
    const code = await createRequest();
    await assertSucceeds(authorize(code));
    await assertFails(authorize(code));
  });

  it('19 el navegador no puede leer ni alterar el contenido de la bandeja tras enviarlo', async () => {
    const code = await seedSession();
    await createInboxEntry(code, 'immutable', 'supplier');
    await assertFails(updateDoc(doc(browser(), `companyData/${ownerUid}/quickInbox/immutable`), { status: 'IMPORTED' }));
    await assertFails(getDocs(query(collection(browser(), `companyData/${ownerUid}/quickInbox`), where('sessionId', '==', code))));
  });

  it('20 propietario procesa una alta una sola vez; la repetición del mismo ID no crea otra', async () => {
    await seedOwner();
    const code = await seedSession();
    await createInboxEntry(code, 'idempotency-key-1', 'supplier');
    const db = owner();
    const ref = doc(db, `companyData/${ownerUid}/quickInbox/idempotency-key-1`);
    await assertSucceeds(updateDoc(ref, { status: 'IMPORTED', processedAt: serverTimestamp() }));
    await assertFails(updateDoc(ref, { status: 'IMPORTED', processedAt: serverTimestamp() }));
    await assertFails(setDoc(ref, {
      companyUid: ownerUid, sessionId: code, browserUid: 'browser-a', submissionId: 'idempotency-key-1',
      kind: 'supplier', data: entryData('supplier'), submittedAt: serverTimestamp(), status: 'PENDING',
    }));
  });

  it('21 reproduce la limitación: varias identidades anónimas distintas crean solicitudes', async () => {
    for (let i = 0; i < 12; i += 1) {
      await createRequest(`abuser-${i}`);
    }
    let requestCount = 0;
    await env.withSecurityRulesDisabled(async (ctx) => {
      const adminView = await getDocs(collection(ctx.firestore(), 'quickLinkRequests'));
      requestCount = adminView.size;
    });
    assert.equal(requestCount, 12);
  });

  it('22 una identidad solo mantiene una solicitud activa; una repetición inmediata se rechaza', async () => {
    await createRequest('repeat-browser');
    await assertFails(createRequest('repeat-browser'));
  });

  it('23 la misma identidad puede renovar la solicitud después de caducar el cupo temporal', async () => {
    const uid = 'renew-browser';
    const oldCode = await createRequest(uid);
    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), 'quickLinkRequestSlots', uid), {
        expiresAt: Timestamp.fromMillis(Date.now() - 1000),
      });
    });
    const newCodeValue = newCode();
    const db = browser(uid);
    const expiresAt = Timestamp.fromMillis(Date.now() + 4 * 60 * 1000);
    const batch = writeBatch(db);
    batch.set(doc(db, 'quickLinkRequests', newCodeValue), {
      browserUid: uid, createdAt: serverTimestamp(), expiresAt, status: 'PENDING',
    });
    batch.update(doc(db, 'quickLinkRequestSlots', uid), {
      requestId: newCodeValue, createdAt: serverTimestamp(), expiresAt,
    });
    await assertSucceeds(batch.commit());
    assert.notEqual(newCodeValue, oldCode);
  });

  it('24 solicitud caducada no se puede autorizar', async () => {
    await seedOwner();
    const code = newCode();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'quickLinkRequests', code), {
        browserUid: 'browser-a', createdAt: Timestamp.fromMillis(Date.now() - 10 * 60 * 1000),
        expiresAt: Timestamp.fromMillis(Date.now() - 5 * 60 * 1000), status: 'PENDING',
      });
    });
    const db = owner();
    await assertFails(updateDoc(doc(db, 'quickLinkRequests', code), {
      status: 'AUTHORIZED', ownerUid, sessionId: code, authorizedAt: serverTimestamp(),
    }));
  });

  it('25 contador no se puede incrementar sin crear un registro emparejado', async () => {
    const code = await seedSession();
    await assertFails(updateDoc(doc(browser(), `companyData/${ownerUid}/quickSessions/${code}`), {
      recordCount: 1, lastSubmissionId: 'made-up',
    }));
  });

  it('26 dos altas en un batch no pueden saltarse el incremento unitario del contador', async () => {
    const code = await seedSession();
    const db = browser();
    const sessionRef = doc(db, `companyData/${ownerUid}/quickSessions/${code}`);
    const batch = writeBatch(db);
    for (const id of ['bulk-a', 'bulk-b']) batch.set(doc(db, `companyData/${ownerUid}/quickInbox/${id}`), {
      companyUid: ownerUid, sessionId: code, browserUid: 'browser-a', submissionId: id,
      kind: 'supplier', data: entryData('supplier'), submittedAt: serverTimestamp(), status: 'PENDING',
    });
    batch.update(sessionRef, { recordCount: 2, lastSubmissionId: 'bulk-b' });
    await assertFails(batch.commit());
  });

  it('27 navegador activo solo obtiene referencias mínimas de proveedores', async () => {
    const code = await seedSession();
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSupplierReferences/supplier-1`), { name: 'Suministros A' });
      await setDoc(doc(ctx.firestore(), `companyData/${otherOwnerUid}/quickSupplierReferences/private`), { name: 'Privado B' });
    });
    const refs = await getDocs(query(collection(browser(), `companyData/${ownerUid}/quickSupplierReferences`)));
    assert.equal(refs.size, 1);
    assert.deepEqual(Object.keys(refs.docs[0].data()), ['name']);
    await assertFails(getDoc(doc(browser(), `companyData/${otherOwnerUid}/quickSupplierReferences/private`)));
    await assertSucceeds(createInboxEntry(code, 'material-valid', 'material', {
      proveedorId: 'supplier-1', nombreMaterial: 'Pintura', unidadMedida: 'litro', precioUnitario: 8.5,
    }));
    await assertFails(createInboxEntry(code, 'material-foreign', 'material', {
      proveedorId: 'private', nombreMaterial: 'Pintura', unidadMedida: 'litro', precioUnitario: 8.5,
    }));
  });
});
