export const SESSION_RECOVERY_KEY = 'gestor-empresa.quick-registration.session.v1';
const CODE_PATTERN = /^[A-Z2-7]{26}$/;

/** Stores only the opaque invitation code and the anonymous browser UID. */
export function saveSessionRecovery(storage, code, browserUid) {
  if (!CODE_PATTERN.test(String(code || '')) || typeof browserUid !== 'string' || !browserUid) return false;
  try {
    storage.setItem(SESSION_RECOVERY_KEY, JSON.stringify({ version: 1, code, browserUid }));
    return true;
  } catch { return false; }
}

export function readSessionRecovery(storage) {
  try {
    const saved = JSON.parse(storage.getItem(SESSION_RECOVERY_KEY) || 'null');
    if (saved?.version !== 1 || !CODE_PATTERN.test(saved.code) || typeof saved.browserUid !== 'string' || !saved.browserUid) return null;
    return { code: saved.code, browserUid: saved.browserUid };
  } catch { return null; }
}

export function clearSessionRecovery(storage, code) {
  try {
    const saved = readSessionRecovery(storage);
    if (saved && saved.code === code) storage.removeItem(SESSION_RECOVERY_KEY);
  } catch { /* Storage may be disabled; recovery is optional. */ }
}
