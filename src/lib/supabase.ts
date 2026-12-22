import { createClient } from '@supabase/supabase-js';

const supabaseUrl = import.meta.env.VITE_SUPABASE_URL || '';
const supabaseAnonKey = import.meta.env.VITE_SUPABASE_ANON_KEY || '';

export const supabase = createClient(supabaseUrl, supabaseAnonKey);

let _tablesChecked = false;
let _tablesOk = false;

async function checkTables() {
  if (_tablesChecked) return _tablesOk;
  const { error } = await supabase.from('profiles').select('id').limit(1).maybeSingle();
  _tablesOk = !(error?.message?.includes('does not exist') || error?.message?.includes('relation'));
  _tablesChecked = true;
  return _tablesOk;
}

// Upload de avatar pro bucket "avatars" (public read). Caminho: userId/arquivo.
// RLS no bucket deve permitir INSERT/UPDATE/DELETE pelo próprio dono.
export async function uploadAvatar(file: File, userId: string): Promise<string | null> {
  if (!userId || !file) return null;
  const ext = (file.name.split('.').pop() || 'jpg').toLowerCase();
  const safeExt = /^(png|jpe?g|webp|gif)$/.test(ext) ? ext : 'jpg';
  const path = `${userId}/avatar-${Date.now()}.${safeExt}`;
  const { error } = await supabase.storage.from('avatars').upload(path, file, {
    cacheControl: '3600',
    upsert: true,
    contentType: file.type || `image/${safeExt}`,
  });
  if (error) {
    console.warn('[uploadAvatar] failed:', error.message);
    return null;
  }
  const { data } = supabase.storage.from('avatars').getPublicUrl(path);
  return data?.publicUrl || null;
}

export async function isSupabaseReady() {
  const { error } = await supabase.from('profiles').select('id').limit(1).maybeSingle();
  return !(error?.message?.includes('does not exist') || error?.message?.includes('relation'));
}

export async function getCurrentUser() {
  const { data: { user } } = await supabase.auth.getUser();
  return user;
}

/** Lança erro se a leitura falhar: "sem internet" não pode parecer "perfil vazio". */
export async function getProfile(userId: string) {
  const { data, error } = await supabase.from('profiles').select('*').eq('id', userId).maybeSingle();
  if (error) throw new Error(error.message);
  return data;
}

export async function upsertProfile(profile: any) {
  try {
    const { data, error } = await supabase
      .from('profiles')
      .upsert(profile, { onConflict: 'id' })
      .select()
      .single();
    if (error) return null;
    return data;
  } catch {
    return null;
  }
}

export async function fetchEssays(userId: string) {
  try {
    const { data } = await supabase
      .from('essay_corrections')
      .select('*')
      .eq('user_id', userId)
      .order('created_at', { ascending: false });
    // O banco guarda general_feedback; a tela usa generalFeedback.
    return (data || []).map((e: any) => ({ ...e, generalFeedback: e.general_feedback || '' }));
  } catch {
    return [];
  }
}

export async function saveEssay(essay: any) {
  try {
    const mapped = {
      id: essay.id,
      user_id: essay.user_id,
      title: essay.title,
      text: essay.text,
      score: essay.score,
      general_feedback: essay.generalFeedback || essay.general_feedback || '',
      competencies: essay.competencies || [],
      strengths: essay.strengths || [],
      weaknesses: essay.weaknesses || [],
      date: essay.date,
    };
    const { error } = await supabase
      .from('essay_corrections')
      .upsert(mapped, { onConflict: 'id' });
    return !error;
  } catch {
    return false;
  }
}

export async function deleteEssaysByUser(userId: string) {
  try {
    const { error } = await supabase.from('essay_corrections').delete().eq('user_id', userId);
    return !error;
  } catch {
    return false;
  }
}

export async function fetchSimulados(userId: string) {
  try {
    const { data } = await supabase
      .from('simulado_history')
      .select('*')
      .eq('user_id', userId)
      .order('created_at', { ascending: false });
    return data || [];
  } catch {
    return [];
  }
}

