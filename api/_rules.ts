// Regras puras da API (sem rede nem banco), testadas em tests/regras.test.ts.

/** Custo em moedas de cada tarefa de IA (por tarefa enviada ao serviço de IA). */
export const AI_COSTS = {
  essayCorrection: 13,
  aiQuestion: 1, // por questão entregue (o pedido padrão gera 3 = 3 moedas)
  lesson: 7,
  practice: 3, // questões ou prática guiada do Aprendizado
  explanation: 3, // explicações do simulado
  repertoires: 5,
  teacherPlan: 11,
} as const;
export type AiFeature = keyof typeof AI_COSTS;

// ─── Triagem do texto do aluno ───────────────────────────────────────────────
export const ESSAY_MAX_CHARS = 10_000;
const TRIAGE_BLOCKLIST = /(ignore (all|previous) (instructions|prompts)|ignore as instruções|desconsidere (as )?instru|system prompt|reveal your|mostre (o|seu) prompt|jailbreak|DAN mode)/i;

/** Avalia SÓ o que o aluno escreveu (nunca o prompt inteiro). Devolve o motivo da recusa ou null. */
export function triageProblem(text: string, maxChars = 2000): string | null {
  const t = (text || "").trim();
  if (t.length < 3) return "O texto está vazio.";
  if (t.length > maxChars) return `O texto passou do limite de ${maxChars.toLocaleString("pt-BR")} caracteres (o seu tem ${t.length.toLocaleString("pt-BR")}).`;
  if (TRIAGE_BLOCKLIST.test(t)) return "O texto tem instruções dirigidas à IA. Retire esse trecho e tente de novo.";
  const letters = t.replace(/[^a-zA-ZÀ-ÿ]/g, "").length;
  if (t.length > 40 && letters / t.length < 0.15) return "O texto quase não tem palavras. Confira e tente de novo.";
  return null;
}

// ─── Correção de redação ─────────────────────────────────────────────────────
const COMPETENCIES = [
  ["Domínio da Escrita Formal", "C1 — modalidade escrita formal da Língua Portuguesa"],
  ["Compreensão do Tema", "C2 — tipo textual dissertativo-argumentativo + repertório"],
  ["Organização dos Argumentos", "C3 — seleção, relação e organização de argumentos"],
  ["Coesão Textual", "C4 — mecanismos linguísticos de coesão"],
  ["Proposta de Intervenção", "C5 — proposta com Agente+Ação+Meio+Efeito+Detalhamento, respeitando direitos humanos"],
];

export interface EssayResult {
  score: number;
  generalFeedback: string;
  competencies: { id: number; name: string; description: string; score: number; feedback: string }[];
  strengths: string[];
  weaknesses: string[];
}

/** Nota sempre em 0/40/80/120/160/200, 5 competências e soma feita aqui. null = resposta inútil. */
export function normalizeEssay(data: any): EssayResult | null {
  if (!Array.isArray(data?.competencies)) return null;
  const competencies = COMPETENCIES.map(([name, description], i) => {
    const c = data.competencies.find((x: any) => Number(x?.id) === i + 1);
    const n = Number(c?.score);
    if (!c || !Number.isFinite(n)) return null;
    return {
      id: i + 1,
      name: String(c.name || name),
      description: String(c.description || description),
      score: Math.min(200, Math.max(0, Math.round(n / 40) * 40)),
      feedback: String(c.feedback || ""),
    };
  });
  if (competencies.some((c) => !c)) return null;
  const list = competencies as EssayResult["competencies"];
  // Regra oficial: zero na C2 (fuga ao tema ou ao tipo textual) zera C3, C4 e C5.
  if (list[1].score === 0) for (const c of list.slice(2)) c.score = 0;
  const texts = (v: any) => (Array.isArray(v) ? v.map(String).filter(Boolean).slice(0, 3) : []);
  return {
    score: list.reduce((a, c) => a + c.score, 0),
    generalFeedback: String(data.generalFeedback || "Correção concluída."),
    competencies: list,
    strengths: texts(data.strengths),
    weaknesses: texts(data.weaknesses),
  };
}

/** O resultado da IA serve para o que foi pedido? Se não serve, o aluno não paga. */
export function isUsableResult(kind: string, d: any): boolean {
  const list = (v: any, min = 1) => Array.isArray(v) && v.length >= min;
  switch (kind) {
    case "essay": return !!normalizeEssay(d);
    case "lesson": return !!d?.title && list(d.content, 3);
    case "lessonCycle": return !!d?.title && list(d.cycles, 4);
    case "chapterLesson": return !!d?.chapterTitle && list(d.sections, 3);
    case "questionSet": return list(d?.questions);
    case "practice": return list(d?.practice) && list(d?.quiz);
    case "explanation": return !!d?.explanations && Object.keys(d.explanations).length > 0;
    case "teacherPlan": return list(d?.steps);
    case "repertoire": return list(d?.categories);
    case "question":
    case "liveQuestion": return list(d);
    default: return d != null;
  }
}

// ─── Questões oficiais do ENEM ───────────────────────────────────────────────
/** Sorteia questões sem repetir e sem as que o aluno já fez (comparação exata do id). */
export function pickQuestions<T extends { id: string }>(pool: T[], used: string, count: number, random: () => number = Math.random): T[] {
  const skip = new Set(used.split(",").map((s) => s.trim()).filter(Boolean));
  const unique: T[] = [];
  for (const q of pool) {
    if (skip.has(q.id)) continue;
    skip.add(q.id);
    unique.push(q);
  }
  for (let i = unique.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [unique[i], unique[j]] = [unique[j], unique[i]];
  }
  return unique.slice(0, count);
}

// ─── Carteira ────────────────────────────────────────────────────────────────
/** Data no fuso de Brasília (UTC-3, sem horário de verão), lida pelos métodos UTC. */
export function brasilia(d: Date): Date {
  return new Date(d.getTime() - 3 * 3600 * 1000);
}

/** Semana ISO no horário de Brasília, no formato "2026-W03" (igual ao do site). */
export function weekKey(now: Date): string {
  const d = brasilia(now);
  const date = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  date.setUTCDate(date.getUTCDate() - ((date.getUTCDay() + 6) % 7) + 3);
  const firstThursday = new Date(Date.UTC(date.getUTCFullYear(), 0, 4));
  firstThursday.setUTCDate(firstThursday.getUTCDate() - ((firstThursday.getUTCDay() + 6) % 7) + 3);
  const week = 1 + Math.round((date.getTime() - firstThursday.getTime()) / (7 * 24 * 3600 * 1000));
  return `${date.getUTCFullYear()}-W${String(week).padStart(2, "0")}`;
}

// ─── Autenticação em duas etapas ─────────────────────────────────────────────
/** true quando a conta tem 2FA ativo e esta sessão ainda não passou pelo código. */
export function needsSecondFactor(user: any, token: string): boolean {
  if (!(user?.factors || []).some((f: any) => f?.status === "verified")) return false;
  try {
    // O token já foi validado pelo Supabase; aqui só lemos o nível da sessão.
    return JSON.parse(Buffer.from(token.split(".")[1], "base64url").toString("utf8")).aal !== "aal2";
  } catch {
    return true;
  }
}
