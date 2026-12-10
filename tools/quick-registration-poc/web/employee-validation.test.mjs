import assert from 'node:assert/strict';
import test from 'node:test';
import { validEmployeeName, validSpanishDni, validOptionalEmployeeEmail, normalizeOptionalSocialSecurity } from './employee-validation.js';

test('employee email and social security can be omitted independently or together', () => {
  assert.equal(validOptionalEmployeeEmail(''), true);
  assert.equal(validOptionalEmployeeEmail('   '), true);
  assert.equal(normalizeOptionalSocialSecurity(''), '');
  assert.equal(normalizeOptionalSocialSecurity('   '), '');
});

test('an entered email uses the same restricted format in web and Android', () => {
  assert.equal(validOptionalEmployeeEmail('ana@example.es'), true);
  assert.equal(validOptionalEmployeeEmail(' ana@example.es '), true);
  assert.equal(validOptionalEmployeeEmail('ana@'), false);
  assert.equal(validOptionalEmployeeEmail('ana@example'), false);
});

test('DNI and NIE control letters match the Android shared validator', () => {
  assert.equal(validSpanishDni('00000000T'), true);
  assert.equal(validSpanishDni('X0000000T'), true);
  assert.equal(validSpanishDni('00000000A'), false);
  assert.equal(validSpanishDni('12345678'), false);
});

test('names and social security use equivalent format and length checks', () => {
  assert.equal(validEmployeeName('José Muñoz'), true);
  assert.equal(validEmployeeName('Ana123'), false);
  assert.equal(normalizeOptionalSocialSecurity('1234 5678 9012'), '123456789012');
  assert.equal(normalizeOptionalSocialSecurity('12345678901'), null);
  assert.equal(normalizeOptionalSocialSecurity('١٢٣٤٥٦٧٨٩٠١٢'), null);
});
