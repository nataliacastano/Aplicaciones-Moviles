import { connectAuthEmulator } from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-auth.js';
import { connectFirestoreEmulator } from 'https://www.gstatic.com/firebasejs/11.10.0/firebase-firestore.js';

export const projectId = 'demo-registro-rapido';
export const statusUrl = 'http://127.0.0.1:4173/api/status';
export const firebaseConfig = Object.freeze({
  apiKey: 'demo-api-key',
  projectId,
  appId: '1:1234567890:web:0123456789abcdef',
});

export async function getStatus() {
  const response = await fetch('/api/status', { cache: 'no-store', signal: AbortSignal.timeout(4000) });
  if (!response.ok) throw new Error(`HTTP ${response.status}`);
  if (!response.headers.get('content-type')?.includes('application/json')) {
    throw new Error('la respuesta del centro no es JSON');
  }
  const status = await response.json();
  if (!status || typeof status.project !== 'string' || typeof status.auth !== 'boolean'
    || typeof status.firestore !== 'boolean') {
    throw new Error('respuesta de estado incompleta');
  }
  return status;
}

export function connect(auth, firestore) {
  connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
  connectFirestoreEmulator(firestore, '127.0.0.1', 8080);
}
