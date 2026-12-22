import { refreshWallet } from './coins';

/** A IA ainda está trabalhando: o servidor entrega (e só então cobra) quando terminar. */
export class AiStillRunning extends Error {}

const POLL_MS = 2500;
const MAX_WAIT_MS = 240_000; // fila do servidor de IA em horário de pico

/**
 * Pede uma tarefa de IA e espera o resultado. O servidor reserva as moedas ao
 * aceitar e devolve se falhar; por isso não repetimos o pedido sozinhos.
 */
export async function requestAi<T = any>(path: string, body: unknown): Promise<{ cura: string; result: T }> {
  try {
    const res = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
    const data = await res.json().catch(() => null);
    if (!res.ok || !data?.cura) throw new Error(data?.error || `Erro do servidor (${res.status}). Tente novamente.`);

    const deadline = Date.now() + MAX_WAIT_MS;
    while (Date.now() < deadline) {
      await new Promise((r) => setTimeout(r, POLL_MS));
      const task = await fetch(`/api/ai-task/${data.cura}`).then((r) => (r.ok ? r.json() : null)).catch(() => null);
      if (task?.status === 'error') throw new Error(task.error || 'A IA não conseguiu concluir agora. Tente novamente.');
      if (task?.status === 'done') {
        return { cura: data.cura, result: typeof task.result === 'string' ? JSON.parse(task.result) : task.result };
      }
    }
    throw new AiStillRunning('A IA está demorando mais que o normal.');
  } finally {
    refreshWallet(); // o saldo certo é o do servidor
  }
}
