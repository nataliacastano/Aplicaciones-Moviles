import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { tmpdir } from 'node:os';
import { spawn, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const pocRoot = fileURLToPath(new URL('.', import.meta.url));
const repoRoot = resolve(pocRoot, '..', '..');
const propertiesPath = resolve(repoRoot, 'local.properties');
function unescapeProperty(value) {
  return value.replace(/\\u([0-9a-f]{4})/gi, (_, code) => String.fromCharCode(parseInt(code, 16)))
    .replace(/\\(.)/g, (_, c) => ({ t: '\t', n: '\n', r: '\r', f: '\f' })[c] ?? c);
}
const sdkLine = readFileSync(propertiesPath, 'utf8').split(/\r?\n/).find((line) => /^\s*sdk\.dir\s*=/.test(line));
const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT
  || (sdkLine ? unescapeProperty(sdkLine.slice(sdkLine.indexOf('=') + 1).trim()) : '');
const adb = join(sdk, 'platform-tools', 'adb.exe');
function run(args, timeout = 5000) {
  return spawnSync(adb, args, { encoding: 'utf8', windowsHide: true, timeout });
}
function resultText(result) { return (result.error?.message || result.stderr || result.stdout || '').trim(); }
function singleDevice() {
  const result = run(['devices', '-l']);
  if (result.error || result.status !== 0) throw new Error(`ADB no responde: ${resultText(result)}`);
  const online = (result.stdout || '').split(/\r?\n/).slice(1).filter((line) => /\bdevice\s/.test(line));
  if (online.length !== 1) throw new Error(`Se esperaba un dispositivo autorizado; ADB detecta ${online.length}.`);
  return online[0].trim().split(/\s+/)[0];
}

try {
  if (!existsSync(adb)) throw new Error(`No se encontró adb.exe: ${adb}`);
  const serial = singleDevice();
  const reverse = run(['-s', serial, 'reverse', '--list']);
  const ports = [9099, 8080].filter((port) => (reverse.stdout || '').includes(`tcp:${port} tcp:${port}`));
  const status = await fetch('http://127.0.0.1:4173/api/status', { signal: AbortSignal.timeout(3000) })
    .then((response) => response.json()).catch(() => null);
  const emulatorLog = resolve(pocRoot, 'firestore-debug.log');
  const emulatorLogStart = existsSync(emulatorLog) ? readFileSync(emulatorLog).length : 0;
  const packages = run(['-s', serial, 'shell', 'pm', 'list', 'packages', 'com.example.gestorempresa']);
  const installed = (packages.stdout || '').split(/\r?\n/).map((line) => line.replace('package:', '').trim())
    .filter((name) => name === 'com.example.gestorempresa.pruebas' || name === 'com.example.gestorempresa');
  const app = installed.includes('com.example.gestorempresa.pruebas') ? 'com.example.gestorempresa.pruebas' : installed[0];
  if (!app) throw new Error('No se encontró Gestor Empresa instalado en el dispositivo.');

  console.log(`Dispositivo detectado; puentes ADB activos: ${ports.join(', ') || 'ninguno'}.`);
  console.log(`Emuladores: Auth=${status?.auth ?? 'sin respuesta'}, Firestore=${status?.firestore ?? 'sin respuesta'}, proyecto=${status?.project ?? 'centro no disponible'}.`);
  console.log('Abre Gestor Empresa y vuelve a Registro rápido. Pulsa «Reintentar conexión» UNA vez dentro de los próximos 3 minutos.');
  console.log('Este recolector no borra logs ni datos; guarda solo el Logcat del proceso de Gestor Empresa en la carpeta temporal.');

  let pid = '';
  const deadline = Date.now() + 180_000;
  while (Date.now() < deadline) {
    pid = resultText(run(['-s', serial, 'shell', 'pidof', app])).split(/\s+/)[0];
    if (pid) break;
    await new Promise((resolveWait) => setTimeout(resolveWait, 1000));
  }
  if (!pid) throw new Error('La app no inició durante la ventana de diagnóstico. Abre Gestor Empresa y vuelve a ejecutar este acceso directo.');

  const output = join(tmpdir(), `gestor-firestore-${new Date().toISOString().replace(/[:.]/g, '-')}.log`);
  const logger = spawn(adb, ['-s', serial, 'logcat', '-T', '1', '-v', 'threadtime', '--pid', pid], { windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
  const captureStartedAt = new Date();
  const chunks = [];
  let capturedBytes = 0;
  const maxCaptureBytes = 32 * 1024 * 1024;
  const collect = (chunk) => {
    if (capturedBytes >= maxCaptureBytes) return;
    const remaining = maxCaptureBytes - capturedBytes;
    const kept = chunk.length > remaining ? chunk.subarray(0, remaining) : chunk;
    chunks.push(kept);
    capturedBytes += kept.length;
  };
  logger.stdout.on('data', collect);
  logger.stderr.on('data', collect);
  const loggerError = new Promise((_, reject) => logger.once('error', reject));
  const loggerClosed = new Promise((resolveClosed) => logger.once('close', (code, signal) => resolveClosed({ code, signal })));
  const captureTimer = setTimeout(() => logger.kill(), 180_000);
  let closeResult;
  try {
    closeResult = await Promise.race([loggerClosed, loggerError]);
  } finally {
    clearTimeout(captureTimer);
  }
  const emulatorLogEnd = existsSync(emulatorLog) ? readFileSync(emulatorLog) : Buffer.alloc(0);
  const emulatorDelta = emulatorLogEnd.subarray(Math.min(emulatorLogStart, emulatorLogEnd.length)).toString('utf8');
  const deniedCount = (emulatorDelta.match(/PERMISSION_DENIED|Operation failed/gi) || []).length;
  const captureEndedAt = new Date();
  const header = [
    'Diagnóstico local de Firebase Emulator — sin datos de producción.',
    `Dispositivo: ${app} (PID al iniciar captura: ${pid}).`,
    `Proyecto reportado por el centro: ${status?.project ?? 'sin respuesta'}. Auth=${status?.auth ?? 'sin respuesta'}, Firestore=${status?.firestore ?? 'sin respuesta'}.`,
    `Puentes ADB detectados: ${ports.join(', ') || 'ninguno'}.`,
    `Captura Logcat: ${captureStartedAt.toISOString()} a ${captureEndedAt.toISOString()}.`,
    `Proceso adb logcat: código=${closeResult.code ?? 'desconocido'}, señal=${closeResult.signal ?? 'ninguna'}.`,
    `Bytes Logcat conservados: ${capturedBytes}${capturedBytes >= maxCaptureBytes ? ' (límite de 32 MiB alcanzado)' : ''}.`,
    `Emulator Firestore: bytes nuevos=${Math.max(0, emulatorLogEnd.length - emulatorLogStart)}, errores/reglas detectados=${deniedCount}. Los logs completos del emulador no se copiaron.`,
    '',
    '--- Logcat del proceso de Gestor Empresa ---',
    '',
  ].join('\n');
  writeFileSync(output, Buffer.concat([Buffer.from(header, 'utf8'), ...chunks]), { flag: 'wx' });
  if (closeResult.code !== 0 && closeResult.signal == null) {
    console.warn(`adb logcat terminó con código ${closeResult.code}; revisa el contenido capturado y comprueba la conexión USB.`);
  }
  if (capturedBytes === 0) console.warn('ADB no entregó líneas Logcat en esta captura; el archivo lo indica explícitamente.');
  console.log(`Diagnóstico capturado: ${output}`);
  console.log('Si compartes el resultado, revisa antes y oculta correo, UID, tokens o datos de empresa que aparezcan en logs.');
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
