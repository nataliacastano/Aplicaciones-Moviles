import { after, before, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { randomBytes } from 'node:crypto';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { collection, deleteDoc, doc, getDoc, getDocs, setDoc, serverTimestamp, updateDoc, query, where, Timestamp, writeBatch } from 'firebase/firestore';

const projectId = process.env.QUICK_REGISTRATION_PROJECT_ID || 'demo-registro-rapido';
const firestorePort = Number(process.env.QUICK_REGISTRATION_FIRESTORE_PORT || 8080);
const ownerUid = 'phase1-company-a';
const otherUid = 'phase1-company-b';
let env;

function owner(uid = ownerUid) {
  return env.authenticatedContext(uid, {
    email_verified: true,
    firebase: { sign_in_provider: 'password' },
  }).firestore();
}
function browser(uid = 'phase1-browser') {
  return env.authenticatedContext(uid, {
    email_verified: false,
    firebase: { sign_in_provider: 'anonymous' },
  }).firestore();
}

before(async () => {
  const rulesFile = process.env.QUICK_REGISTRATION_RULES || './firestore-phase1-dev.rules';
  const rules = await readFile(new URL(rulesFile, import.meta.url), 'utf8');
  env = await initializeTestEnvironment({ projectId, firestore: {
    host: process.env.QUICK_REGISTRATION_FIRESTORE_HOST || '127.0.0.1', port: firestorePort, rules
  } });
});
after(async () => env?.cleanup());

describe('Regresión reglas combinadas Fase 1', () => {
  it('conserva los permisos publicados del propietario sin exigir correo verificado', async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, `authProfiles/${ownerUid}`), {
        nombre: 'Admin', apellidos: 'Prueba', empresaId: ownerUid, empresaNombre: 'Empresa Prueba',
        sector: 'Otro', creadaEn: 1, telefono: '', dni: '', cargo: '',
      });
      await setDoc(doc(db, `companyData/${ownerUid}/records/existing-unverified`), {
        kind: 'employee', identity: 'empleado-previo', payload: '{}', hash: 'a'.repeat(64),
        revision: 1, deleted: false, updatedAt: new Date(), deviceId: 'regression-test',
      });
      await setDoc(doc(db, `companyData/${ownerUid}/conflicts/existing-unverified`), {
        sourceRecordId: 'employee:1', kind: 'employee', identity: 'empleado-1', payload: '{}',
        hash: 'b'.repeat(64), deviceId: 'regression-test', createdAt: new Date(),
      });
    });
    const unverifiedOwner = env.authenticatedContext(ownerUid, {
      email_verified: false,
      firebase: { sign_in_provider: 'password' },
    }).firestore();
    await assertSucceeds(getDoc(doc(unverifiedOwner, `authProfiles/${ownerUid}`)));
    await assertSucceeds(updateDoc(doc(unverifiedOwner, `authProfiles/${ownerUid}`), { nombre: 'Administradora' }));
    await assertSucceeds(getDoc(doc(unverifiedOwner, `companyData/${ownerUid}/records/existing-unverified`)));
    await assertSucceeds(setDoc(doc(unverifiedOwner, `companyData/${ownerUid}/records/new-unverified`), {
      kind: 'employee', identity: 'empleado-nuevo', payload: '{}', hash: 'c'.repeat(64),
      revision: 1, deleted: false, updatedAt: serverTimestamp(), deviceId: 'regression-test',
    }));
    await assertSucceeds(getDoc(doc(unverifiedOwner, `companyData/${ownerUid}/conflicts/existing-unverified`)));
    await assertSucceeds(setDoc(doc(unverifiedOwner, `companyData/${ownerUid}/conflicts/new-unverified`), {
      sourceRecordId: 'employee:2', kind: 'employee', identity: 'empleado-2', payload: '{}',
      hash: 'd'.repeat(64), deviceId: 'regression-test', createdAt: serverTimestamp(),
    }));
    const anonymousDb = browser('phase1-anonymous-cannot-read-legacy-data');
    await assertFails(getDoc(doc(anonymousDb, `authProfiles/${ownerUid}`)));
    await assertFails(getDoc(doc(anonymousDb, `companyData/${ownerUid}/records/existing-unverified`)));
    await assertFails(getDoc(doc(anonymousDb, `companyData/${ownerUid}/conflicts/existing-unverified`)));
  });

  it('el propietario conserva lectura y escritura válidas, sin acceso entre empresas', async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `authProfiles/${ownerUid}`), { empresaId: ownerUid });
      await setDoc(doc(ctx.firestore(), `authProfiles/${otherUid}`), { empresaId: otherUid });
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/records/existing`), {
        kind: 'employee', identity: 'empleado-1', payload: '{}', hash: 'a'.repeat(64),
        revision: 1, deleted: false, updatedAt: new Date(), deviceId: 'regression-test',
      });
      await setDoc(doc(ctx.firestore(), `companyData/${otherUid}/records/private`), {
        kind: 'employee', identity: 'privado', payload: '{}', hash: 'b'.repeat(64),
        revision: 1, deleted: false, updatedAt: new Date(), deviceId: 'regression-test',
      });
    });
    const ownDb = owner();
    const record = doc(ownDb, `companyData/${ownerUid}/records/new`);
    await assertSucceeds(getDoc(doc(ownDb, `companyData/${ownerUid}/records/existing`)));
    await assertSucceeds(getDocs(collection(ownDb, `companyData/${ownerUid}/records`)));
    await assertSucceeds(setDoc(record, {
      kind: 'employee', identity: 'empleado-2', payload: '{}', hash: 'c'.repeat(64),
      revision: 1, deleted: false, updatedAt: serverTimestamp(), deviceId: 'regression-test',
    }));
    await assertFails(getDoc(doc(ownDb, `companyData/${otherUid}/records/private`)));
    await assertFails(getDocs(collection(ownDb, `companyData/${otherUid}/records`)));
  });

  it('el navegador anónimo no puede consultar, listar ni crear registros empresariales', async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/records/existing`), { kind: 'employee' });
    });
    const db = browser();
    await assertFails(getDoc(doc(db, `companyData/${ownerUid}/records/existing`)));
    await assertFails(getDocs(collection(db, `companyData/${ownerUid}/records`)));
    await assertFails(setDoc(doc(db, `companyData/${ownerUid}/records/browser`), { kind: 'employee' }));
  });

  it('el navegador puede comprobar su propio envío repetido sin poder sobrescribirlo', async () => {
    const retryCompanyUid = 'phase1-retry-company';
    const retryCode = 'EEEEEEEEEEEEEEEEEEEEEEEEEE';
    const now = Date.now();
    const sessionExpiry = Timestamp.fromMillis(now + 60 * 60 * 1000);
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, `quickInvitations/${retryCode}`), {
        companyUid: retryCompanyUid, ownerUid: retryCompanyUid, durationMinutes: 120,
        createdAt: Timestamp.fromMillis(now - 10 * 60 * 1000), expiresAt: Timestamp.fromMillis(now - 5 * 60 * 1000),
        status: 'AUTHORIZED', browserUid: 'phase1-browser', claimedAt: Timestamp.fromMillis(now - 9 * 60 * 1000),
        confirmedBy: retryCompanyUid, authorizedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
      });
      await setDoc(doc(db, `companyData/${retryCompanyUid}/quickInvitationLocks/active`), { invitationId: retryCode });
      await setDoc(doc(db, `companyData/${retryCompanyUid}/quickSessions/${retryCode}`), {
        companyUid: retryCompanyUid, ownerUid: retryCompanyUid, browserUid: 'phase1-browser', invitationId: retryCode,
        durationMinutes: 120, startedAt: Timestamp.fromMillis(now - 8 * 60 * 1000), expiresAt: sessionExpiry,
        active: true, clientClosed: false, recordCount: 1, lastSubmissionId: 'retry-own',
      });
      await setDoc(doc(db, `companyData/${retryCompanyUid}/quickInbox/retry-own`), {
        companyUid: retryCompanyUid, sessionId: retryCode, browserUid: 'phase1-browser',
        submissionId: 'retry-own', kind: 'supplier', data: { nombreEmpresa: 'Proveedor ficticio' },
        submittedAt: new Date(), status: 'PENDING',
      });
      await setDoc(doc(db, `companyData/${retryCompanyUid}/quickInbox/retry-other`), {
        companyUid: retryCompanyUid, sessionId: retryCode, browserUid: 'other-browser',
        submissionId: 'retry-other', kind: 'supplier', data: { nombreEmpresa: 'Otro proveedor ficticio' },
        submittedAt: new Date(), status: 'PENDING',
      });
    });
    const db = browser();
    const own = doc(db, `companyData/${retryCompanyUid}/quickInbox/retry-own`);
    await assertSucceeds(getDoc(own));
    await assertFails(getDoc(doc(db, `companyData/${retryCompanyUid}/quickInbox/retry-other`)));
    await assertFails(updateDoc(own, { status: 'IMPORTED', processedAt: serverTimestamp() }));
  });

  it('recupera solo una invitación autorizada con sesión vigente y mismo navegador', async () => {
    const activeCode = 'AAAAAAAAAAAAAAAAAAAAAAAAAA';
    const expiredCode = 'BBBBBBBBBBBBBBBBBBBBBBBBBB';
    const revokedCode = 'CCCCCCCCCCCCCCCCCCCCCCCCCC';
    const closedCode = 'DDDDDDDDDDDDDDDDDDDDDDDDDD';
    const now = Date.now();
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      for (const [inviteCode, companyUid, session] of [
        [activeCode, 'phase1-recovery-active', { active: true, clientClosed: false, expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000) }],
        [expiredCode, 'phase1-recovery-expired', { active: true, clientClosed: false, expiresAt: Timestamp.fromMillis(now - 1000) }],
        [revokedCode, 'phase1-recovery-revoked', { active: false, clientClosed: false, expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000) }],
        [closedCode, 'phase1-recovery-closed', { active: true, clientClosed: true, expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000) }],
      ]) {
        await setDoc(doc(db, `quickInvitations/${inviteCode}`), {
          companyUid, ownerUid: companyUid, durationMinutes: 120,
          createdAt: Timestamp.fromMillis(now - 10 * 60 * 1000), expiresAt: Timestamp.fromMillis(now - 5 * 60 * 1000),
          status: 'AUTHORIZED', browserUid: 'phase1-browser', claimedAt: Timestamp.fromMillis(now - 9 * 60 * 1000),
          confirmedBy: companyUid, authorizedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
        });
        await setDoc(doc(db, `companyData/${companyUid}/quickInvitationLocks/active`), { invitationId: inviteCode });
        await setDoc(doc(db, `companyData/${companyUid}/quickSessions/${inviteCode}`), {
          companyUid, ownerUid: companyUid, browserUid: 'phase1-browser', invitationId: inviteCode,
          durationMinutes: 120, startedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
          recordCount: 0, lastSubmissionId: '', ...session,
        });
      }
    });

    await assertSucceeds(getDoc(doc(browser(), `quickInvitations/${activeCode}`)));
    await assertFails(getDoc(doc(browser('phase1-other-browser'), `quickInvitations/${activeCode}`)));
    await assertFails(getDoc(doc(browser(), `quickInvitations/${expiredCode}`)));
    await assertFails(getDoc(doc(browser(), `quickInvitations/${revokedCode}`)));
    await assertFails(getDoc(doc(browser(), `quickInvitations/${closedCode}`)));
  });

  it('permite reconocer el límite pero no incrementar el contador por encima de 200', async () => {
    const companyUid = 'phase1-recovery-limit-company';
    const inviteCode = 'EEEEEEEEEEEEEEEEEEEEEEEEEE';
    const now = Date.now();
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, `quickInvitations/${inviteCode}`), {
        companyUid, ownerUid: companyUid, durationMinutes: 120,
        createdAt: Timestamp.fromMillis(now - 10 * 60 * 1000), expiresAt: Timestamp.fromMillis(now - 5 * 60 * 1000),
        status: 'AUTHORIZED', browserUid: 'phase1-browser', claimedAt: Timestamp.fromMillis(now - 9 * 60 * 1000),
        confirmedBy: companyUid, authorizedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
      });
      await setDoc(doc(db, `companyData/${companyUid}/quickInvitationLocks/active`), { invitationId: inviteCode });
      await setDoc(doc(db, `companyData/${companyUid}/quickSessions/${inviteCode}`), {
        companyUid, ownerUid: companyUid, browserUid: 'phase1-browser', invitationId: inviteCode,
        durationMinutes: 120, startedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
        expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000), active: true, clientClosed: false,
        recordCount: 200, lastSubmissionId: 'limit-reached',
      });
    });

    await assertSucceeds(getDoc(doc(browser(), `quickInvitations/${inviteCode}`)));
    await assertFails(updateDoc(doc(browser(), `companyData/${companyUid}/quickSessions/${inviteCode}`), {
      recordCount: 201, lastSubmissionId: 'limit-reached-2',
    }));
  });

  it('el navegador puede consultar un ID nuevo y enviar atómicamente el empleado y el contador', async () => {
    const nonce = randomBytes(6).toString('hex');
    const companyUid = `phase1-submit-company-${nonce}`;
    const browserUid = `phase1-submit-browser-${nonce}`;
    const inviteCode = 'FFFFFFFFFFFFFFFFFFFFFFFFFF';
    const submissionId = `phase1-submit-employee-${nonce}`;
    const now = Date.now();
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, `authProfiles/${companyUid}`), { empresaId: companyUid });
      await setDoc(doc(db, `quickInvitations/${inviteCode}`), {
        companyUid, ownerUid: companyUid, durationMinutes: 120,
        createdAt: Timestamp.fromMillis(now - 10 * 60 * 1000), expiresAt: Timestamp.fromMillis(now - 5 * 60 * 1000),
        status: 'AUTHORIZED', browserUid, claimedAt: Timestamp.fromMillis(now - 9 * 60 * 1000),
        confirmedBy: companyUid, authorizedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
      });
      await setDoc(doc(db, `companyData/${companyUid}/quickInvitationLocks/active`), { invitationId: inviteCode });
      await setDoc(doc(db, `companyData/${companyUid}/quickSessions/${inviteCode}`), {
        companyUid, ownerUid: companyUid, browserUid, invitationId: inviteCode,
        durationMinutes: 120, startedAt: Timestamp.fromMillis(now - 8 * 60 * 1000),
        expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000), active: true, clientClosed: false,
        recordCount: 0, lastSubmissionId: '',
      });
    });

    const browserDb = browser(browserUid);
    await assertSucceeds(getDoc(doc(browserDb, `quickInvitations/${inviteCode}`)));
    await assertSucceeds(getDoc(doc(browserDb, `companyData/${companyUid}/quickSessions/${inviteCode}`)));
    const inboxRef = doc(browserDb, `companyData/${companyUid}/quickInbox/${submissionId}`);
    const before = await getDoc(inboxRef);
    assert.equal(before.exists(), false);
    await assertFails(getDoc(doc(browser(`${browserUid}-other`), `companyData/${companyUid}/quickInbox/not-the-owner`)));
    await assertFails(getDoc(doc(browserDb, `companyData/${companyUid}-other/quickInbox/not-this-company`)));

    const sessionRef = doc(browserDb, `companyData/${companyUid}/quickSessions/${inviteCode}`);
    const batch = writeBatch(browserDb);
    batch.set(inboxRef, {
      companyUid, sessionId: inviteCode, browserUid, submissionId, kind: 'employee',
      data: { nombre: 'Empleado', apellidos: 'Prueba', dni: '00000000T', oficio: 'Prueba', jornada: 'COMPLETO',
        telefono: '+34600000000', telefonoRegion: 'ES', email: 'empleado@example.test', salarioBase: 1200,
        numeroSeguridadSocial: '123456789012', lugarResidencia: 'Murcia', direccionPersonal: 'Calle Ficticia 1' },
      submittedAt: serverTimestamp(), status: 'PENDING',
    });
    batch.update(sessionRef, { recordCount: 1, lastSubmissionId: submissionId });
    await assertSucceeds(batch.commit());

    const ownerDb = owner(companyUid);
    const ownerSnapshot = await getDoc(doc(ownerDb, `companyData/${companyUid}/quickInbox/${submissionId}`));
    const sessionSnapshot = await getDoc(doc(ownerDb, `companyData/${companyUid}/quickSessions/${inviteCode}`));
    assert.equal(ownerSnapshot.data().status, 'PENDING');
    assert.equal(sessionSnapshot.data().recordCount, 1);
    const pending = await getDocs(query(collection(ownerDb, `companyData/${companyUid}/quickInbox`), where('status', '==', 'PENDING')));
    assert.equal(pending.size, 1);
    const retryCheck = await getDoc(inboxRef);
    assert.equal(retryCheck.exists(), true);
    assert.equal((await getDoc(doc(ownerDb, `companyData/${companyUid}/quickSessions/${inviteCode}`))).data().recordCount, 1);
    await assertSucceeds(getDoc(inboxRef));
    await assertFails(getDoc(doc(browser(`${browserUid}-other`), `companyData/${companyUid}/quickInbox/${submissionId}`)));

    const optionalSubmissionId = `${submissionId}-optional`;
    const optionalRef = doc(browserDb, `companyData/${companyUid}/quickInbox/${optionalSubmissionId}`);
    const optionalBatch = writeBatch(browserDb);
    optionalBatch.set(optionalRef, {
      companyUid, sessionId: inviteCode, browserUid, submissionId: optionalSubmissionId, kind: 'employee',
      data: { nombre: 'Empleado', apellidos: 'Internacional', dni: '00000000T', oficio: 'Prueba', jornada: 'PARCIAL',
        telefono: '+33612345678', telefonoRegion: 'FR', salarioBase: 900, lugarResidencia: 'Lyon', direccionPersonal: 'Rue Fictive 1' },
      submittedAt: serverTimestamp(), status: 'PENDING',
    });
    optionalBatch.update(sessionRef, { recordCount: 2, lastSubmissionId: optionalSubmissionId });
    await assertSucceeds(optionalBatch.commit());
    const international = await getDoc(doc(ownerDb, `companyData/${companyUid}/quickInbox/${optionalSubmissionId}`));
    assert.equal(international.data().data.telefono, '+33612345678');
    assert.equal('email' in international.data().data, false);
    assert.equal('numeroSeguridadSocial' in international.data().data, false);
    assert.equal((await getDoc(doc(ownerDb, `companyData/${companyUid}/quickSessions/${inviteCode}`))).data().recordCount, 2);

    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${companyUid}/quickSessions/${inviteCode}`), { active: false });
    });
    await assertFails(getDoc(doc(browserDb, `companyData/${companyUid}/quickInbox/not-after-session-close`)));
    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${companyUid}/quickSessions/${inviteCode}`), {
        active: true, clientClosed: false, expiresAt: Timestamp.fromMillis(now - 1000),
      });
    });
    await assertFails(getDoc(doc(browserDb, `companyData/${companyUid}/quickInbox/not-after-session-expiry`)));
    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${companyUid}/quickSessions/${inviteCode}`), {
        expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000), recordCount: 200,
      });
    });
    await assertFails(getDoc(doc(browserDb, `companyData/${companyUid}/quickInbox/not-after-limit`)));

    await env.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), `companyData/${companyUid}/quickSessions/${inviteCode}`), {
        recordCount: 0, lastSubmissionId: '', expiresAt: Timestamp.fromMillis(now + 60 * 60 * 1000),
      });
      await updateDoc(doc(ctx.firestore(), `quickInvitations/${inviteCode}`), { status: 'REVOKED' });
    });
    const revokedSubmissionId = `${submissionId}-revoked`;
    await assertFails(getDoc(doc(browserDb, `companyData/${companyUid}/quickInbox/${revokedSubmissionId}`)));
    const revokedBatch = writeBatch(browserDb);
    revokedBatch.set(doc(browserDb, `companyData/${companyUid}/quickInbox/${revokedSubmissionId}`), {
      companyUid, sessionId: inviteCode, browserUid, submissionId: revokedSubmissionId, kind: 'employee',
      data: { nombre: 'No autorizado', apellidos: 'Prueba', dni: '00000000T', oficio: 'Prueba' },
      submittedAt: serverTimestamp(), status: 'PENDING',
    });
    revokedBatch.update(sessionRef, { recordCount: 1, lastSubmissionId: revokedSubmissionId });
    await assertFails(revokedBatch.commit());
    assert.equal((await getDoc(doc(ownerDb, `companyData/${companyUid}/quickSessions/${inviteCode}`))).data().recordCount, 0);
    assert.equal((await getDoc(doc(ownerDb, `companyData/${companyUid}/quickInbox/${revokedSubmissionId}`))).exists(), false);
  });

  it('el administrador lista pendientes solo de su empresa y puede rechazarlos sin dar ese permiso al navegador', async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), `authProfiles/${ownerUid}`), { empresaId: ownerUid });
      await setDoc(doc(ctx.firestore(), `authProfiles/${otherUid}`), { empresaId: otherUid });
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickInbox/pending-a`), {
        companyUid: ownerUid, status: 'PENDING', kind: 'supplier', data: { nombreEmpresa: 'Proveedor ficticio' }, submittedAt: new Date(),
      });
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickInbox/pending-c`), {
        companyUid: ownerUid, status: 'PENDING', kind: 'supplier', data: { nombreEmpresa: 'Proveedor C' }, submittedAt: new Date(),
      });
      await setDoc(doc(ctx.firestore(), `companyData/${otherUid}/quickInbox/private`), {
        companyUid: otherUid, status: 'PENDING', kind: 'supplier', data: { nombreEmpresa: 'Privado' }, submittedAt: new Date(),
      });
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickInbox/imported-b`), {
        companyUid: ownerUid, status: 'IMPORTED', kind: 'supplier', data: { nombreEmpresa: 'Proveedor B' }, submittedAt: new Date(),
      });
      await setDoc(doc(ctx.firestore(), `companyData/${ownerUid}/quickSupplierReferences/stale`), { name: 'Referencia antigua' });
    });
    const inbox = query(collection(owner(), `companyData/${ownerUid}/quickInbox`), where('status', '==', 'PENDING'));
    const pending = await assertSucceeds(getDocs(inbox));
    assert.deepEqual(pending.docs.map((entry) => entry.id).sort(), ['pending-a', 'pending-c']);
    await assertFails(getDocs(collection(owner(), `companyData/${otherUid}/quickInbox`)));
    await assertSucceeds(updateDoc(doc(owner(), `companyData/${ownerUid}/quickInbox/pending-a`), {
      status: 'REJECTED', processedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(browser(), `companyData/${ownerUid}/quickInbox/pending-a`), {
      status: 'IMPORTED', processedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(owner(), `companyData/${ownerUid}/quickInbox/pending-c`), {
      status: 'IMPORTED', processedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(owner(), `companyData/${ownerUid}/quickInbox/imported-b`), {
      status: 'REJECTED', processedAt: serverTimestamp(),
    }));
    await assertSucceeds(getDoc(doc(owner(), `companyData/${ownerUid}/quickSupplierReferences/stale`)));
    await assertSucceeds(deleteDoc(doc(owner(), `companyData/${ownerUid}/quickSupplierReferences/stale`)));
    await assertFails(deleteDoc(doc(owner(otherUid), `companyData/${ownerUid}/quickSupplierReferences/stale`)));
  });
});
