import React, { useState, useEffect, useMemo, useCallback, useRef, lazy, Suspense } from 'react';
import { supabase, getProfile, fetchEssays, fetchSimulados, fetchLogs, saveEssay, saveSimulado, saveLog, upsertProfile, fetchLearningProgress, saveLearningProgress, deleteEssaysByUser, deleteSimuladosByUser, deleteLogsByUser, deleteLearningProgress } from './lib/supabase';
import type { EssayCorrection, ActivityLog, WrongAnswer, QuestionMeta, QuestionResponse, TriProfile } from './types';
import { classifyQuestion } from './lib/api';
import { computeTriProfile, EMPTY_TRI_PROFILE } from './lib/tri';
import { saveQuestionResponses, fetchQuestionResponses } from './lib/supabase';
import { XP_REWARDS, getUnlockedAchievements, getAllAchievements, computeGamificationStats, type GamificationStats } from './lib/gamification';
import { loadSpecialAds } from './lib/ads';
import { trackXp } from './lib/salasTracking';
import { sessionNeedsMfa } from './lib/mfa';
import MfaGate from './components/MfaGate';
import CompletarCadastro from './components/CompletarCadastro';
import { EVENTO_OFENSIVA, ofensivaAtual, registrarEstudo, type Ofensiva } from './lib/ofensiva';
import AuthView from './components/AuthView';
import OnboardingView from './components/OnboardingView';
import Sidebar from './components/Sidebar';
import { Skeleton, ViewSkeleton } from './components/Skeleton';
import LandingPage from './components/LandingPage';
import AboutPage from './components/AboutPage';
import TermsPage from './components/TermsPage';
import PrivacyPage from './components/PrivacyPage';
import CookiePolicyPage from './components/CookiePolicyPage';
import CookieConsentBanner from './components/CookieConsentBanner';
import SubscriptionTermsPage from './components/SubscriptionTermsPage';
import RefundPolicyPage from './components/RefundPolicyPage';
import DenunciarPage from './components/DenunciarPage';
import ResetPasswordPage from './components/ResetPasswordPage';
import ResponsavelPage from './components/ResponsavelPage';
import ControleParentalPage from './components/ControleParentalPage';
import AuthorsView from './components/AuthorsView';
import ContactPage from './components/ContactPage';
import RepertoiresView, { RepertoireSearch } from './components/RepertoiresView';
import PlansPage from './components/PlansPage';
import { setWalletAuthToken } from './lib/coins';
import { setApiAuthToken } from './lib/authFetch';

const DashboardView = lazy(() => import('./components/DashboardView'));
const RedacaoView = lazy(() => import('./components/RedacaoView'));
const PerguntasView = lazy(() => import('./components/PerguntasView'));
const SimuladosView = lazy(() => import('./components/SimuladosView'));
const ConfiguracoesView = lazy(() => import('./components/ConfiguracoesView'));
const AprendizadoView = lazy(() => import('./components/AprendizadoView'));
const AulasView = lazy(() => import('./components/AulasView'));
const SalasView = lazy(() => import('./components/SalasView'));
const PerfilView = lazy(() => import('./components/PerfilView'));
const TeacherPlanView = lazy(() => import('./components/TeacherPlanView'));

/** Avisa o responsável por e-mail. O servidor envia uma única vez por conta. */
function sendParentalNotice(studentId: string) {
  fetch('/api/send-parental-notice', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ student_id: studentId }),
  }).catch(() => { /* tenta de novo no próximo acesso */ });
}

function ViewSpinner() {
  return <ViewSkeleton label="Carregando módulo" />;
}



