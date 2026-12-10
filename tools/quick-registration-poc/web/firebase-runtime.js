export const HOSTED_FIREBASE_PROJECT_ID = 'gestor-empresa-74d8b';
export const HOSTED_FIREBASE_APP_ID = '1:75572280899:web:881e6874279b278b795ef6';
export const HOSTED_FIREBASE_SENDER_ID = '75572280899';
export const HOSTED_FIREBASE_STORAGE_BUCKET = 'gestor-empresa-74d8b.firebasestorage.app';

export function isLocalEmulatorHost(hostname) {
  return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1';
}

export function validateHostedFirebaseConfig(config) {
  if (!config || typeof config !== 'object') {
    throw new Error('Falta firebase-config.js. Registra la app web en Firebase Console y genera su configuración pública.');
  }
  if (config.projectId !== HOSTED_FIREBASE_PROJECT_ID) {
    throw new Error('La configuración web no corresponde al proyecto Firebase autorizado.');
  }
  for (const key of ['apiKey', 'appId', 'authDomain', 'storageBucket', 'messagingSenderId']) {
    if (typeof config[key] !== 'string' || config[key].trim().length === 0) {
      throw new Error(`La configuración web no incluye ${key}.`);
    }
    if (/REEMPLAZAR|PLACEHOLDER|YOUR[_-]?/i.test(config[key])) {
      throw new Error(`Sustituye el valor de ejemplo de ${key} por el valor de la app Web de Firebase.`);
    }
  }
  if (config.authDomain !== `${HOSTED_FIREBASE_PROJECT_ID}.firebaseapp.com`) {
    throw new Error('El dominio de autenticación no parece pertenecer a la configuración de Firebase.');
  }
  if (config.appId !== HOSTED_FIREBASE_APP_ID
      || config.messagingSenderId !== HOSTED_FIREBASE_SENDER_ID
      || config.storageBucket !== HOSTED_FIREBASE_STORAGE_BUCKET) {
    throw new Error('La configuración no coincide con la app Web Gestipro Registro rápido registrada.');
  }
  return config;
}
