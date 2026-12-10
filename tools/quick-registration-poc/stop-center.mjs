import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync, rmSync } from 'node:fs';
import { createConnection } from 'node:net';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('.', import.meta.url));
const pidFile = new URL('./.quick-center-pids.json', import.meta.url);
const ports = [4173, 9099, 8080, 4000, 4400, 4500, 9150];

function portOpen(port) {
  return new Promise((resolveOpen) => {
    const socket = createConnection({ host: '127.0.0.1', port });
    socket.setTimeout(300);
    socket.once('connect', () => { socket.destroy(); resolveOpen(true); });
    socket.once('error', () => resolveOpen(false));
    socket.once('timeout', () => { socket.destroy(); resolveOpen(false); });
  });
}

if (!existsSync(pidFile)) {
  console.log('El centro local no está iniciado.');
  process.exit(0);
}

let state;
try { state = JSON.parse(readFileSync(pidFile, 'utf8')); }
catch {
  console.error(`No se puede leer el estado del centro: ${root}.quick-center-pids.json`);
  process.exit(1);
}
if (!Number.isInteger(state.server) || !/^[a-f0-9]{48}$/.test(state.shutdownToken || '')) {
  console.error('El archivo de estado no contiene un token de cierre válido. No se terminó ningún proceso.');
  process.exit(1);
}

let hubPid = null;
let emulatorPids = [];
try {
  const [hubResponse, emulatorResponse] = await Promise.all([
    fetch('http://127.0.0.1:4400/', { signal: AbortSignal.timeout(2000) }),
    fetch('http://127.0.0.1:4400/emulators', { signal: AbortSignal.timeout(2000) })
  ]);
  if (hubResponse.ok && emulatorResponse.ok) {
    const hub = await hubResponse.json();
    const emulators = await emulatorResponse.json();
    hubPid = hub.pid;
    emulatorPids = [...new Set(Object.values(emulators).map((emulator) => emulator?.pid).filter(Number.isInteger))];
    if (Number.isInteger(state.firebaseHub) && state.firebaseHub !== hubPid) {
      console.error('El Firebase Emulator que responde no coincide con el iniciado por este centro. No se detuvo ningún proceso.');
      process.exit(1);
    }
  }
} catch { /* Firebase may not have reached its Hub yet. */ }

try {
  const response = await fetch('http://127.0.0.1:4173/api/stop', {
    method: 'POST', headers: { 'x-center-shutdown-token': state.shutdownToken }, signal: AbortSignal.timeout(3000)
  });
  if (!response.ok) throw new Error(`El centro respondió HTTP ${response.status}.`);
} catch (error) {
  console.error(`No se pudo solicitar el cierre al centro iniciado por esta carpeta: ${error.message}`);
  console.error('No se terminó ningún proceso ajeno. Comprueba la consola de arranque y vuelve a intentarlo.');
  process.exit(1);
}

const pids = [...new Set([state.server, hubPid, ...emulatorPids, state.firebase].filter(Number.isInteger))];
const stopFailures = [];
for (const pid of pids) {
  try {
    execFileSync('taskkill.exe', ['/PID', String(pid), '/T', '/F'], { windowsHide: true, encoding: 'utf8' });
    console.log(`Cierre enviado al proceso local ${pid}.`);
  } catch (error) {
    const detail = (error.stderr || error.stdout || error.message || 'taskkill falló').toString().trim();
    stopFailures.push(`PID ${pid}: ${detail}`);
  }
}

const deadline = Date.now() + 8_000;
let occupied = [];
do {
  occupied = (await Promise.all(ports.map(async (port) => [port, await portOpen(port)])))
    .filter(([, busy]) => busy).map(([port]) => port);
  if (!occupied.length) break;
  await new Promise((resolve) => setTimeout(resolve, 300));
} while (Date.now() < deadline);

if (occupied.length) {
  console.error(`El centro web se cerró, pero siguen respondiendo los puertos ${occupied.join(', ')}. El sistema impidió detenerlos; pulsa Ctrl+C en la ventana de arranque.`);
  for (const failure of stopFailures) console.error(failure);
  process.exitCode = 1;
} else {
  rmSync(pidFile, { force: true });
  console.log('Centro web y emuladores locales detenidos. Los puertos 4173, 9099, 8080, 4000, 4400, 4500 y 9150 están libres.');
}
