import { createServer } from 'node:http';

import { closeSync, createReadStream, existsSync, openSync, writeFileSync, writeSync } from 'node:fs';
import { spawn, spawnSync } from 'node:child_process';
import { createConnection } from 'node:net';
import { extname, resolve, sep, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = fileURLToPath(new URL('.', import.meta.url));
const webRoot = resolve(root, 'web');
const pidFile = resolve(root, '.quick-center-pids.json');
const logFd = openSync(resolve(root, 'firebase-center.log'), 'a');
const command = 'firebase.cmd emulators:start --only auth,firestore --project demo-registro-rapido --config firebase-phase1-dev.json';
let firebase = null;
let firebaseExitCode = null;
let startupError = null;
let javaVersion = null;

function log(message) { writeSync(logFd, `[${new Date().toISOString()}] ${message}\n`); }

function javaMajor(javaExe, javaHome) {
  const result = spawnSync(javaExe, ['-version'], { encoding: 'utf8', windowsHide: true,
    env: { ...process.env, ...(javaHome ? { JAVA_HOME: javaHome } : {}) } });
  const output = `${result.stdout || ''}\n${result.stderr || ''}`;
  const match = output.match(/version\s+"(\d+)(?:\.(\d+))?/i);
  if (result.error || result.status !== 0 || !match) return null;
  return Number(match[1]) === 1 ? Number(match[2]) : Number(match[1]);
}

function compatibleJava() {
  const env = process.env;
  const candidates = [
    env.JAVA_HOME,
    env.ANDROID_STUDIO_JDK,
    env.ANDROID_STUDIO_HOME ? join(env.ANDROID_STUDIO_HOME, 'jbr') : null,
    env.ProgramFiles ? join(env.ProgramFiles, 'Android', 'Android Studio', 'jbr') : null,
    env.LOCALAPPDATA ? join(env.LOCALAPPDATA, 'Programs', 'Android Studio', 'jbr') : null,
    env['ProgramFiles(x86)'] ? join(env['ProgramFiles(x86)'], 'Android', 'Android Studio', 'jbr') : null
  ].filter(Boolean);
  for (const home of [...new Set(candidates)]) {
    const executable = join(home, 'bin', 'java.exe');
    if (!existsSync(executable)) continue;
    const major = javaMajor(executable, home);
    if (major >= 21) return { home, executable, major };
    log(`JDK descartado por ser anterior a 21: ${home}${major ? ` (Java ${major})` : ''}`);
  }
  const pathJava = spawnSync('where.exe', ['java.exe'], { encoding: 'utf8', windowsHide: true });
  for (const executable of (pathJava.stdout || '').split(/\r?\n/).filter(Boolean)) {
    const major = javaMajor(executable);
    if (major >= 21) return { home: resolve(executable, '..', '..'), executable, major };
  }
  return null;
}

const portOpen = (port) => new Promise((resolveOpen) => {
  const socket = createConnection({ host: '127.0.0.1', port });
  socket.setTimeout(400);
  socket.once('connect', () => { socket.destroy(); resolveOpen(true); });
  socket.once('error', () => resolveOpen(false));
  socket.once('timeout', () => { socket.destroy(); resolveOpen(false); });
});

function escapeHtml(text) { return String(text).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }
function openErrorPage(message) {
  const file = resolve(root, '.quick-center-startup-error.html');
  writeFileSync(file, `<!doctype html><meta charset="utf-8"><title>Centro local no disponible</title><style>body{font:16px system-ui;max-width:680px;margin:12vh auto;padding:24px;color:#252525;background:#f7f5ef}h1{font-size:24px}code{overflow-wrap:anywhere}</style><h1>No se pudo iniciar el centro de registro</h1><p>${escapeHtml(message)}</p><p>Consulta el archivo <code>firebase-center.log</code> en la carpeta de la prueba.</p>`);
  const opener = spawn('explorer.exe', [pathToFileURL(file).href], { windowsHide: true, stdio: 'ignore' });
  opener.on('error', () => {});
}

const occupied = (await Promise.all([4173, 9099, 8080, 4000].map(async (port) => [port, await portOpen(port)])))
  .filter(([, busy]) => busy).map(([port]) => port);
if (occupied.includes(4173)) {
  startupError = 'El puerto 4173 ya está ocupado; no se abrirá el navegador porque podría mostrar otra aplicación.';
  log(startupError);
  openErrorPage(startupError);
  closeSync(logFd);
  process.exit(1);
}
const firebasePorts = occupied.filter((port) => port === 9099 || port === 8080 || port === 4000);
if (firebasePorts.length) {
  startupError = `Los puertos Firebase ${firebasePorts.join(', ')} ya están ocupados. Cierra la instancia local anterior y vuelve a abrir el centro.`;
  log(startupError);
} else {
  const java = compatibleJava();
  if (!java) {
    startupError = 'Firebase CLI necesita Java 21 o posterior. No se encontró un JDK compatible en JAVA_HOME, ANDROID_STUDIO_JDK, Android Studio ni PATH.';
    log(startupError);
  } else {
    javaVersion = java.major;
    const pathKey = Object.keys(process.env).find((key) => key.toLowerCase() === 'path') || 'Path';
    const childEnv = { ...process.env, JAVA_HOME: java.home, NO_UPDATE_NOTIFIER: '1',
      XDG_CONFIG_HOME: resolve(root, '.firebase-cli-config'),
      [pathKey]: `${join(java.home, 'bin')};${process.env[pathKey] || ''}` };
    log(`Usando Java ${java.major} desde ${java.home}; proyecto demo-registro-rapido.`);
    firebase = spawn(process.env.ComSpec || 'cmd.exe', ['/d', '/s', '/c', command], {
      cwd: root, env: childEnv, windowsHide: true, stdio: ['ignore', logFd, logFd]
    });
    firebase.on('error', (error) => { startupError = `No se pudo iniciar Firebase CLI: ${error.message}`; log(startupError); });
    firebase.on('exit', (code) => {
      firebaseExitCode = code;
      if (code !== 0 && !startupError) startupError = `Firebase Emulator terminó con código ${code ?? 'desconocido'}.`;
      if (startupError) log(startupError);
    });
  }
}

const adbPath = process.env.LOCALAPPDATA ? resolve(process.env.LOCALAPPDATA, 'Android', 'Sdk', 'platform-tools', 'adb.exe') : '';
if (adbPath && existsSync(adbPath) && firebase) {
  for (const port of [9099, 8080]) {
    const bridge = spawn(adbPath, ['reverse', `tcp:${port}`, `tcp:${port}`], { windowsHide: true, stdio: 'ignore' });
    bridge.on('error', (error) => log(`ADB reverse ${port}: ${error.message}`));
  }
}

const mime = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8' };
const server = createServer(async (req, res) => {
  if (req.method === 'GET' && req.url === '/api/status') {
    const [auth, firestore] = await Promise.all([portOpen(9099), portOpen(8080)]);
    res.writeHead(200, secureHeaders({ 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }));
    res.end(JSON.stringify({ project: 'demo-registro-rapido', auth, firestore, firebaseExitCode, startupError, javaVersion }));
    return;
  }
  const pathname = new URL(req.url, 'http://127.0.0.1').pathname;
  const relative = pathname === '/' ? 'index.html' : pathname.slice(1);
  const file = resolve(webRoot, relative);
  if (!file.startsWith(`${webRoot}${sep}`) || !existsSync(file)) { res.writeHead(404); res.end('No encontrado'); return; }
  res.writeHead(200, secureHeaders({ 'content-type': mime[extname(file)] || 'application/octet-stream', 'cache-control': 'no-store' }));
  createReadStream(file).pipe(res);
});

function secureHeaders(headers) {
  return { ...headers,
    'content-security-policy': "default-src 'none'; script-src 'self' https://www.gstatic.com; style-src 'self'; connect-src 'self' http://127.0.0.1:9099 http://127.0.0.1:8080 ws://127.0.0.1:8080; base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
    'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer' };
}

server.on('error', (error) => {
  startupError = `No se pudo abrir el servidor web local (${error.code || error.message}).`;
  log(startupError);
  openErrorPage(startupError);
  close();
});
server.listen(4173, '127.0.0.1', () => {
  writeFileSync(pidFile, JSON.stringify({ server: process.pid, firebase: firebase?.pid || null }));
  log('Centro local disponible en http://127.0.0.1:4173; proyecto aislado demo-registro-rapido.');
  const browser = spawn(process.env.ComSpec || 'cmd.exe', ['/d', '/s', '/c', 'start "" http://127.0.0.1:4173'], { windowsHide: true, stdio: 'ignore' });
  browser.on('error', (error) => log(`No se pudo abrir el navegador automáticamente: ${error.message}`));
});

function close() {
  server.close();
  try { firebase?.kill(); } catch { }
  try { closeSync(logFd); } catch { }
}
process.on('SIGINT', close);
process.on('SIGTERM', close);
process.on('exit', () => { try { closeSync(logFd); } catch { } });
