// Anexa o token do Supabase a toda chamada para a nossa API (/api/...).
// As rotas de IA passaram a exigir login (custam moedas e cota dos provedores);
// assim nenhum componente precisa lembrar de mandar o header Authorization.

let apiToken: string | null = null;

export function getApiAuthToken() {
  return apiToken;
}

export function setApiAuthToken(token: string | null) {
  apiToken = token || null;
}

function isOurApi(url: string): boolean {
  try {
    const u = new URL(url, window.location.origin);
    const base = import.meta.env.VITE_API_BASE ? new URL(import.meta.env.VITE_API_BASE, window.location.origin).origin : window.location.origin;
    return (u.origin === window.location.origin || u.origin === base) && u.pathname.startsWith('/api/');
  } catch {
    return false;
  }
}

export function installAuthFetch() {
  if (typeof window === 'undefined' || (window.fetch as any).__apexAuth) return;
  const original = window.fetch.bind(window);
  const wrapped = (input: RequestInfo | URL, init?: RequestInit) => {
    if (!apiToken) return original(input, init);
    const url = typeof input === 'string' ? input : input instanceof URL ? input.href : input.url;
    if (!isOurApi(url)) return original(input, init);
    const headers = new Headers(init?.headers || (input instanceof Request ? input.headers : undefined));
    if (!headers.has('Authorization')) headers.set('Authorization', `Bearer ${apiToken}`);
    return original(input, { ...init, headers });
  };
  (wrapped as any).__apexAuth = true;
  window.fetch = wrapped as typeof window.fetch;
}
