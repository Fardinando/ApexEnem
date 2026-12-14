// Nomes das videoaulas (sem dependências: dá para testar sozinho).

const semAcento = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();

/**
 * Nome limpo da aula a partir do nome do arquivo (o assunto já aparece separado):
 * "Questão 003 - Questoes ENEM - Matematica Geral" -> "Questão 003"
 * "Questão 136 - Prova Amarela - Questoes ENEM - ..." -> "Questão 136 · Prova Amarela"
 * "01 - Conjuntos - Aula 01 - Conjuntos" -> "Aula 01"
 * "VID-20200419-WA0012 - ..." -> "Aula gravada em 19/04/2020"
 */
export function nomeDaAula(v: { title: string; topic: string | null }): string {
  let partes = v.title.split(' - ').map((s) => s.trim()).filter(Boolean);
  if (partes.length > 1 && v.topic) partes.pop(); // último pedaço = pasta do assunto
  const assunto = v.topic ? semAcento(v.topic) : '';
  partes = partes.filter((p, i) => i === 0 || (semAcento(p) !== assunto && semAcento(p) !== 'questoes enem'));
  if (partes.length > 1 && /^\d+$/.test(partes[0])) partes = partes.slice(1);
  let nome = partes.join(' · ') || v.title;
  const wa = nome.match(/^VID-(\d{4})(\d{2})(\d{2})-WA\d+/i);
  if (wa) nome = `Aula gravada em ${wa[3]}/${wa[2]}/${wa[1]}`;
  return nome.charAt(0).toUpperCase() + nome.slice(1);
}

