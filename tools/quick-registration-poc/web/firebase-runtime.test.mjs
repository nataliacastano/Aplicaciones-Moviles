import test from 'node:test';
import assert from 'node:assert/strict';
import {
  HOSTED_FIREBASE_APP_ID,
  HOSTED_FIREBASE_PROJECT_ID,
  HOSTED_FIREBASE_SENDER_ID,
  HOSTED_FIREBASE_STORAGE_BUCKET,
  isLocalEmulatorHost,
  validateHostedFirebaseConfig,
} from './firebase-runtime.js';

test('only loopback hostnames select the local emulator mode', () => {
  assert.equal(isLocalEmulatorHost('127.0.0.1'), true);
  assert.equal(isLocalEmulatorHost('localhost'), true);
  assert.equal(isLocalEmulatorHost('gestor-empresa-74d8b.web.app'), false);
});

test('hosted mode rejects missing or mismatched Firebase config', () => {
  assert.throws(() => validateHostedFirebaseConfig(null), /Falta firebase-config\.js/);
  assert.throws(() => validateHostedFirebaseConfig({ projectId: 'demo-registro-rapido' }), /no corresponde/);
});

test('hosted config must contain the expected public Firebase Web App fields', () => {
  const config = {
    projectId: HOSTED_FIREBASE_PROJECT_ID,
    apiKey: 'public-key',
    appId: HOSTED_FIREBASE_APP_ID,
    authDomain: 'gestor-empresa-74d8b.firebaseapp.com',
    storageBucket: HOSTED_FIREBASE_STORAGE_BUCKET,
    messagingSenderId: HOSTED_FIREBASE_SENDER_ID,
  };
  assert.equal(validateHostedFirebaseConfig(config), config);
  assert.throws(() => validateHostedFirebaseConfig({ ...config, apiKey: '' }), /apiKey/);
  assert.throws(() => validateHostedFirebaseConfig({ ...config, apiKey: 'REEMPLAZAR_CON_API_KEY' }), /valor de ejemplo/);
  assert.throws(() => validateHostedFirebaseConfig({ ...config, authDomain: 'example.com' }), /dominio de autenticación/);
  assert.throws(() => validateHostedFirebaseConfig({ ...config, authDomain: 'otro-proyecto.firebaseapp.com' }), /dominio de autenticación/);
  assert.throws(() => validateHostedFirebaseConfig({ ...config, appId: 'another-web-app' }), /no coincide/);
  assert.throws(() => validateHostedFirebaseConfig({ ...config, storageBucket: 'another-bucket' }), /no coincide/);
});
