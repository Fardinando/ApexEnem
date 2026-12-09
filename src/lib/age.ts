/**
 * Idade completa a partir de "AAAA-MM-DD".
 * Não usa new Date(iso): essa forma lê a data como UTC meia-noite e, no fuso
 * de Brasília (UTC-3), vira o dia anterior. Quem faz 13 anos hoje aparecia
 * com 12 e era barrado no cadastro.
 */
export function ageFromIsoDate(iso?: string | null, today: Date = new Date()): number | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso || '');
  if (!m) return null;
  const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3]);
  if (mo < 1 || mo > 12 || d < 1 || d > 31) return null;
  let age = today.getFullYear() - y;
  const tm = today.getMonth() + 1, td = today.getDate();
  if (tm < mo || (tm === mo && td < d)) age--;
  return age;
}
