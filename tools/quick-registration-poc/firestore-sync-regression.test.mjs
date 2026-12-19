import { before, after, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, serverTimestamp, disableNetwork, enableNetwork } from 'firebase/firestore';

const projectId = 'demo-registro-rapido';
const host = '127.0.0.1';
const port = Number(process.env.QUICK_REGISTRATION_FIRESTORE_PORT || 8187);
const rulesFile = process.env.SYNC_RULES_FILE || '../../firestore.rules';
const eventAllowed = process.env.SYNC_EXPECT_EVENT !== 'denied';
let env;
before(async () => {
  const rules = await readFile(new URL(rulesFile, import.meta.url), 'utf8');
  env = await initializeTestEnvironment({ projectId, firestore: { host, port, rules } });
});
beforeEach(async () => { await env.clearFirestore(); });
after(async () => { await env?.cleanup(); });
const owner = uid => env.authenticatedContext(uid, { firebase: { sign_in_provider: 'password' }, email_verified: true }).firestore();
const ref = (db, uid, id) => doc(db, 'companyData', uid, 'records', id);
const record = (kind, revision = 1, deleted = false) => ({
  kind, identity: 'test-1', payload: deleted ? '' : JSON.stringify({ id: 1, test: true }),
  hash: deleted ? 'deleted' : 'a'.repeat(64), revision, deleted, updatedAt: serverTimestamp(), deviceId: 'test-device'
});

test('existing record kinds support create, update and tombstone', async () => {
  const db = owner('company-a');
  for (const kind of ['project', 'employee', 'movement', 'shift', 'weeklyTime', 'projectBudget', 'hours', 'task']) {
    const target = ref(db, 'company-a', kind);
    await assertSucceeds(setDoc(target, record(kind)));
    await assertSucceeds(setDoc(target, record(kind, 2)));
    await assertSucceeds(setDoc(target, record(kind, 3, true)));
  }
});
test('nested schedule exceptions, templates and partial collections remain compatible', async () => {
  const db = owner('company-a');
  const cases = [
    ['shift', { id: 1, workerKind: 'EMPLEADO', workerId: 2, projectId: 3, startDate: '2026-12-01', endDate: '2026-12-31', weekdays: '1,3', startTime: '08:00', endTime: '16:00', templateName: 'Mañana', exceptionKind: 'EXCEPCION' }],
    ['weeklyTime', { id: 2, scheduleKind: 'HABITUAL', workerKind: 'EMPLEADO', workerId: 2, projectId: 3, dayOfWeek: 1, startTime: '08:00', endTime: '16:00' }],
    ['movement', { id: 3, projectId: 3, concept: 'Cobro', amountCents: 10000, income: true, paymentStatus: 'PARCIAL', collectionsJson: '[{"id":"p1","date":"2026-12-01","amountCents":2500}]' }],
  ];
  for (const [kind, payload] of cases) {
    const target = ref(db, 'company-a', kind);
    const data = revision => ({ ...record(kind, revision), payload: JSON.stringify(payload) });
    await assertSucceeds(setDoc(target, data(1)));
    await assertSucceeds(setDoc(target, data(2)));
    assert.equal((await getDoc(target)).get('payload'), JSON.stringify(payload));
  }
});
test('event creation follows the deployed allowlist', async () => {
  const db = owner('company-a');
  const target = ref(db, 'company-a', 'event');
  const action = setDoc(target, record('event'));
  await (eventAllowed ? assertSucceeds(action) : assertFails(action));
  if (eventAllowed) {
    await assertSucceeds(setDoc(target, record('event', 2)));
    await assertSucceeds(setDoc(target, record('event', 3, true)));
  } else {
    await env.withSecurityRulesDisabled(async ctx => setDoc(ref(ctx.firestore(), 'company-a', 'event'), record('event')));
    await assertFails(setDoc(target, record('event', 2)));
    await assertFails(setDoc(target, record('event', 2, true)));
  }
});
test('other companies, anonymous browser and unauthenticated clients cannot access records', async () => {
  const target = ref(owner('company-a'), 'company-a', 'project');
  await assertSucceeds(setDoc(target, record('project')));
  for (const db of [owner('company-b'), env.unauthenticatedContext().firestore(),
    env.authenticatedContext('browser', { firebase: { sign_in_provider: 'anonymous' } }).firestore()]) {
    await assertFails(getDoc(ref(db, 'company-a', 'project')));
    await assertFails(setDoc(ref(db, 'company-a', 'other'), record('project')));
  }
});
test('invalid revision, changed identity, extra fields and hard deletes are denied', async () => {
  const db = owner('company-a');
  const target = ref(db, 'company-a', 'project');
  await assertFails(setDoc(target, record('project', 2)));
  await assertSucceeds(setDoc(target, record('project')));
  await assertFails(setDoc(target, { ...record('project', 2), identity: 'changed' }));
  await assertFails(setDoc(target, { ...record('project', 2), extra: true }));
  const { deleteDoc } = await import('firebase/firestore');
  await assertFails(deleteDoc(target));
});
test('queued write is confirmed after reconnecting', async () => {
  const db = owner('company-a');
  await disableNetwork(db);
  const target = ref(db, 'company-a', 'offline');
  const pending = setDoc(target, record('movement'));
  await enableNetwork(db);
  await assertSucceeds(pending);
  assert.equal((await getDoc(target)).get('revision'), 1);
});
