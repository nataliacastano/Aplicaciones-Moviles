const QUICK_REGISTRATION_KINDS = new Set([
  'employee', 'subcontractor', 'supplier', 'material', 'service', 'project'
]);

/** Category hint carried by links from Android; it only sets the editable form default. */
export function suggestedQuickRegistrationKind(search) {
  try {
    const values = new URLSearchParams(search ?? '').getAll('kind');
    if (values.length !== 1) return null;
    const [kind] = values;
    return QUICK_REGISTRATION_KINDS.has(kind) ? kind : null;
  } catch {
    return null;
  }
}