export default function App() {
  const [session, setSession] = useState<any>(null);
  const [profile, setProfile] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [requireOnboarding, setRequireOnboarding] = useState(false);
  const [activeTab, setActiveTab] = useState('dashboard');
  const [isDarkMode, setIsDarkMode] = useState(() => {
    const saved = localStorage.getItem('ApexEnem_dark_theme');
    if (saved !== null) return saved === 'true';
    return window.matchMedia('(prefers-color-scheme: dark)').matches;
  });
  const [essayCorrections, setEssayCorrections] = useState<EssayCorrection[]>([]);
  const [simuladosHistory, setSimuladosHistory] = useState<{ scorePercent: number; date: string; subject: string }[]>([]);
  const [activityLogs, setActivityLogs] = useState<ActivityLog[]>([]);
  const [wrongAnswers, setWrongAnswers] = useState<WrongAnswer[]>([]);
  // XP e longest streak começam zerados; o valor correto vem do profile logo
  // após o login. Não lemos localStorage no init pra não herdar XP residual
  // de uma conta anterior neste navegador.
  const [totalXp, setTotalXp] = useState(0);
  const [longestStreak, setLongestStreak] = useState(0);

  // Ação de estudo em qualquer tela atualiza a ofensiva aqui (lib/ofensiva.ts).
  useEffect(() => {
    const aoEstudar = (e: Event) => {
      const o = (e as CustomEvent<Ofensiva>).detail;
      setProfile((prev: any) => (prev ? { ...prev, ...o } : prev));
      setLongestStreak((prev) => Math.max(prev, o.longest_streak));
    };
    window.addEventListener(EVENTO_OFENSIVA, aoEstudar);
    return () => window.removeEventListener(EVENTO_OFENSIVA, aoEstudar);
  }, []);
  const [triProfile, setTriProfile] = useState<TriProfile>(EMPTY_TRI_PROFILE);
  const [currentPath, setCurrentPath] = useState(window.location.pathname);
  const [loadFailed, setLoadFailed] = useState(false);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const needsMfa = sessionNeedsMfa(session);

  // ─── Gravações que falharam: ficam na fila até o aluno tentar de novo ───
  const [pendingSaves, setPendingSaves] = useState<(() => Promise<boolean>)[]>([]);
  const [retrying, setRetrying] = useState(false);
  const persist = useCallback(async (save: () => Promise<boolean>) => {
    for (let attempt = 0; attempt < 2; attempt++) {
      if (await save().catch(() => false)) return true;
      if (attempt === 0) await new Promise((r) => setTimeout(r, 1500));
    }
    setPendingSaves((prev) => [...prev, save]);
    return false;
  }, []);
  const retrySaves = async () => {
    setRetrying(true);
    const batch = pendingSaves;
    const results = await Promise.all(batch.map((save) => save().catch(() => false)));
    setPendingSaves((prev) => prev.filter((save) => !batch.includes(save) || !results[batch.indexOf(save)]));
    setRetrying(false);
  };

  const navigate = (path: string) => {
    window.history.pushState({}, '', path);
    setCurrentPath(path);
  };

  useEffect(() => {
    // Supabase e provedores OAuth entregam access_token/refresh_token/code no hash
    // ou query da URL (magic link, recovery, OAuth). Removemos imediatamente da barra
    // de endereços para não vazar em Referer, histórico, analytics ou screenshots.
    // EXCEÇÃO: na página /reset-password o supabase-js precisa processar o hash
    // antes — removemos só depois (ele mesmo faz replaceState no onAuthStateChange).
    const isResetPage = window.location.pathname === '/reset-password';
    const url = new URL(window.location.href);
    const SENSITIVE = ['access_token', 'refresh_token', 'provider_token', 'token', 'token_hash', 'code', 'type', 'expires_in', 'expires_at'];
    let changed = false;
    for (const k of SENSITIVE) {
      if (url.searchParams.has(k)) { url.searchParams.delete(k); changed = true; }
    }
    if (!isResetPage && window.location.hash && /access_token=|refresh_token=|type=recovery/.test(window.location.hash)) {
      url.hash = '';
      changed = true;
    }
    if (changed) {
      window.history.replaceState({}, '', url.pathname + url.search + url.hash);
    }

    const onPop = () => setCurrentPath(window.location.pathname);
    window.addEventListener('popstate', onPop);
    supabase.auth.getSession()
      .then(({ data: { session: s } }) => {
        if (s) setSession(s);
      })
      .catch(() => { /* session fetch failed */ })
      .finally(() => setLoading(false));

    const sub = supabase.auth.onAuthStateChange((event, s) => {
      if (s && (event === 'SIGNED_IN' || event === 'TOKEN_REFRESHED' || event === 'MFA_CHALLENGE_VERIFIED' || event === 'USER_UPDATED')) {
        setSession(s);
      } else if (event === 'SIGNED_OUT') {
        setSession(null);
        // Limpa cache local para que o próximo usuário não herde XP/streak/
        // idade residuais da conta anterior neste navegador.
        try {
          localStorage.removeItem('ApexEnem_total_xp');
          localStorage.removeItem('ApexEnem_longest_streak');
          localStorage.removeItem('ApexEnem_user_birthdate');
        } catch { /* noop */ }
        setTotalXp(0);
        setLongestStreak(0);
      }
    });

    return () => {
      window.removeEventListener('popstate', onPop);
      sub.data.subscription.unsubscribe();
    };
  }, []);

  // Mantém a carteira de moedas sincronizada com o servidor (persistente por conta).
  useEffect(() => {
    if (session?.user && session?.access_token) {
      setApiAuthToken(session.access_token);
      setWalletAuthToken(session.access_token);
    } else {
      setApiAuthToken(null);
      setWalletAuthToken(null);
    }
  }, [session?.user?.id, session?.access_token]);

  // Usuário logado em rota pública/de auth → redireciona pra / (dashboard).
  // EXCEÇÃO: /controleparental/* é fluxo próprio do responsável — pode usar o
  // mesmo navegador que o estudante usou pra logar, não deve ser redirecionado.
  useEffect(() => {
    if (!session?.user) return;
    if (currentPath.startsWith('/controleparental/')) return;
    const PUBLIC_REDIRECT = new Set([
      '/login', '/signup',
      '/sobre', '/repertorios', '/autores',
    ]);
    const isAuthorPage = currentPath.startsWith('/autor/');
    if (PUBLIC_REDIRECT.has(currentPath) || isAuthorPage) {
      window.history.replaceState({}, '', '/');
      setCurrentPath('/');
    }
  }, [session?.user?.id, currentPath]);

  useEffect(() => {
    if (!session?.user || needsMfa) {
      setProfile(null);
      setPendingSaves([]);
      wrongRef.current = [];
      progressLoaded.current = false;
      setWrongAnswers([]);
      setTriProfile(EMPTY_TRI_PROFILE);
      setRequireOnboarding(false);
      setEssayCorrections([]);
      setSimuladosHistory([]);
      setActivityLogs([]);
      return;
    }

    let cancelled = false;
    (async () => {
      try {
        setLoadFailed(false);
        const p = await getProfile(session.user.id);
        if (cancelled) return;
        // Sem perfil: pode ser 2FA ativado em outro aparelho. A sessão nova traz os fatores.
        if (!p) {
          await supabase.auth.refreshSession();
          if (!cancelled) setLoadFailed(true);
          return;
        }
        setProfile(p);
        setRequireOnboarding(!p.serie);
        if (p.is_minor && p.parent_email && !session.user.app_metadata?.parent_notice_sent_at) sendParentalNotice(session.user.id);

        // Persiste birthdate pra consent.ts aplicar TFUA/TFCD/NPA no AdSense
        // (ECA Digital + LGPD Art. 14 §3º — proibido perfilamento publicitário
        // de menores, mesmo com consentimento parental).
        const bd = p?.birthdate || session.user.user_metadata?.birthdate;
        if (bd) {
          try { localStorage.setItem('ApexEnem_user_birthdate', bd); } catch { /* noop */ }
        } else {
          try { localStorage.removeItem('ApexEnem_user_birthdate'); } catch { /* noop */ }
        }

        // Sincroniza XP/streak COM O PROFILE (source of truth). Evita bug de o
        // user novo herdar XP residual do localStorage de outra conta.
        const serverXp = Number(p?.total_xp) || 0;
        const serverStreak = Number(p?.longest_streak) || 0;
        setTotalXp(serverXp);
        setLongestStreak(serverStreak);
        try {
          localStorage.setItem('ApexEnem_total_xp', String(serverXp));
          localStorage.setItem('ApexEnem_longest_streak', String(serverStreak));
        } catch { /* noop */ }

        // A ofensiva NÃO sobe ao entrar: só com ação de estudo (lib/ofensiva.ts,
        // mesma regra do app Android).

        const [essays, sims, logs, progress] = await Promise.all([
          fetchEssays(session.user.id),
          fetchSimulados(session.user.id),
          fetchLogs(session.user.id),
          session.user.email ? fetchLearningProgress(session.user.email).then((v) => ({ v })).catch(() => null) : Promise.resolve(null),
        ]);

        if (cancelled) return;
        setEssayCorrections(essays);
        setSimuladosHistory(sims);
        setActivityLogs(logs);
        if (progress && !progressLoaded.current) {
          progressLoaded.current = true;
          wrongRef.current = [...wrongRef.current, ...(progress.v?.wrongAnswers || [])];
          setWrongAnswers(wrongRef.current);
        }

        const responses = await fetchQuestionResponses(session.user.id).catch(() => [] as QuestionResponse[]);
        if (!cancelled && responses.length > 0) {
          setTriProfile(computeTriProfile(responses));
        }
      } catch (err) {
        console.error("Failed to load user data:", err);
        if (!cancelled) setLoadFailed(true);
      }
    })();
    return () => { cancelled = true; };
  }, [session?.user?.id, needsMfa, loadAttempt]);

  // Erros do aluno. A lista fica numa ref porque um simulado registra vários
  // erros de uma vez: lendo do estado, só o último sobrava.
  const wrongRef = useRef<WrongAnswer[]>([]);
  const progressLoaded = useRef(false);
  const wrongTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const updateWrongAnswers = (next: WrongAnswer[]) => {
    wrongRef.current = next;
    setWrongAnswers(next);
    const email = session?.user?.email;
    if (!email) return;
    if (wrongTimer.current) clearTimeout(wrongTimer.current);
    wrongTimer.current = setTimeout(() => void persist(async () => {
      if (!progressLoaded.current) {
        // A leitura inicial falhou: junta com o que está no servidor antes de gravar.
        const remote = await fetchLearningProgress(email);
        wrongRef.current = [...wrongRef.current, ...(remote?.wrongAnswers || [])];
        progressLoaded.current = true;
        setWrongAnswers(wrongRef.current);
      }
      return saveLearningProgress(email, { wrongAnswers: wrongRef.current });
    }), 300);
  };

  const handleWrongAnswer = (subject: string, source: 'simulado' | 'pergunta-ia' | 'redacao' | 'aula', meta?: QuestionMeta) => {
    const entry: WrongAnswer = {
      subject,
      method: meta?.method,
      topic: meta?.topic,
      source,
      timestamp: Date.now(),
    };
    updateWrongAnswers([entry, ...wrongRef.current]);

    if (meta?.statement && !entry.topic && !entry.method) {
      classifyQuestion(meta.statement, subject).then((cls) => {
        if (!cls.topic && !cls.method) return;
        updateWrongAnswers(wrongRef.current.map((w) => (
          w === entry ? { ...w, subject: cls.subject || w.subject, method: cls.method || w.method, topic: cls.topic || w.topic } : w
        )));
      }).catch(() => {});
    }
  };

  const handleSaveQuestionResponses = useCallback(async (responses: QuestionResponse[]) => {
    if (!session?.user?.id || responses.length === 0) return;
    await persist(() => saveQuestionResponses(session.user.id, responses));
    const allResponses = await fetchQuestionResponses(session.user.id).catch(() => [] as QuestionResponse[]);
    if (allResponses.length > 0) {
      setTriProfile(computeTriProfile(allResponses));
    }
  }, [session?.user?.id, persist]);

  useEffect(() => {
    if (isDarkMode) {
      document.documentElement.classList.add('dark');
    } else {
      document.documentElement.classList.remove('dark');
    }
    localStorage.setItem('ApexEnem_dark_theme', String(isDarkMode));
  }, [isDarkMode]);

  useEffect(() => {
    if (!session?.user) return;
    const cleanup = loadSpecialAds();
    return cleanup;
  }, [session?.user?.id]);



  const handleAuthSuccess = async () => {
    const { data: { session: s } } = await supabase.auth.getSession();
    if (s) setSession(s);
    // Limpa /login, /signup e qualquer query string residual da URL depois de autenticar
    if (window.location.pathname !== '/' || window.location.search || window.location.hash) {
      window.history.replaceState({}, '', '/');
      setCurrentPath('/');
    }
  };

  const handleOnboardingCompleted = async (data: { serie: string; targetScore: number; hardSubjects: string[]; targetCourses?: { cursoId: string; uniId: string; nota: number }[] }) => {
    if (!session?.user) return;
    try {
      const meta = session.user.user_metadata;
      let updated: any = null;
      await persist(async () => !!(updated = await upsertProfile({
        id: session.user.id,
        name: profile?.name || meta?.name || 'Estudante',
        region: profile?.region || meta?.region,
        state: profile?.state || meta?.state,
        city: profile?.city || meta?.city,
        serie: data.serie,
        target_score: data.targetScore,
        hard_subjects: data.hardSubjects,
        target_courses: data.targetCourses || null,
      })));
      setProfile(updated || { ...profile, serie: data.serie, target_score: data.targetScore, hard_subjects: data.hardSubjects, target_courses: data.targetCourses });
      setRequireOnboarding(false);

      const metasStr = data.targetCourses && data.targetCourses.length > 0
        ? ` Metas: ${data.targetCourses.length} curso(s) selecionado(s).`
        : '';
      const newLog: ActivityLog = {
        id: `act-${Date.now()}`,
        type: 'onboarding',
        title: 'Plano Adaptativo Personalizado',
        description: `Série mapeada: ${data.serie}. Meta estabelecida: ${data.targetScore} pontos.${metasStr}`,
        timeAgo: 'Agora mesmo',
        date: new Date().toISOString(),
      };

      await persist(() => saveLog({ ...newLog, user_id: session.user.id }));
      setActivityLogs(prev => [newLog, ...prev]);
    } catch (err) {
      console.error("Failed to save onboarding:", err);
    }
  };

  // O servidor limita e soma o XP; aqui só mostramos o total que ele devolve.
  const awardXp = (xp: number) => persist(async () => {
    const total = await trackXp(xp);
    if (total === null) return false;
    setTotalXp(total);
    try { localStorage.setItem('ApexEnem_total_xp', String(total)); } catch { /* noop */ }
    return true;
  });

  const handleAddCorrection = (newCorr: EssayCorrection, log: ActivityLog) => {
    if (!session?.user) return;
    const user_id = session.user.id;
    setEssayCorrections(prev => [newCorr, ...prev.filter((c) => c.id !== newCorr.id)]);
    setActivityLogs(prev => [log, ...prev]);
    // O servidor já gravou a correção com este mesmo id; aqui é a garantia.
    void persist(() => saveEssay({ ...newCorr, user_id }));
    void persist(() => saveLog({ ...log, user_id }));
    if ((newCorr.score || 0) < 700) handleWrongAnswer('Redação', 'redacao');
    registrarEstudo();
    void awardXp(XP_REWARDS.ESSAY_CORRECTION);
  };

  const handleSaveSimuladoResult = (scorePercent: number, subject: string) => {
    if (!session?.user) return;
    const user_id = session.user.id;
    const newSim = { scorePercent, date: new Date().toLocaleDateString('pt-BR'), subject };
    const log: ActivityLog = {
      id: `act-${Date.now()}`,
      type: 'simulado',
      title: 'Simulado Finalizado',
      description: `Matéria: ${subject}. Acerto: ${scorePercent}%.`,
      timeAgo: 'Agora mesmo',
      date: new Date().toISOString(),
    };
    setSimuladosHistory(prev => [newSim, ...prev]);
    setActivityLogs(prev => [log, ...prev]);
    void persist(() => saveSimulado({ ...newSim, user_id }));
    void persist(() => saveLog({ ...log, user_id }));
    registrarEstudo();
    void awardXp(scorePercent === 100 ? XP_REWARDS.SIMULADO_PERFECT : scorePercent >= 80 ? XP_REWARDS.SIMULADO_HIGH_SCORE : XP_REWARDS.SIMULADO_PASS);
  };

  const handleLogout = async () => {
    try {
      await supabase.auth.signOut();
    } catch (err) {
      console.error("Logout failed:", err);
    }
  };

  const handleUpdateProfile = async (updated: any) => {
    if (!session?.user) return;
    try {
      // Mapeia camelCase do frontend para snake_case das colunas em public.profiles.
      // Também remove campos que não existem na tabela (email, streak etc. vêm do auth).
      const DB_COLUMNS = new Set([
        'id', 'name', 'serie', 'region', 'state', 'city',
        'target_score', 'hard_subjects', 'avatar',
        'target_courses',
      ]);
      const mapped: Record<string, any> = { id: session.user.id };
      for (const [k, v] of Object.entries(updated)) {
        if (v === undefined) continue;
        const snake = k === 'targetScore' ? 'target_score'
          : k === 'hardSubjects' ? 'hard_subjects'
          : k;
        if (DB_COLUMNS.has(snake)) mapped[snake] = v;
      }
      await persist(async () => !!(await upsertProfile(mapped)));
      const p = await getProfile(session.user.id);
      if (p) setProfile(p);
    } catch (err) {
      console.error("Failed to update profile:", err);
    }
  };

  const handleClearLocalData = async () => {
    if (!session?.user) return;
    try {
      const cleared = await Promise.all([
        deleteEssaysByUser(session.user.id),
        deleteSimuladosByUser(session.user.id),
        deleteLogsByUser(session.user.id),
        deleteLearningProgress(session.user.id, session.user.email || ''),
      ]);
      if (cleared.includes(false)) {
        alert('Não foi possível limpar todos os dados agora. Tente de novo em instantes.');
        return;
      }

      wrongRef.current = [];
      setWrongAnswers([]);
      setTriProfile(EMPTY_TRI_PROFILE);

      setEssayCorrections([]);
      setSimuladosHistory([]);
      setActivityLogs([]);
      setRequireOnboarding(true);

      const p = await getProfile(session.user.id);
      setProfile(p);
    } catch (err) {
      console.error("Failed to clear data:", err);
    }
  };

  const handleDeleteAccount = async () => {
    if (!session?.user || !confirm('Tem certeza? Esta ação é irreversível.')) return;

    try {
      const { data: { session: activeSession } } = await supabase.auth.getSession();
      const token = activeSession?.access_token;

      if (!token) {
        console.error("No access token found");
        return;
      }

      const res = await fetch('/api/delete-account', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${token}`,
        },
        body: JSON.stringify({ confirm: 'APAGAR MINHA CONTA' }),
      });

      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        console.error("Delete account failed:", body.error || res.statusText);
        alert(body.error || 'Não foi possível excluir a conta agora. Tente novamente em instantes.');
        return;
      }

      await supabase.auth.signOut();
    } catch (err) {
      console.error("Failed to delete account:", err);
      alert('Sem conexão. A conta não foi excluída. Tente de novo.');
    }
  };

  const currentUser = useMemo(() => ({
    name: profile?.name || 'Estudante',
    email: session?.user?.email || '',
    region: profile?.region,
    state: profile?.state,
    city: profile?.city,
    avatar: profile?.avatar,
    serie: profile?.serie,
    targetScore: profile?.target_score,
    hardSubjects: profile?.hard_subjects,
    streak: ofensivaAtual(profile?.streak, profile?.last_login_date),
    lastLoginDate: profile?.last_login_date,
    confirmed: true,
    totalXp,
    longestStreak: Math.max(longestStreak, profile?.streak || 0),
  }), [profile, session, totalXp, longestStreak]);

  const gamificationStats = useMemo(() => computeGamificationStats({
    essays: essayCorrections,
    simulados: simuladosHistory,
    streak: ofensivaAtual(profile?.streak, profile?.last_login_date),
    longestStreak: Math.max(longestStreak, profile?.streak || 0),
    totalXp,
  }), [essayCorrections, simuladosHistory, profile, longestStreak, totalXp]);

  const unlockedAchievements = useMemo(() => getUnlockedAchievements(gamificationStats), [gamificationStats]);
  const allAchievements = useMemo(() => getAllAchievements(gamificationStats), [gamificationStats]);

  if (loading) {
    return (
      <div role="status" aria-label="Carregando" className="min-h-screen flex bg-[#fcf8ff] dark:bg-[#0a0814]">
        <div className="hidden lg:flex w-64 shrink-0 flex-col gap-3 border-r border-slate-200 dark:border-slate-800 p-5">
          <Skeleton className="h-9 w-36 mb-4" />
          {Array.from({ length: 7 }, (_, i) => <div key={i} aria-hidden="true" className="skeleton h-10 rounded-xl" />)}
        </div>
        <div className="flex-1 p-4 md:p-8 max-w-6xl">
          <ViewSkeleton />
        </div>
      </div>
    );
  }

  if (currentPath === '/sobre') {
    return (
      <>
        <AboutPage onStart={() => navigate('/login')} onSignup={() => navigate('/signup')} onBack={() => navigate('/')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/termos') {
    return (
      <>
        <TermsPage onBack={() => navigate('/signup')} onSignup={() => navigate('/signup')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/privacidade') {
    return (
      <>
        <PrivacyPage onBack={() => navigate('/signup')} onSignup={() => navigate('/signup')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/cookies') {
    return (
      <>
        <CookiePolicyPage onBack={() => navigate('/signup')} onSignup={() => navigate('/signup')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/assinatura') {
    return (
      <>
        <SubscriptionTermsPage onBack={() => navigate('/signup')} onSignup={() => navigate('/signup')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/reembolso') {
    return (
      <>
        <RefundPolicyPage onBack={() => navigate('/signup')} onSignup={() => navigate('/signup')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/denunciar') {
    return (
      <>
        <DenunciarPage />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/reset-password') {
    return (
      <>
        <ResetPasswordPage />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/responsavel') {
    return (
      <>
        <ResponsavelPage />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath.startsWith('/controleparental/')) {
    return (
      <>
        <ControleParentalPage />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/autores' || currentPath.startsWith('/autor/')) {
    const slug = currentPath.startsWith('/autor/') ? decodeURIComponent(currentPath.slice('/autor/'.length)) : undefined;
    return (
      <>
        <AuthorsView slug={slug} />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/contato') {
    return (
      <>
        <ContactPage />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/repertorios') {
    return (
      <>
        <RepertoiresView />
        <CookieConsentBanner />
      </>
    );
  }

  if (currentPath === '/planos') {
    return (
      <>
        <PlansPage onSignup={() => navigate('/signup')} onLogin={() => navigate('/login')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (!session?.user) {
    if (currentPath === '/login' || currentPath === '/signup') {
      return (
        <>
          <AuthView defaultTab={currentPath === '/login' ? 'login' : 'signup'} onSuccess={handleAuthSuccess} onBack={() => navigate('/')} />
          <CookieConsentBanner />
        </>
      );
    }
    return (
      <>
        <LandingPage onStart={() => navigate('/login')} onSignup={() => navigate('/signup')} />
        <CookieConsentBanner />
      </>
    );
  }

  if (needsMfa) return <MfaGate onLogout={handleLogout} />;

  if (!profile) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center gap-4 p-6 text-center bg-[#fcf8ff] dark:bg-[#0a0814] text-slate-700 dark:text-slate-200">
        {loadFailed ? (
          <>
            <p role="alert" className="text-sm">Não foi possível carregar seus dados. Verifique sua conexão.</p>
            <button type="button" onClick={() => setLoadAttempt((n) => n + 1)} className="px-5 py-2.5 bg-blue-600 hover:bg-blue-700 text-white text-xs font-bold rounded-xl cursor-pointer">Tentar de novo</button>
          </>
        ) : <p role="status" className="text-sm">Carregando seus dados…</p>}
        <button type="button" onClick={handleLogout} className="text-xs underline text-slate-500 cursor-pointer">Sair da conta</button>
      </div>
    );
  }

  if (!profile.birthdate) {
    return (
      <CompletarCadastro
        userId={session.user.id}
        email={session.user.email || ''}
        onLogout={handleLogout}
        onDone={(p) => {
          setProfile(p);
          try { localStorage.setItem('ApexEnem_user_birthdate', p.birthdate); } catch { /* noop */ }
          if (p.is_minor) sendParentalNotice(session.user.id);
        }}
      />
    );
  }

  if (requireOnboarding) {
    const userProfile = {
      name: profile?.name || 'Estudante',
      email: session.user.email || '',
      region: profile?.region,
      state: profile?.state,
      city: profile?.city,
      confirmed: true,
      streak: ofensivaAtual(profile?.streak, profile?.last_login_date),
      lastLoginDate: new Date().toISOString().split('T')[0],
    };
    return (
      <>
        <OnboardingView currentUser={userProfile as any} onCompleted={handleOnboardingCompleted} />
      </>
    );
  }

  return (
    <>
      <div id="app-workspace" className="min-h-screen lg:h-screen bg-slate-50 dark:bg-[#0f172a] text-[#1b1b24] dark:text-[#f3effc] flex flex-col lg:flex-row transition-colors duration-300 pb-16 lg:pb-0 lg:overflow-hidden">
      {pendingSaves.length > 0 && (
        <div role="alert" className="fixed inset-x-3 bottom-20 lg:bottom-4 z-[95] mx-auto max-w-lg flex items-center gap-3 p-3 rounded-2xl border border-amber-300 dark:border-amber-800 bg-amber-50 dark:bg-amber-950 text-amber-900 dark:text-amber-100 text-xs shadow-lg">
          <span className="flex-1">Parte do seu progresso ainda não foi salva. Não feche esta página.</span>
          <button type="button" disabled={retrying} onClick={retrySaves} className="shrink-0 px-3 py-2 rounded-xl bg-amber-600 hover:bg-amber-700 disabled:opacity-60 text-white font-bold cursor-pointer">{retrying ? 'Salvando…' : 'Tentar de novo'}</button>
        </div>
      )}
      <a href="#view-pane" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[100] focus:px-4 focus:py-2 focus:rounded-xl focus:bg-blue-600 focus:text-white focus:text-sm focus:font-bold">
        Pular para o conteúdo
      </a>
      <Sidebar
        currentUser={currentUser as any}
        activeTab={activeTab}
        setActiveTab={setActiveTab}
        onLogout={handleLogout}
        isDarkMode={isDarkMode}
        toggleDarkMode={() => setIsDarkMode(!isDarkMode)}
      />
      <main id="view-pane" tabIndex={-1} className="flex-grow p-4 sm:p-6 md:p-10 lg:p-12 pb-24 lg:pb-12 max-w-7xl mx-auto w-full lg:overflow-y-auto lg:h-screen overflow-x-hidden">
        <Suspense fallback={<ViewSpinner />}>
          <div key={activeTab} className="animate-view-in">
          {activeTab === 'dashboard' && (
            <DashboardView
              currentUser={currentUser as any}
              setActiveTab={setActiveTab}
              essayCorrections={essayCorrections}
              simuladosHistory={simuladosHistory}
              activityLogs={activityLogs}
              gamificationStats={gamificationStats}
              achievements={allAchievements}
              triProfile={triProfile}
            />
          )}
          {activeTab === 'redacao' && (
            <RedacaoView
              onAddCorrection={handleAddCorrection}
              essayCorrections={essayCorrections}
            />
          )}
          {activeTab === 'perguntas' && (
            <PerguntasView onWrongAnswer={handleWrongAnswer} hardSubjects={profile?.hard_subjects || []} triProfile={triProfile} onSaveResponses={handleSaveQuestionResponses} />
          )}
          {activeTab === 'simulados' && (
            <SimuladosView
              onSaveSimuladoResult={handleSaveSimuladoResult}
              onWrongAnswer={handleWrongAnswer}
              accessToken={session.access_token}
              wrongAnswers={wrongAnswers}
              triProfile={triProfile}
              onSaveResponses={handleSaveQuestionResponses}
            />
          )}
          {activeTab === 'aulas' && (
            <AulasView currentUser={currentUser as any} wrongAnswers={wrongAnswers} studentName={profile?.name || currentUser.name} studentId={(session?.user?.id || '').slice(0, 8).toUpperCase()} />
          )}
          {activeTab === 'salas' && (
            <SalasView currentUser={currentUser as any} />
          )}
          {activeTab === 'aprendizado' && (
            <AprendizadoView
              essayCorrections={essayCorrections}
              simuladosHistory={simuladosHistory}
              currentUser={currentUser as any}
              accessToken={session.access_token}
              wrongAnswers={wrongAnswers}
              onWrongAnswer={handleWrongAnswer}
              triProfile={triProfile}
              onSaveResponses={handleSaveQuestionResponses}
            />
          )}
          {activeTab === 'configuracoes' && (
            <ConfiguracoesView
              currentUser={currentUser as any}
              isDarkMode={isDarkMode}
              toggleDarkMode={() => setIsDarkMode(!isDarkMode)}
              onLogout={handleLogout}
              onClearLocalData={handleClearLocalData}
              onDeleteAccount={handleDeleteAccount}
              onUpdateProfile={handleUpdateProfile}
            />
          )}
          {activeTab === 'perfil' && (
            <PerfilView
              currentUser={currentUser as any}
              essayCorrections={essayCorrections}
              simuladosHistory={simuladosHistory}
              activityLogs={activityLogs}
              wrongAnswers={wrongAnswers}
              gamificationStats={gamificationStats}
              achievements={allAchievements}
              setActiveTab={setActiveTab}
              triProfile={triProfile}
            />
          )}
          {activeTab === 'repertorios' && <RepertoireSearch embedded />}
          {activeTab === 'teacher' && (
            <TeacherPlanView
              accessToken={session.access_token}
              onUpgrade={() => { window.history.pushState({}, '', '/planos'); setCurrentPath('/planos'); }}
            />
          )}
          </div>
        </Suspense>
      </main>
      </div>
    </>
  );
}
