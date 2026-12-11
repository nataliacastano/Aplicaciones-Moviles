const INVITATION_TOKEN_PATTERN = /^[A-Z2-7]{26}$/;

/** Reads the one-time token from the URL fragment and immediately removes it from browser history. */
export function consumeInvitationToken(location, history) {
  const token = String(location?.hash || '').slice(1).trim().toUpperCase();
  if (!INVITATION_TOKEN_PATTERN.test(token)) return null;

  const cleanUrl = `${location.pathname || '/'}${location.search || ''}`;
  history.replaceState(null, '', cleanUrl);
  return token;
}

export function isInvitationToken(value) {
  return INVITATION_TOKEN_PATTERN.test(String(value || '').trim().toUpperCase());
}
