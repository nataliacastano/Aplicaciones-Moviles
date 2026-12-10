import { access } from 'node:fs/promises';
import { pathToFileURL, fileURLToPath } from 'node:url';
import { validateHostedFirebaseConfig } from './web/firebase-runtime.js';

const configPath = new URL('./web/firebase-config.js', import.meta.url);
try {
  await access(configPath);
  const module = await import(`${pathToFileURL(fileURLToPath(configPath)).href}?preflight=${Date.now()}`);
  validateHostedFirebaseConfig(module.default ?? module.firebaseConfig);
  console.log('Configuración pública de la app web validada para el proyecto Firebase esperado.');
} catch (error) {
  const message = error?.code === 'ENOENT'
    ? 'Falta tools/quick-registration-poc/web/firebase-config.js. Registra una app Web en Firebase Console y guarda allí su configuración pública antes de publicar.'
    : error?.message || 'No se pudo validar la configuración web.';
  console.error(message);
  process.exitCode = 1;
}
