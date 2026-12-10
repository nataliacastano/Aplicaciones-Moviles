import assert from 'node:assert/strict';
import test from 'node:test';
import { normalizeQuickPhone, phoneCountryLabel, PHONE_COUNTRIES } from './phone-countries.js';

test('phone picker includes Spanish defaults and searchable country names/prefixes', () => {
  assert.equal(PHONE_COUNTRIES[0].region, 'ES');
  assert.ok(PHONE_COUNTRIES.length >= 240);
  assert.equal(phoneCountryLabel(PHONE_COUNTRIES.find((country) => country.region === 'ES')), 'España 🇪🇸 (+34)');
  assert.equal(PHONE_COUNTRIES.find((country) => country.region === 'FR').callingCode, '33');
  assert.equal(PHONE_COUNTRIES.find((country) => country.region === 'GB').callingCode, '44');
  assert.equal(PHONE_COUNTRIES.find((country) => country.region === 'US').callingCode, '1');
});

test('Spanish local phone is normalized once to E.164', () => {
  assert.deepEqual(normalizeQuickPhone('612 345 678', 'ES'), { region: 'ES', e164: '+34612345678' });
});

test('French, British and US local numbers retain their international calling codes', () => {
  assert.deepEqual(normalizeQuickPhone('06 12 34 56 78', 'FR'), { region: 'FR', e164: '+33612345678' });
  assert.deepEqual(normalizeQuickPhone('020 7946 0958', 'GB'), { region: 'GB', e164: '+442079460958' });
  assert.deepEqual(normalizeQuickPhone('202 555 0123', 'US'), { region: 'US', e164: '+12025550123' });
});

test('Italy keeps the significant leading zero and country-specific lengths reject impossible numbers', () => {
  assert.deepEqual(normalizeQuickPhone('06 6982 3318', 'IT'), { region: 'IT', e164: '+390669823318' });
  assert.equal(normalizeQuickPhone('123456', 'ES'), null);
  assert.equal(normalizeQuickPhone('000 000 000', 'ES'), null);
  assert.equal(normalizeQuickPhone('+3361234567', 'ES'), null);
});

test('pasting a full international number selects its country prefix', () => {
  assert.deepEqual(normalizeQuickPhone('+33 6 12 34 56 78', 'ES'), { region: 'FR', e164: '+33612345678' });
  assert.deepEqual(normalizeQuickPhone('0034 612 345 678', 'ES'), { region: 'ES', e164: '+34612345678' });
});

test('invalid phone text and incomplete numbers are rejected', () => {
  assert.equal(normalizeQuickPhone('teléfono123', 'ES'), null);
  assert.equal(normalizeQuickPhone('123', 'ES'), null);
  assert.equal(normalizeQuickPhone('+999123456789', 'ES'), null);
});
