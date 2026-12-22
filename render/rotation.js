// ─── Rotação de provedores de IA com "geladeira" (cooldown) ──────────────────
// Cada erro tira de circulação só o que realmente está indisponível:
//   • modelo que saiu do ar (404)            → o modelo, por 12 h
//   • provedor do OpenRouter lotado (429)    → o modelo, em todas as chaves
//   • limite da conta/chave (429)            → a chave
//   • Groq (429)                             → a organização: a cota é dela, e
//                                              não de cada chave
//   • pedido maior que o limite (413)        → o provedor, só para este job
// Com tudo ocupado, o job espera a primeira vaga em vez de gastar tentativas.

const MIN = 60_000;
const HOUR = 60 * MIN;
const MAX_TRIES = 60;

/** Erro HTTP de provedor, com o corpo guardado para decidir o cooldown. */
function providerError(name, r, bodyText) {
  const body = String(bodyText || "");
  const err = new Error(`${name} ${r.status}${body ? " " + body.replace(/\s+/g, " ").slice(0, 300) : ""}`);
  err.status = r.status;
  err.body = body;
  const ra = Number(r.headers.get("retry-after"));
  if (Number.isFinite(ra) && ra > 0) err.retryAfterMs = ra * 1000;
  return err;
}

/** Modelos da variável de ambiente primeiro; os padrões ficam como reserva. */
function modelList(envValue, defaults, allow = () => true) {
  const fromEnv = String(envValue || "").split(",").map((m) => m.trim()).filter(Boolean);
  return [...new Set([...fromEnv, ...defaults])].filter(allow);
}

/** Tempo pedido no texto do erro ("try again in 1m29.5s", "retryDelay": "34s"). */
function waitFromBody(body) {
  const m = /(?:try again in|retryDelay"?\s*:?\s*"?)\s*(?:(\d+)h)?(?:(\d+)m(?!s))?(?:([\d.]+)s)?/i.exec(body || "");
  if (!m) return 0;
  return ((Number(m[1]) || 0) * 3600 + (Number(m[2]) || 0) * 60 + (Number(m[3]) || 0)) * 1000;
}

function createRotation({ now = Date.now, sleep = (ms) => new Promise((r) => setTimeout(r, ms)) } = {}) {
  const until = new Map();   // id → horário em que volta
  const orgOf = new Map();   // chave Groq → organização

  const modelGate = (a) => `model:${a.provider}:${a.model}`;
  const gates = (a) => [a.keyId, modelGate(a), orgOf.get(a.keyId)].filter(Boolean);
  const readyAt = (a) => Math.max(0, ...gates(a).map((g) => until.get(g) || 0));
  const ready = (a) => readyAt(a) <= now();
  const cool = (id, ms) => until.set(id, Math.max(until.get(id) || 0, now() + ms));

  function penalize(a, err) {
    const st = err?.status;
    const body = err?.body || "";
    const wait = err?.retryAfterMs || waitFromBody(body);
    const daily = /per[- ]?day|daily|\b(TPD|RPD)\b/i.test(body);
    if (st === 429) {
      const ms = Math.min(wait || (daily ? HOUR : MIN), 6 * HOUR);
      if (a.provider === "groq") {
        const org = /organization\s+[`'"]?(org_\w+)/i.exec(body)?.[1];
        if (org) orgOf.set(a.keyId, `groq-org:${org}`);
        cool(orgOf.get(a.keyId) || a.keyId, ms);
      } else if (a.provider === "openrouter" && !/rate limit exceeded|free-models-per/i.test(body)) {
        cool(modelGate(a), ms);
      } else if (a.provider === "gemini") {
        cool(modelGate(a), ms); // cota do Gemini é por modelo
      } else {
        cool(a.keyId, ms);
      }
    } else if (st === 404) {
      cool(modelGate(a), 12 * HOUR);
    } else if (st === 401 || st === 402 || st === 403) {
      cool(a.keyId, HOUR);
    } else if (st === 400) {
      cool(modelGate(a), 5 * MIN);
    } else if (st >= 500 || st === 0) {
      cool(modelGate(a), 20_000);
    }
  }

  /**
   * Tenta um candidato por vez até dar certo ou acabar o prazo.
   * @returns {{ value?: any, via?: string, error?: string, tries: number }}
   */
  async function run({ candidates, call, deadline, onError = () => {} }) {
    const badOutput = new Map();
    const skipProvider = new Set();
    let tries = 0;
    let error = "nenhum modelo de IA disponível";
    while (now() < deadline && tries < MAX_TRIES) {
      const usable = candidates().filter((a) => !skipProvider.has(a.provider) && (badOutput.get(modelGate(a)) || 0) < 2);
      if (usable.length === 0) break;
      const a = usable.find(ready);
      if (!a) {
        const soonest = Math.min(...usable.map(readyAt));
        if (soonest >= deadline) break;
        // Fatias de até 15 s: outro job pode descobrir algo novo nesse meio-tempo.
        await sleep(Math.max(500, Math.min(15_000, soonest - now())));
        continue;
      }
      tries++;
      try {
        return { value: await call(a), via: a.name || a.model, tries };
      } catch (err) {
        error = String(err?.message || err).slice(0, 300);
        onError(a, err);
        if (err?.status === 413) skipProvider.add(a.provider);
        else if (err?.status === undefined) badOutput.set(modelGate(a), (badOutput.get(modelGate(a)) || 0) + 1);
        else penalize(a, err);
      }
    }
    return { error, tries };
  }

  return { run, ready, penalize, coolingCount: () => [...until.values()].filter((t) => t > now()).length };
}

module.exports = { createRotation, providerError, modelList };
