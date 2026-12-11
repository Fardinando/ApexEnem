import { useEffect, useRef } from 'react';

/** Chave pública do hCaptcha. Vazia = captcha desligado (ex.: ambiente local). */
export const HCAPTCHA_SITE_KEY: string = import.meta.env.VITE_HCAPTCHA_SITE_KEY || '';

// Mesmo endereço que o AuthView usa: assim ele reconhece o script já carregado.
const SCRIPT_URL = 'https://js.hcaptcha.com/1/api.js?onload=hcaptchaOnLoad&render=explicit';

type HCaptchaApi = {
  render: (el: HTMLElement, opts: Record<string, unknown>) => string;
  reset: (id?: string) => void;
  remove: (id: string) => void;
};

const api = () => (window as unknown as { hcaptcha?: HCaptchaApi }).hcaptcha;

/** Carrega o script uma vez só, mesmo que outra tela (AuthView) já tenha carregado. */
function carregarHCaptcha(): Promise<HCaptchaApi> {
  return new Promise((resolve, reject) => {
    if (api()) return resolve(api()!);
    if (!document.querySelector('script[src^="https://js.hcaptcha.com/1/api.js"]')) {
      const w = window as unknown as { hcaptchaOnLoad?: () => void };
      if (!w.hcaptchaOnLoad) w.hcaptchaOnLoad = () => {};
      const s = document.createElement('script');
      s.src = SCRIPT_URL;
      s.async = true;
      s.defer = true;
      document.head.appendChild(s);
    }
    const inicio = Date.now();
    const t = window.setInterval(() => {
      if (api()) { window.clearInterval(t); resolve(api()!); }
      else if (Date.now() - inicio > 20000) { window.clearInterval(t); reject(new Error('hCaptcha não carregou')); }
    }, 100);
  });
}

/**
 * Desafio do hCaptcha. O Supabase exige o token em login, cadastro e recuperação de senha.
 * Mude `resetKey` para pedir um token novo (cada token só vale uma vez).
 */
export default function HCaptchaBox({ onToken, resetKey = 0 }: { onToken: (token: string) => void; resetKey?: number }) {
  const ref = useRef<HTMLDivElement>(null);
  const widget = useRef<string | null>(null);
  const onTokenRef = useRef(onToken);
  onTokenRef.current = onToken;

  useEffect(() => {
    if (!HCAPTCHA_SITE_KEY) return;
    let ativo = true;
    carregarHCaptcha().then((h) => {
      if (!ativo || !ref.current) return;
      widget.current = h.render(ref.current, {
        sitekey: HCAPTCHA_SITE_KEY,
        callback: (token: string) => onTokenRef.current(token),
        'expired-callback': () => onTokenRef.current(''),
        'error-callback': () => onTokenRef.current(''),
      });
    }).catch(() => onTokenRef.current(''));
    return () => {
      ativo = false;
      if (widget.current) { try { api()?.remove(widget.current); } catch { /* já removido */ } }
      widget.current = null;
    };
  }, []);

  useEffect(() => {
    if (!resetKey || !widget.current) return;
    api()?.reset(widget.current);
    onTokenRef.current('');
  }, [resetKey]);

  if (!HCAPTCHA_SITE_KEY) return null;
  return <div ref={ref} className="flex justify-center min-h-[78px]" />;
}
