import assert from 'node:assert/strict';
import test from 'node:test';
import { consumeInvitationToken, isInvitationToken } from './invitation-link.js';

const token = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';

test('consumes a valid invitation fragment and immediately removes it from the URL', () => {
  const location = { hash: `#${token}`, pathname: '/', search: '?source=employee' };
  const calls = [];
  const history = { replaceState: (...args) => calls.push(args) };

  assert.equal(consumeInvitationToken(location, history), token);
  assert.deepEqual(calls, [[null, '', '/?source=employee']]);
});

test('rejects short, malformed and empty tokens without touching browser history', () => {
  for (const hash of ['', '#123456', '#not-a-token', '#ABCDEFGH0JKLMNOPQRSTUVWXYZ']) {
    let replaced = false;
    assert.equal(consumeInvitationToken({ hash, pathname: '/', search: '' }, {
      replaceState: () => { replaced = true; }
    }), null);
    assert.equal(replaced, false);
  }
  assert.equal(isInvitationToken(token), true);
  assert.equal(isInvitationToken('123456'), false);
});
