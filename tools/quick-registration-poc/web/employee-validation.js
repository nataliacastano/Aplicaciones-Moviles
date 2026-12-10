export function validEmployeeName(value) {
  return /^[\p{L}\p{M}][\p{L}\p{M} .'-]{0,99}$/u.test(String(value ?? '').trim());
}

export function validSpanishDni(value) {
  const match = /^([0-9XYZ])([0-9]{7})([A-Z])$/.exec(String(value ?? '').trim().toUpperCase().replace(/\s/g, ''));
  if (!match) return false;
  const prefix = ({ X: '0', Y: '1', Z: '2' })[match[1]] ?? match[1];
  return 'TRWAGMYFPDXBNJZSQVHLCKE'[Number(`${prefix}${match[2]}`) % 23] === match[3];
}

export function validOptionalEmployeeEmail(value) {
  const email = String(value ?? '').trim();
  return !email || (email.length <= 254 && /^[A-Za-z0-9.!#%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$/.test(email));
}

/** Returns the normalized twelve digits, an empty string, or null when invalid. */
export function normalizeOptionalSocialSecurity(value) {
  const number = String(value ?? '').replace(/\s/g, '');
  if (!number) return '';
  return /^[0-9]{12}$/.test(number) ? number : null;
}
