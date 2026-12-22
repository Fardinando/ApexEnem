import React, { useState } from 'react';
import { CalendarDays } from 'lucide-react';
import { supabase } from '../lib/supabase';
import { ageFromIsoDate } from '../lib/age';

const FIELD = 'w-full px-3 py-2.5 bg-slate-50 dark:bg-[#0f172a] border border-slate-200 dark:border-slate-800 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 text-slate-800 dark:text-white';

/** Contas antigas sem data de nascimento: pede antes de continuar (as mesmas regras do cadastro). */
export default function CompletarCadastro({ userId, email, onDone, onLogout }: { userId: string; email: string; onDone: (profile: any) => void; onLogout: () => void }) {
  const [birthdate, setBirthdate] = useState('');
  const [parentEmail, setParentEmail] = useState('');
  const [consent, setConsent] = useState(false);
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const age = ageFromIsoDate(birthdate);
  const minor = age !== null && age >= 13 && age < 18;

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    const parent = parentEmail.toLowerCase().trim();
    if (age === null || age < 0 || age > 120) return setError('Data de nascimento inválida.');
    if (age < 13) return setError('O ApexEnem é destinado a estudantes a partir dos 13 anos. Para excluir esta conta, escreva para apexenem@gmail.com.');
    if (minor && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(parent)) return setError('Informe o e-mail de um responsável legal.');
    if (minor && parent === email.toLowerCase()) return setError('O e-mail do responsável deve ser diferente do seu.');
    if (minor && !consent) return setError('Confirme que um responsável autorizou o uso da conta.');
    setError('');
    setSaving(true);
    const { data, error: dbError } = await supabase.from('profiles').update({
      birthdate,
      ...(minor ? { parent_email: parent, parent_consent_at: new Date().toISOString() } : {}),
      consent_version: '2026-10-26-eca-digital',
    }).eq('id', userId).select().maybeSingle();
    setSaving(false);
    if (dbError || !data) return setError('Não foi possível salvar agora. Tente de novo.');
    onDone(data);
  };

  return (
    <main className="min-h-screen flex items-center justify-center p-4 bg-[#fcf8ff] dark:bg-[#0a0814]">
      <form onSubmit={save} className="w-full max-w-md bg-white dark:bg-[#1e293b] p-8 rounded-3xl border border-slate-200 dark:border-slate-800 shadow-xl space-y-4 text-slate-800 dark:text-slate-100">
        <div className="text-center space-y-2">
          <div className="mx-auto p-3 bg-blue-50 dark:bg-blue-950/30 text-blue-600 rounded-full w-fit"><CalendarDays className="h-8 w-8" aria-hidden="true" /></div>
          <h1 className="font-display font-extrabold text-lg">Complete seu cadastro</h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">Falta a sua data de nascimento. Ela é usada para aplicar as proteções da lei a menores de 18 anos e não pode ser alterada depois.</p>
        </div>
        <label className="block space-y-1.5 text-xs font-semibold">
          <span>Data de nascimento</span>
          <input type="date" required max={new Date().toISOString().slice(0, 10)} value={birthdate} onChange={(e) => setBirthdate(e.target.value)} className={FIELD} />
        </label>
        {minor && (
          <>
            <label className="block space-y-1.5 text-xs font-semibold">
              <span>E-mail do responsável legal</span>
              <input type="email" required value={parentEmail} onChange={(e) => setParentEmail(e.target.value)} className={FIELD} placeholder="responsavel@exemplo.com" />
            </label>
            <label className="flex items-start gap-2.5 text-xs text-slate-600 dark:text-slate-300 leading-relaxed cursor-pointer">
              <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} className="mt-0.5 h-4 w-4 accent-blue-600" />
              <span>Meu responsável autorizou o uso desta conta. Ele vai receber um aviso por e-mail.</span>
            </label>
          </>
        )}
        {error && <p role="alert" className="p-2.5 bg-red-50 dark:bg-red-950/30 border border-red-200 dark:border-red-900 text-red-700 dark:text-red-300 text-xs rounded-lg">{error}</p>}
        <button type="submit" disabled={saving || !birthdate} className="w-full py-3 bg-blue-600 hover:bg-blue-700 disabled:opacity-60 text-white font-bold rounded-xl text-sm transition cursor-pointer">{saving ? 'Salvando…' : 'Salvar e continuar'}</button>
        <button type="button" onClick={onLogout} className="block mx-auto text-xs text-slate-500 hover:text-red-600 underline cursor-pointer">Sair da conta</button>
      </form>
    </main>
  );
}
