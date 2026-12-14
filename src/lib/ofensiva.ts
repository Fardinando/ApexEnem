import { supabase } from './supabase';

/**
 * Ofensiva = dias seguidos com pelo menos uma AÇÃO DE ESTUDO (responder questão,
 * corrigir redação, fazer simulado, aula, videoaula). Abrir o app não conta.
 * Mesma regra do app Android: profiles.last_login_date guarda o último dia com
 * ação; dia seguido soma 1, mais de um dia sem ação recomeça em 1.
 */

export const EVENTO_OFENSIVA = 'apexenem:ofensiva';

export type Ofensiva = { streak: number; longest_streak: number; last_login_date: string };

/** Data local no formato AAAA-MM-DD (a virada do dia é a do aluno, não a do UTC). */
export function diaLocal(d = new Date()): string {
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const dia = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${dia}`;
}

function ontem(): string {
  const d = new Date();
  d.setDate(d.getDate() - 1);
  return diaLocal(d);
}

/** Ofensiva que vale hoje: se o último dia com ação foi antes de ontem, ela já quebrou. */
export function ofensivaAtual(streak: number | null | undefined, ultimoDia: string | null | undefined): number {
  const d = (ultimoDia || '').slice(0, 10);
  return d === diaLocal() || d === ontem() ? Math.max(0, streak || 0) : 0;
}

let diaRegistrado: string | null = null;
let emAndamento: Promise<void> | null = null;

/** Chame quando o aluno estudar de fato. Conta no máximo uma vez por dia. */
export function registrarEstudo(): Promise<void> {
  const hoje = diaLocal();
  if (diaRegistrado === hoje) return Promise.resolve();
  if (emAndamento) return emAndamento;
  emAndamento = (async () => {
    try {
      const { data: { session } } = await supabase.auth.getSession();
      const uid = session?.user?.id;
      if (!uid) return;
      // Lê do banco na hora: o aluno pode ter estudado no app Android hoje.
      const { data: p, error } = await supabase
        .from('profiles')
        .select('streak, longest_streak, last_login_date')
        .eq('id', uid)
        .maybeSingle();
      if (error || !p) return;
      const ultimo = String(p.last_login_date || '').slice(0, 10);
      let novo: Ofensiva;
      if (ultimo === hoje && (p.streak || 0) > 0) {
        // Já contou hoje (aqui ou no app Android).
        novo = { streak: p.streak, longest_streak: p.longest_streak || 0, last_login_date: hoje };
      } else {
        // Conta nova nasce com last_login_date = hoje e ofensiva 0: o primeiro estudo vale 1.
        const streak = ultimo === ontem() ? (p.streak || 0) + 1 : 1;
        novo = { streak, longest_streak: Math.max(streak, p.longest_streak || 0), last_login_date: hoje };
        const { error: e2 } = await supabase.from('profiles').update(novo).eq('id', uid);
        if (e2) return;
      }
      diaRegistrado = hoje;
      window.dispatchEvent(new CustomEvent<Ofensiva>(EVENTO_OFENSIVA, { detail: novo }));
    } catch {
      /* sem rede: tenta de novo na próxima ação */
    } finally {
      emAndamento = null;
    }
  })();
  return emAndamento;
}