export async function saveSimulado(sim: any) {
  try {
    const { error } = await supabase
      .from('simulado_history')
      .insert(sim);
    return !error;
  } catch {
    return false;
  }
}

export async function deleteSimuladosByUser(userId: string) {
  try {
    const { error } = await supabase.from('simulado_history').delete().eq('user_id', userId);
    return !error;
  } catch {
    return false;
  }
}

export async function fetchLogs(userId: string) {
  try {
    const { data } = await supabase
      .from('activity_logs')
      .select('*')
      .eq('user_id', userId)
      .order('created_at', { ascending: false });
    return data || [];
  } catch {
    return [];
  }
}

export async function saveLog(log: any) {
  try {
    const { error } = await supabase
      .from('activity_logs')
      .upsert(log, { onConflict: 'id' });
    return !error;
  } catch {
    return false;
  }
}

export async function deleteLogsByUser(userId: string) {
  try {
    const { error } = await supabase.from('activity_logs').delete().eq('user_id', userId);
    return !error;
  } catch {
    return false;
  }
}

export async function saveLearningProgress(email: string, progress: { chapters?: any[]; xpPoints?: number; wrongAnswers?: any[] }) {
  try {
    const { error } = await supabase
      .from('ApexEnem_progress')
      .upsert(
        { email: email.toLowerCase(), progress, updated_at: new Date().toISOString() },
        { onConflict: 'email' }
      );
    if (error?.message?.includes('relation') || error?.message?.includes('does not exist')) {
      return false;
    }
    return !error;
  } catch {
    return false;
  }
}

/** Lança erro se a leitura falhar, para ninguém gravar por cima do que não conseguiu ler. */
export async function fetchLearningProgress(email: string) {
  const { data, error } = await supabase
    .from('ApexEnem_progress').select('progress').eq('email', email.toLowerCase()).maybeSingle();
  if (error) throw new Error(error.message);
  return data?.progress || null;
}

export async function deleteLearningProgress(userId: string, email: string) {
  const [progress, responses] = await Promise.all([
    supabase.from('ApexEnem_progress').delete().eq('email', email.toLowerCase()),
    supabase.from('question_responses').delete().eq('user_id', userId),
  ]);
  return !progress.error && !responses.error;
}

export async function saveQuestionResponses(userId: string, responses: any[]) {
  try {
    const mapped = responses.map(r => ({
      id: r.id,
      user_id: userId,
      question_id: r.questionId,
      selected_answer: r.selectedAnswer,
      correct_answer: r.correctAnswer,
      is_correct: r.isCorrect,
      subject: r.subject,
      source: r.source,
      item_params: r.itemParams,
      response_time_ms: r.responseTimeMs || null,
    }));
    const { error } = await supabase
      .from('question_responses')
      .upsert(mapped, { onConflict: 'id', ignoreDuplicates: true });
    if (error?.message?.includes('relation') || error?.message?.includes('does not exist')) {
      return false;
    }
    return !error;
  } catch {
    return false;
  }
}

export async function fetchQuestionResponses(userId: string, subject?: string) {
  try {
    let query = supabase
      .from('question_responses')
      .select('*')
      .eq('user_id', userId)
      .order('created_at', { ascending: false });
    if (subject) {
      query = query.eq('subject', subject);
    }
    const { data, error } = await query;
    if (error?.message?.includes('relation') || error?.message?.includes('does not exist')) {
      return [];
    }
    return (data || []).map((r: any) => ({
      id: r.id,
      userId: r.user_id,
      questionId: r.question_id,
      selectedAnswer: r.selected_answer,
      correctAnswer: r.correct_answer,
      isCorrect: r.is_correct,
      subject: r.subject,
      source: r.source,
      itemParams: r.item_params,
      responseTimeMs: r.response_time_ms,
      createdAt: new Date(r.created_at).getTime(),
    }));
  } catch {
    return [];
  }
}
