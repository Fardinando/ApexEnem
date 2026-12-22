import type { Session } from '@supabase/supabase-js';

/** Conta com 2FA ativo cuja sessão ainda não passou pelo código. */
export function sessionNeedsMfa(session: Session | null): boolean {
  if (!session?.user?.factors?.some((f) => f.status === 'verified')) return false;
  try {
    const part = session.access_token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    return JSON.parse(atob(part)).aal !== 'aal2';
  } catch {
    return true;
  }
}
