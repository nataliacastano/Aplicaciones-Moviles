import assert from 'node:assert/strict';
import test from 'node:test';
import { suggestedQuickRegistrationKind } from './quick-registration-source.js';

test('only the six supported quick-registration kinds can be suggested from a link', () => {
  for (const kind of ['employee', 'subcontractor', 'supplier', 'material', 'service', 'project']) {
    assert.equal(suggestedQuickRegistrationKind(`?kind=${kind}`), kind);
  }
});

test('missing or manipulated kind hints fall back to no category', () => {
  for (const search of ['', '?kind=movement', '?kind=employee&kind=service', '?kind=%3Cscript%3E']) {
    assert.equal(suggestedQuickRegistrationKind(search), null);
  }
});
