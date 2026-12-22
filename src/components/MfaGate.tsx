import React, { useState } from 'react';
import { Lock } from 'lucide-react';
import { supabase } from '../lib/supabase';

/** Pede o código do app autenticador antes de abrir a conta. */
export default function MfaGate({ onLogout }: { onLogout: () => void }) {
  const [code, setCode] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const verify = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const { data, error: listError } = await supabase.auth.mfa.listFactors();
      const factor = data?.totp?.find((f) => f.status === 'verified');
      if (listError || !factor) throw new Error('Não foi possível iniciar a verificação. Tente de novo.');
      const { error: verifyError } = await supabase.auth.mfa.challengeAndVerify({ factorId: factor.id, code });
      if (verifyError) throw new Error('Código inválido. Tente de novo.');
      // O App recebe a sessão nova pelo evento MFA_CHALLENGE_VERIFIED.
    } catch (err: any) {
      setError(err?.message || 'Não foi possível verificar. Tente de novo.');
      setCode('');
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="min-h-screen flex items-center justify-center p-4 bg-[#fcf8ff] dark:bg-[#0a0814]">
      <form onSubmit={verify} className="w-full max-w-md bg-white dark:bg-[#1e293b] p-8 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-xl text-center space-y-5 text-slate-800 dark:text-slate-100">
        <div className="mx-auto p-3 bg-blue-50 dark:bg-blue-950/30 text-blue-600 rounded-full w-fit"><Lock className="h-8 w-8" aria-hidden="true" /></div>
        <div>
          <h1 className="font-display font-extrabold text-lg mb-1">Verificação em duas etapas</h1>
          <p className="text-xs text-slate-500 dark:text-slate-400">Digite o código de 6 dígitos do seu app autenticador.</p>
        </div>
        <input
          aria-label="Código de 6 dígitos" type="text" inputMode="numeric" autoComplete="one-time-code" maxLength={6} placeholder="000000" autoFocus
          value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
          className="w-full px-4 py-3 bg-slate-50 dark:bg-[#0f172a] border border-slate-200 dark:border-slate-800 rounded-xl text-xl font-mono text-center tracking-[0.6em] focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500"
        />
        {error && <p role="alert" className="p-2.5 bg-red-50 dark:bg-red-950/30 border border-red-200 dark:border-red-900 text-red-700 dark:text-red-300 text-xs rounded-lg">{error}</p>}
        <button type="submit" disabled={loading || code.length !== 6} className="w-full py-3 bg-blue-600 hover:bg-blue-700 disabled:opacity-60 text-white font-bold rounded-xl text-sm transition cursor-pointer">
          {loading ? 'Verificando…' : 'Confirmar e entrar'}
        </button>
        <button type="button" onClick={onLogout} className="text-xs text-slate-500 hover:text-red-600 underline cursor-pointer">Cancelar e sair</button>
      </form>
    </main>
  );
}
