import { supabase } from './supabase';

/** Registra no servidor (que limita e soma). Devolve o XP total, ou null se falhou. */
async function postTrack(payload: { kind: 'lesson' | 'video_minutes' | 'xp'; value: number }): Promise<number | null> {
  try {
    const { data: { session } } = await supabase.auth.getSession();
    if (!session?.access_token) return null;
    const res = await fetch('/api/salas/track', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${session.access_token}` },
      body: JSON.stringify(payload),
    });
    const data = res.ok ? await res.json() : null;
    return typeof data?.total_xp === 'number' ? data.total_xp : null;
  } catch {
    return null;
  }
}

export function trackLessonCompleted(count = 1) { return postTrack({ kind: 'lesson', value: count }); }
export function trackVideoMinutes(minutes: number) { return postTrack({ kind: 'video_minutes', value: Math.max(0, Math.round(minutes)) }); }
export function trackXp(xp: number) { return postTrack({ kind: 'xp', value: Math.max(0, Math.round(xp)) }); }
