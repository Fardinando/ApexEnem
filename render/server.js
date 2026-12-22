require("dotenv").config();
const express = require("express");
const cors = require("cors");
const crypto = require("crypto");
const { createRotation, providerError, modelList } = require("./rotation");

const app = express();
app.set("trust proxy", 1);

// ─── CORS restrito (allowlist) ────────────────────────────────────────────────
const ALLOWED_ORIGINS = (process.env.ALLOWED_ORIGINS || "")
  .split(",")
  .map((o) => o.trim())
  .filter(Boolean);

app.use(
  cors({
    origin(origin, cb) {
      if (!origin) return cb(null, true);
      if (ALLOWED_ORIGINS.length === 0) return cb(null, false);
      return cb(null, ALLOWED_ORIGINS.includes(origin));
    },
    methods: ["GET", "POST", "OPTIONS"],
    allowedHeaders: ["Content-Type", "x-internal-key"],
  })
);
app.use(express.json({ limit: "2mb" }));

// ─── Autenticação interna (segredo compartilhado) ─────────────────────────────
// Este serviço guarda ~20 chaves de IA. Ele NÃO deve ser exposto publicamente:
// apenas o backend (Vercel) fala com ele, enviando o header x-internal-key.
const INTERNAL_API_KEY = process.env.INTERNAL_API_KEY;
function sameSecret(a, b) {
  const x = Buffer.from(String(a || "")), y = Buffer.from(b);
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}
function requireInternalKey(req, res, next) {
  if (!INTERNAL_API_KEY) {
    return res.status(503).json({ error: "Serviço de IA não configurado (INTERNAL_API_KEY ausente)." });
  }
  const provided = req.headers["x-internal-key"];
  if (!sameSecret(provided, INTERNAL_API_KEY)) {
    return res.status(401).json({ error: "Não autorizado." });
  }
  next();
}

const PORT = process.env.PORT || 3001;

// ─── API Keys ────────────────────────────────────────────────────────────────
const googleApiKey = process.env.GOOGLE_API_KEY;

const groqKeys = [
  process.env.GROQ_API_KEY_V1, process.env.GROQ_API_KEY_V2, process.env.GROQ_API_KEY_V3,
  process.env.GROQ_API_KEY_V4, process.env.GROQ_API_KEY_V5, process.env.GROQ_API_KEY_V6,
  process.env.GROQ_API_KEY_V7, process.env.GROQ_API_KEY_V8, process.env.GROQ_API_KEY_V9,
  process.env.GROQ_API_KEY_V10,
].filter(Boolean);

const openRouterKeys = [
  process.env.OPENROUTER_API_KEY_V1, process.env.OPENROUTER_API_KEY_V2, process.env.OPENROUTER_API_KEY_V3,
  process.env.OPENROUTER_API_KEY_V4, process.env.OPENROUTER_API_KEY_V5, process.env.OPENROUTER_API_KEY_V6,
  process.env.OPENROUTER_API_KEY_V7, process.env.OPENROUTER_API_KEY_V8, process.env.OPENROUTER_API_KEY_V9,
  process.env.OPENROUTER_API_KEY_V10,
].filter(Boolean);

// ─── Rotação de chaves ───────────────────────────────────────────────────────
// Regras de cooldown em rotation.js (testes em tests/ia-rotacao.test.ts).
const rotation = createRotation();
const rr = { groq: 0, openrouter: 0 };
/** Lista começando do ponteiro round-robin, com o número de cada chave. */
function rotated(list, kind) {
  if (list.length === 0) return [];
  const start = rr[kind]++ % list.length;
  return list.map((_, i) => ({ key: list[(start + i) % list.length], n: ((start + i) % list.length) + 1 }));
}

// ─── Job Queue ───────────────────────────────────────────────────────────────
// Pedidos acima da capacidade ESPERAM na fila (status "processing" com
// queuePosition) em vez de serem recusados com 429.
const jobs = new Map();
const waiting = [];                   // fila FIFO de { cura, opts }
const MAX_JOBS = 600;                 // fila + em processamento + concluídos recentes
const MAX_WAITING = 400;
const MAX_ACTIVE = Number(process.env.MAX_ACTIVE_JOBS || 10);
const JOB_TIMEOUT_MS = 240000;        // 4 min por job (a partir do início do processamento)
const QUEUE_TIMEOUT_MS = 300000;      // 5 min esperando na fila => erro
const LOW_QUEUE_TIMEOUT_MS = 2 * 3600 * 1000; // lote noturno pode esperar a vez
const LOW_JOB_TIMEOUT_MS = 30 * 60000; // lote noturno: tem tempo de esperar a cota voltar
const STALE_EXTRA_MS = 180000;        // passou disto além do prazo => travado
const RESULT_TTL_MS = 30 * 60000;     // resultado disponível para consulta
let activeJobs = 0;

process.on("unhandledRejection", (reason) => {
  console.error("[unhandledRejection]", reason && reason.stack ? reason.stack : reason);
});
process.on("uncaughtException", (err) => {
  console.error("[uncaughtException]", err && err.stack ? err.stack : err);
});

setInterval(() => {
  const now = Date.now();
  for (const [cura, job] of jobs) {
    if (job.status === "done" || job.status === "error") {
      if (job.completedAt && now - job.completedAt > RESULT_TTL_MS) {
        jobs.delete(cura);
      }
    } else if (job.status === "processing") {
      if (!job.startedAt && now - job.createdAt > (job.low ? LOW_QUEUE_TIMEOUT_MS : QUEUE_TIMEOUT_MS)) {
        job.status = "error";
        job.error = "Servidor de IA muito ocupado. Tente novamente em alguns minutos.";
        job.completedAt = now;
        const i = waiting.findIndex((w) => w.cura === cura);
        if (i !== -1) waiting.splice(i, 1);
        const j = lowWaiting.findIndex((w) => w.cura === cura);
        if (j !== -1) lowWaiting.splice(j, 1);
        void notifyCallback(cura);
        console.log(`[${cura}] expired in queue`);
      } else if (job.startedAt && now - job.startedAt > (job.low ? LOW_JOB_TIMEOUT_MS : JOB_TIMEOUT_MS) + STALE_EXTRA_MS) {
        job.status = "error";
        job.error = "Tempo de processamento excedido";
        job.completedAt = now;
        void notifyCallback(cura);
        console.log(`[${cura}] marked stale processing job as error`);
      }
    }
  }
}, 30000);

// A instância gratuita do Render dorme após 15 min sem visitas, e a fila vive
// na memória: enquanto houver trabalho, o próprio serviço se mantém acordado.
const SELF_URL = process.env.RENDER_EXTERNAL_URL;
if (SELF_URL) {
  setInterval(() => {
    if (activeJobs === 0 && waiting.length === 0 && lowWaiting.length === 0) return;
    fetch(`${SELF_URL}/api/health`, { signal: AbortSignal.timeout(10000) }).catch(() => {});
  }, 5 * 60000);
}

// ─── JSON / Text Helpers ─────────────────────────────────────────────────────
function extractJson(raw) {
  let t = raw.replace(/<think>[\s\S]*?<\/think>/gi, "").trim();
  t = t.replace(/```(?:json)?\s*/gi, "").replace(/\s*```/gi, "").trim();

  try { return JSON.parse(t); } catch {}

  const repaired = t
    .replace(/,\s*([\]}])/g, "$1")
    .replace(/[\u201C\u201D\u2018\u2019]/g, '"');
  try { return JSON.parse(repaired); } catch {}

  for (const open of ["[", "{"]) {
    const close = open === "[" ? "]" : "}";
    const s = t.indexOf(open);
    const e = t.lastIndexOf(close);
    if (s !== -1 && e > s) {
      const chunk = t.substring(s, e + 1);
      try { return JSON.parse(chunk); } catch {}
      const r2 = chunk.replace(/,\s*([\]}])/g, "$1");
      try { return JSON.parse(r2); } catch {}
    }
  }

  return null;
}

function stripCodeFences(s) {
  if (typeof s !== "string") return s;
  let t = s.trim();
  t = t.replace(/^```(?:json|JSON)?\s*\n?/m, "");
  t = t.replace(/\n?```\s*$/m, "");
  return t.trim();
}

function cleanText(s) {
  if (typeof s !== "string") return s;
  let t = s.replace(/\r\n?/g, "\n");
  t = t.replace(/\\n/g, "\n");
  t = t.replace(/\\t/g, " ");
  t = t.replace(/∣/g, "|").replace(/∶/g, ":").replace(/∼/g, "~");
  let prev;
  do {
    prev = t;
    t = t.replace(/([^\s\n|])\n([^\s\n|])/g, "$1$2");
  } while (t !== prev);
  t = t.replace(/([^\n|])\n(?!\n)(?![|])/g, "$1 ");
  t = t.replace(/ {2,}/g, " ");
  t = t.replace(/\n{3,}/g, "\n\n");
  return t.trim();
}

function fixEncoding(s) {
  if (typeof s !== "string") return s;
  try {
    const latin1Bytes = new Uint8Array([...s].map(c => c.charCodeAt(0) & 0xFF));
    const decoded = new TextDecoder("utf-8", { fatal: false }).decode(latin1Bytes);
    if (!decoded.includes("\uFFFD") && decoded.length < s.length && decoded.length > 0) {
      return decoded;
    }
  } catch {}
  return s;
}

function normalizeOption(opt, idx) {
  if (!opt || typeof opt !== "object") return { letter: String.fromCharCode(65 + idx), text: String(opt) };
  if (typeof opt.letter === "string" && typeof opt.text === "string" && opt.text.length > 0) {
    let text = fixEncoding(opt.text);
    text = text.replace(/^["'\u201C\u201D]*[A-Ea-e]\)?["'\u201C\u201D]*\s*/g, "").trim();
    if (!text) text = fixEncoding(opt.text);
    return { letter: opt.letter.toUpperCase(), text };
  }
  if (opt.text === undefined || opt.text === null) {
    const chars = [];
    for (let i = 0; i <= 9; i++) {
      if (opt[i] !== undefined && opt[i] !== null) chars.push(String(opt[i]));
    }
    if (chars.length > 0) {
      let text = fixEncoding(chars.join(""));
      text = text.replace(/^["'\u201C\u201D]*[A-Ea-e]\)?["'\u201C\u201D]*\s*/g, "").trim();
      if (!text) text = fixEncoding(chars.join(""));
      return { letter: String.fromCharCode(65 + idx), text };
    }
  }
  if (typeof opt === "string") {
    let text = fixEncoding(opt);
    text = text.replace(/^["'\u201C\u201D]*[A-Ea-e]\)?["'\u201C\u201D]*\s*/g, "").trim();
    if (!text) text = fixEncoding(opt);
    return { letter: String.fromCharCode(65 + idx), text };
  }
  return { letter: String.fromCharCode(65 + idx), text: fixEncoding(JSON.stringify(opt)) };
}

function normalizeQuestions(qs) {
  return qs.map((q, qi) => ({
    ...q,
    statement: fixEncoding(cleanText(q.statement)),
    explanation: fixEncoding(cleanText(q.explanation)),
    correctAnswer: (q.correctAnswer || "A").toUpperCase().charAt(0),
    options: (q.options || []).slice(0, 5).map((o, oi) => normalizeOption(o, oi)),
  })).filter(q => q.options.length === 5);
}

function validateQuestions(qs) {
  if (!Array.isArray(qs)) return false;
  return qs.length > 0 && qs.every(q =>
    q && typeof q.statement === "string" && q.statement.length > 30 &&
    Array.isArray(q.options) && q.options.length === 5 &&
    q.options.every(o => typeof o === "object" && o !== null && typeof o.text === "string" && o.text.length > 0 && typeof o.letter === "string") &&
    typeof q.correctAnswer === "string" && /^[A-E]$/.test(q.correctAnswer) &&
    typeof q.explanation === "string" && q.explanation.length > 20
  );
}

// ─── Modelos usados (APENAS gratuitos) ───────────────────────────────────────
// Regra do projeto: NÃO usar modelos pagos. Somente modelos com preço US$ 0.
//
// OPENROUTER_MODELS: lista (separada por vírgula) de modelos do OpenRouter.
// Só use modelos terminados em ":free" — eles têm preço US$ 0 (gratuitos).
const OR_MODELS = modelList(process.env.OPENROUTER_MODELS, [
  "google/gemma-4-31b-it:free",
  "nvidia/nemotron-3-ultra-550b-a55b:free",
  "z-ai/glm-5.3:free",
  "google/gemma-4-26b-a4b-it:free",
  "nvidia/nemotron-3.5-lightning:free",
], (m) => m.endsWith(":free"));

// GROQ_MODEL: a Groq só é gratuita no plano Free (sem cartão). qwen3.8-27b é o
// sucessor direto do qwen3.6-27b (descontinuado em 14/09/2026).
const GROQ_MODEL = process.env.GROQ_MODEL || "qwen/qwen3.8-27b";

// GEMINI_MODEL: camada gratuita do Google AI Studio. O gemini-2.5-flash saiu do
// ar (404); se o escolhido sair também, os seguintes assumem.
const GEMINI_MODELS = modelList(process.env.GEMINI_MODEL, ["gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite"]);

// ─── Provider Callers ────────────────────────────────────────────────────────
// Erros carregam .status, .body e .retryAfterMs para a rotação decidir o cooldown.

const estTokens = (s) => Math.ceil(String(s || "").length / 3.5);
// Limite de tokens por minuto do plano gratuito da Groq (por chave). A Groq
// recusa (413/429) pedidos cujo prompt + max_tokens passem disso.
const GROQ_TPM = Number(process.env.GROQ_TPM || 8000);

async function fetchWithTimeout(url, init, timeoutMs, name) {
  try {
    return await fetch(url, { ...init, signal: AbortSignal.timeout(timeoutMs || 60000) });
  } catch (e) {
    const err = new Error(`${name} timeout/rede: ${e?.message || e}`);
    err.status = 0;
    throw err;
  }
}

async function callGroq(sysMsg, userPrompt, key, maxTokens, temperature, timeoutMs) {
  if (!key) throw new Error("no groq key");
  const promptTokens = estTokens(sysMsg) + estTokens(userPrompt);
  const budget = GROQ_TPM - promptTokens - 300;
  if (budget < 600) {
    const err = new Error("groq prompt grande demais para o plano gratuito");
    err.status = 413;
    throw err;
  }
  const r = await fetchWithTimeout("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${key}` },
    body: JSON.stringify({
      model: GROQ_MODEL,
      messages: [
        { role: "system", content: sysMsg },
        { role: "user", content: userPrompt },
      ],
      max_tokens: Math.min(maxTokens || 8192, budget),
      temperature: temperature ?? 0.85,
      reasoning_effort: "none",
      include_reasoning: false,
    }),
  }, timeoutMs, "groq");
  if (!r.ok) throw providerError("groq", r, await r.text().catch(() => ""));
  const d = await r.json();
  const raw = d.choices?.[0]?.message?.content;
  if (!raw) throw new Error("empty response from groq");
  return raw;
}

async function callGemini(sysMsg, userPrompt, model, maxTokens, temperature, timeoutMs) {
  if (!googleApiKey) throw new Error("GOOGLE_API_KEY not set");
  const r = await fetchWithTimeout(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": googleApiKey },
    body: JSON.stringify({
      contents: [{ role: "user", parts: [{ text: userPrompt }] }],
      systemInstruction: { parts: [{ text: sysMsg }] },
      generationConfig: { temperature: temperature ?? 0.85, maxOutputTokens: Math.max(8192, (maxTokens || 8192) * 2) }, // inclui o raciocínio do modelo
    }),
  }, timeoutMs, "gemini");
  if (!r.ok) throw providerError("gemini", r, await r.text().catch(() => ""));
  const d = await r.json();
  const raw = (d?.candidates?.[0]?.content?.parts || []).filter((p) => !p.thought).map((p) => p.text || "").join("");
  if (!raw) throw new Error("empty response from gemini");
  return raw;
}

async function callOpenRouter(sysMsg, userPrompt, key, model, maxTokens, temperature, timeoutMs) {
  if (!key) throw new Error("no openrouter key");
  const r = await fetchWithTimeout("https://openrouter.ai/api/v1/chat/completions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${key}`,
      "HTTP-Referer": "https://apexenem.com.br",
      "X-Title": "ApexAI",
    },
    body: JSON.stringify({
      model,
      messages: [
        { role: "system", content: sysMsg },
        { role: "user", content: userPrompt },
      ],
      max_tokens: maxTokens || 8192,
      temperature: temperature ?? 0.85,
    }),
  }, timeoutMs, "openrouter");
  if (!r.ok) throw providerError("openrouter", r, await r.text().catch(() => ""));
  const d = await r.json();
  const raw = d.choices?.[0]?.message?.content;
  if (!raw) throw new Error("empty response from openrouter");
  return raw;
}

/**
 * Candidatos em ordem de preferência: Groq (mais rápida), Gemini, OpenRouter.
 * Chaves da Groq e do OpenRouter em rodízio; quem está em cooldown é pulado.
 */
function candidates() {
  return [
    ...rotated(groqKeys, "groq").map(({ key, n }) => ({ provider: "groq", keyId: `groq:${n}`, key, model: GROQ_MODEL, name: `groq-${n}` })),
    ...(googleApiKey ? GEMINI_MODELS.map((model) => ({ provider: "gemini", keyId: "gemini", model, name: model })) : []),
    ...rotated(openRouterKeys, "openrouter").flatMap(({ key, n }) =>
      OR_MODELS.map((model) => ({ provider: "openrouter", keyId: `or:${n}`, key, model, name: `or-${n}-${model}` }))),
  ];
}

function callProvider(a, sysMsg, prompt, mt, temp) {
  if (a.provider === "groq") return callGroq(sysMsg, prompt, a.key, mt, temp, 45000);
  if (a.provider === "gemini") return callGemini(sysMsg, prompt, a.model, mt, temp, 60000);
  return callOpenRouter(sysMsg, prompt, a.key, a.model, mt, temp, 60000);
}

// ─── Verificação de repertórios (2ª passada) ─────────────────────────────────
// Revisa títulos, anos e plataformas das obras para reduzir erro de nome. Se
// falhar, devolve o texto original (a geração continua válida).
async function verifyRepertoires(originalText, sourceName) {
  const sysMsg =
    "Você é um revisor rigoroso de repertórios culturais para o ENEM. Só confia em obras MUITO CONHECIDAS e verificáveis. " +
    "Você corrige títulos oficiais e anos. Retorne APENAS JSON puro, sem markdown.";
  const userPrompt = `Revise o JSON de repertórios abaixo e CORRIJA erros factuais.

Regras da revisão:
1. Corrija o campo "title" para o TÍTULO OFICIAL exato da obra (em português do Brasil, tradução consagrada quando houver). Se o título estiver errado, incompleto ou inventado, corrija.
2. Se a obra NÃO for MUITO conhecida (de nicho, obscura, "de premiação" que o aluno não reconhece), SUBSTITUA por outra obra MUITO conhecida (cultura pop, best-seller, clássico popular, filme/série de grande audiência) cujo FOCO seja o mesmo tema.
3. Se a obra apenas tangencia o tema (não é o foco dela), substitua por uma mais direta.
4. Confira e corrija "year" (ano) e "creator". Garanta que "type" seja um de: "filme", "serie", "livro", "dado", "lei", "filosofia".
5. NÃO escreva URLs nem nomes de plataformas de streaming. Remova qualquer campo "platforms" ou "watch" que existir.
6. Preserve os campos "synopsis", "rating" e a estrutura/categorias. Mantenha o tema.
7. Responda EXATAMENTE no mesmo formato JSON ({"categories":[{"name":"...","items":[...]}]}).

JSON para revisar:
${originalText}

Responda apenas o JSON corrigido.`;

  const { value, via } = await rotation.run({
    candidates,
    deadline: Date.now() + 30000,
    onError: (a, err) => console.log(`[verify] ${a.name} falhou: ${String(err?.message || err).slice(0, 200)}`),
    call: async (a) => {
      const parsed = extractJson(await callProvider(a, sysMsg, userPrompt, 4096, 0.2));
      if (!Array.isArray(parsed?.categories) || parsed.categories.length === 0) throw new Error("revisão sem categorias");
      return JSON.stringify(parsed);
    },
  });
  if (value) {
    console.log(`[verify] ${sourceName}: revisão aplicada via ${via}`);
    return value;
  }
  console.log(`[verify] ${sourceName}: sem revisão, usando original`);
  return originalText;
}

// ─── Job Processor ───────────────────────────────────────────────────────────
// Uma IA por vez (sem disparar 5 provedores em paralelo, o que queimava a cota
// gratuita 5× mais rápido). Se tudo estiver em cooldown, espera a primeira vaga
// liberar, até o prazo do job (rotation.js).
async function processJob(cura, opts) {
  const job = jobs.get(cura);
  if (!job) return;
  job.startedAt = job.startedAt || Date.now();
  const deadline = job.startedAt + (job.low ? LOW_JOB_TIMEOUT_MS : JOB_TIMEOUT_MS);

  const { prompt, type, systemPrompt, maxTokens, temperature } = opts;
  const isQuestions = type === "questions";
  const mt = maxTokens || 8192;
  const temp = temperature ?? 0.85;

  const defaultSysMsg = isQuestions
    ? "Voce e um professor especialista em elaboracao de itens para o ENEM. Retorne APENAS o JSON valido. REGRA CRITICA: NUNCA coloque quebras de linha entre caracteres. O texto deve ser continuo e fluido como paragrafos normais. Nunca escreva letra por linha. Tabelas devem usar formato markdown com | e ---. Use espacos normais entre palavras. NUNCA inclua referencias a provas do ENEM como Questao XX - ENEM XXXX. As questoes sao INEDITAS. NUNCA repita a letra da alternativa no campo text. Seus textos serao lidos por estudantes, entao devem estar perfeitamente formatados."
    : "Voce e um professor brasileiro especialista. Responda em portugues do Brasil. NAO inclua explicacoes extras apos o JSON.";
  const sysMsg = systemPrompt || defaultSysMsg;

  async function tryOne(a) {
    const raw = await callProvider(a, sysMsg, prompt, mt, temp);
    if (!raw || (typeof raw === "string" && raw.length === 0)) throw new Error(`${a.name} returned empty`);
    if (isQuestions) {
      const parsed = extractJson(raw);
      if (!Array.isArray(parsed)) throw new Error(`${a.name} returned non-array`);
      const normalized = normalizeQuestions(parsed);
      if (!validateQuestions(normalized)) throw new Error(`${a.name} failed validation`);
      return normalized;
    }
    const text = stripCodeFences(typeof raw === "string" ? raw : JSON.stringify(raw));
    if (!text) throw new Error(`${a.name} returned empty text`);
    return text;
  }

  const { value, via, error, tries } = await rotation.run({
    candidates,
    deadline,
    call: (a) => { job.attempts++; return tryOne(a); },
    onError: (a, err) => console.log(`[${cura}] ${a.name} falhou: ${String(err?.message || err).slice(0, 300)}`),
  });

  if (value !== undefined) {
    job.result = type === "repertoires" ? await verifyRepertoires(value, via) : value;
    job.status = "done";
    console.log(`[${cura}] OK via ${via} (tentativa ${tries}, ${Math.round((Date.now() - job.startedAt) / 1000)}s)`);
  } else {
    job.error = `Todos os modelos falharam (${tries} tentativas). Último erro: ${error}`;
    job.status = "error";
    console.log(`[${cura}] FAILED após ${tries} tentativas: ${error}`);
  }
  job.completedAt = Date.now();
}

// Jobs de prioridade baixa (geração noturna do banco de questões, repertórios
// em segundo plano) só usam vaga quando não há aluno esperando, e no máximo
// LOW_MAX_ACTIVE ao mesmo tempo.
const lowWaiting = [];
const LOW_MAX_ACTIVE = Number(process.env.LOW_MAX_ACTIVE_JOBS || 2);
let lowActive = 0;

/** Avisa o backend quando um job com callback termina (ok ou erro). */
async function notifyCallback(cura) {
  const job = jobs.get(cura);
  if (!job || !job.callbackUrl || job.callbackSent) return;
  if (job.status !== "done" && job.status !== "error") return;
  job.callbackSent = true;
  for (let i = 0; i < 5; i++) {
    try {
      const r = await fetchWithTimeout(job.callbackUrl, {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-internal-key": INTERNAL_API_KEY || "" },
        body: JSON.stringify({ cura, status: job.status, result: job.result, error: job.error, attempts: job.attempts }),
      }, 15000, "callback");
      if (r.ok) return;
      console.log(`[${cura}] callback HTTP ${r.status}`);
    } catch (err) {
      console.log(`[${cura}] callback falhou: ${err?.message}`);
    }
    await new Promise((res) => setTimeout(res, 5000 * 2 ** i));
  }
}

/** Puxa jobs da fila enquanto houver vaga (alunos primeiro). */
function pump() {
  while (activeJobs < MAX_ACTIVE && (waiting.length > 0 || (lowWaiting.length > 0 && lowActive < LOW_MAX_ACTIVE))) {
    const low = waiting.length === 0;
    const { cura, opts } = low ? lowWaiting.shift() : waiting.shift();
    const job = jobs.get(cura);
    if (!job || job.status !== "processing") continue;
    activeJobs++;
    if (low) lowActive++;
    processJob(cura, opts)
      .catch((err) => {
        console.error(`[${cura}] processJob error:`, err?.message);
        const j = jobs.get(cura);
        if (j) {
          j.status = "error";
          j.error = err?.message || "erro interno";
          j.completedAt = Date.now();
        }
      })
      .finally(() => {
        activeJobs = Math.max(0, activeJobs - 1);
        if (low) lowActive = Math.max(0, lowActive - 1);
        void notifyCallback(cura);
        pump();
      });
  }
}


// ─── Routes ──────────────────────────────────────────────────────────────────

// Health check
app.get("/api/health", (req, res) => {
  const counts = { processing: 0, done: 0, error: 0 };
  for (const job of jobs.values()) {
    if (counts[job.status] !== undefined) counts[job.status]++;
  }
  res.json({
    ok: true,
    keys: { groq: groqKeys.length, gemini: !!googleApiKey, openrouter: openRouterKeys.length },
    jobs: counts,
    activeJobs,
    waiting: waiting.length,
    maxActive: MAX_ACTIVE,
    cooling: rotation.coolingCount(),
  });
});

// Submit a job (async)
app.post("/api/process", requireInternalKey, (req, res) => {
  const { cura, prompt, type, systemPrompt, maxTokens, temperature, callbackUrl, priority } = req.body;
  if (!cura || !prompt) {
    return res.status(400).json({ error: "cura and prompt required" });
  }

  if (jobs.has(cura)) return res.json({ ok: true, cura, duplicate: true });
  const isLow = priority === "low";
  if (jobs.size >= MAX_JOBS || (isLow ? lowWaiting.length >= MAX_WAITING : waiting.length >= MAX_WAITING)) {
    return res.status(429).json({ error: "Fila de IA cheia. Tente novamente em instantes." });
  }

  const jobType = type || "general";

  jobs.set(cura, {
    cura,
    status: "processing",
    prompt,
    type: jobType,
    systemPrompt: systemPrompt || null,
    maxTokens: maxTokens || 8192,
    temperature: temperature ?? 0.85,
    result: null,
    error: null,
    attempts: 0,
    createdAt: Date.now(),
    startedAt: null,
    completedAt: null,
    callbackUrl: typeof callbackUrl === "string" && callbackUrl.startsWith("https://") ? callbackUrl : null,
    callbackSent: false,
    low: isLow,
  });

  (isLow ? lowWaiting : waiting).push({ cura, opts: { prompt, type: jobType, systemPrompt, maxTokens, temperature } });
  pump();

  res.json({ ok: true, cura, queued: waiting.length });
});

// Poll job status
app.get("/api/status/:cura", requireInternalKey, (req, res) => {
  const job = jobs.get(req.params.cura);
  if (!job) {
    return res.status(404).json({ error: "CURA not found or expired" });
  }
  res.json({
    cura: job.cura,
    status: job.status,
    result: job.result,
    error: job.error,
    attempts: job.attempts,
    queuePosition: job.startedAt ? 0 : waiting.findIndex((w) => w.cura === job.cura) + 1,
    createdAt: job.createdAt,
    completedAt: job.completedAt,
    expiresAt: job.completedAt ? job.completedAt + RESULT_TTL_MS : null,
  });
});

// All jobs (for dashboard)
app.get("/api/all", requireInternalKey, (req, res) => {
  const all = [];
  for (const [cura, job] of jobs) {
    all.push({
      cura,
      status: job.status,
      type: job.type,
      attempts: job.attempts,
      createdAt: job.createdAt,
      completedAt: job.completedAt,
      expiresAt: job.completedAt ? job.completedAt + RESULT_TTL_MS : null,
      error: job.error,
      hasResult: !!job.result,
      questionCount: Array.isArray(job.result) ? job.result.length : 0,
    });
  }
  all.sort((a, b) => b.createdAt - a.createdAt);
  res.json(all);
});

// Dashboard (restrito — não expor publicamente)
app.get("/", requireInternalKey, (req, res) => {
  res.send(dashboardHtml);
});

const dashboardHtml = `<!DOCTYPE html>
<html lang="pt-BR">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>ApexAI Dashboard</title>
<style>
*{margin:0;padding:0;box-sizing:border-box}
body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#0a0a0a;color:#e2e8f0;min-height:100vh}
.header{background:linear-gradient(135deg,#1e293b,#0f172a);border-bottom:1px solid #334155;padding:20px 32px;display:flex;align-items:center;gap:16px}
.header h1{font-size:24px;font-weight:800;background:linear-gradient(135deg,#3b82f6,#8b5cf6);-webkit-background-clip:text;-webkit-text-fill-color:transparent}
.header .badge{background:#1e40af;color:#93c5fd;padding:4px 12px;border-radius:9999px;font-size:11px;font-weight:700}
.stats{display:flex;gap:16px;padding:20px 32px;flex-wrap:wrap}
.stat{background:#1e293b;border:1px solid #334155;border-radius:12px;padding:16px 24px;min-width:140px}
.stat .label{font-size:11px;color:#64748b;text-transform:uppercase;font-weight:700;letter-spacing:1px}
.stat .value{font-size:28px;font-weight:800;margin-top:4px}
.stat .value.processing{color:#f59e0b}
.stat .value.done{color:#22c55e}
.stat .value.error{color:#ef4444}
.table-wrap{padding:0 32px 32px;overflow-x:auto}
table{width:100%;border-collapse:collapse;background:#1e293b;border-radius:12px;overflow:hidden;border:1px solid #334155}
th{background:#0f172a;padding:12px 16px;text-align:left;font-size:11px;text-transform:uppercase;color:#64748b;font-weight:700;letter-spacing:1px;border-bottom:1px solid #334155}
td{padding:12px 16px;border-bottom:1px solid #1e293b;font-size:13px;vertical-align:top}
tr:hover{background:#1a2744}
.badge{display:inline-block;padding:3px 10px;border-radius:9999px;font-size:11px;font-weight:700;text-transform:uppercase}
.badge.processing{background:#92400e;color:#fcd34d}
.badge.done{background:#14532d;color:#86efac}
.badge.error{background:#7f1d1d;color:#fca5a5}
.cura-id{font-family:monospace;font-size:12px;color:#94a3b8}
.time{font-size:12px;color:#64748b;font-family:monospace}
.type-badge{background:#1e3a5f;color:#93c5fd;padding:2px 8px;border-radius:9999px;font-size:10px;font-weight:600}
.result-btn{background:#1e40af;color:#93c5fd;border:none;padding:4px 12px;border-radius:6px;cursor:pointer;font-size:11px;font-weight:700}
.result-btn:hover{background:#1d4ed8}
.result-json{background:#0f172a;border:1px solid #334155;border-radius:8px;padding:12px;font-family:monospace;font-size:11px;white-space:pre-wrap;max-height:400px;overflow:auto;margin-top:8px;color:#94a3b8;display:none}
.empty{text-align:center;padding:48px;color:#475569;font-size:14px}
.countdown{color:#f59e0b;font-size:11px}
</style>
</head>
<body>
<div class="header">
<h1>ApexAI</h1>
<span class="badge">DASHBOARD v2</span>
</div>
<div class="stats" id="stats"></div>
<div class="table-wrap">
<table>
<thead>
<tr>
<th>CURA</th>
<th>Status</th>
<th>Tipo</th>
<th>Tentativas</th>
<th>Criado</th>
<th>Completado</th>
<th>Deleta em</th>
<th>Questoes</th>
<th>Detalhes</th>
</tr>
</thead>
<tbody id="tbody"></tbody>
</table>
<div class="empty" id="empty">Nenhuma requisicao ativa</div>
</div>
<script>
function fmt(ts){if(!ts)return '-';const d=new Date(ts);return d.toLocaleTimeString('pt-BR')}
function countdown(ms){if(!ms)return'-';const r=ms-Date.now();if(r<=0)return'Expirado';const m=Math.floor(r/60000);const s=Math.floor((r%60000)/1000);return m+'m '+s+'s'}
function trunc(c){return c.substring(0,8)+'...'}
let lastData=[];
async function refresh(){
try{
const r=await fetch('/api/all');const data=await r.json();lastData=data;
const processing=data.filter(j=>j.status==='processing').length;
const done=data.filter(j=>j.status==='done').length;
const error=data.filter(j=>j.status==='error').length;
document.getElementById('stats').innerHTML=
'<div class="stat"><div class="label">Total</div><div class="value">'+data.length+'</div></div>'+
'<div class="stat"><div class="label">Processando</div><div class="value processing">'+processing+'</div></div>'+
'<div class="stat"><div class="label">Concluido</div><div class="value done">'+done+'</div></div>'+
'<div class="stat"><div class="label">Erros</div><div class="value error">'+error+'</div></div>';
const tbody=document.getElementById('tbody');
const empty=document.getElementById('empty');
if(data.length===0){tbody.innerHTML='';empty.style.display='block';return}
empty.style.display='none';
tbody.innerHTML=data.map((j,i)=>{
const expMs=j.expiresAt||0;
return '<tr>'+
'<td><span class="cura-id">'+trunc(j.cura)+'</span></td>'+
'<td><span class="badge '+j.status+'">'+j.status+'</span></td>'+
'<td><span class="type-badge">'+(j.type||'-')+'</span></td>'+
'<td>'+j.attempts+'</td>'+
'<td class="time">'+fmt(j.createdAt)+'</td>'+
'<td class="time">'+fmt(j.completedAt)+'</td>'+
'<td class="countdown">'+countdown(expMs)+'</td>'+
'<td>'+(j.questionCount||0)+'</td>'+
'<td>'+(j.error?'<span style="color:#fca5a5;font-size:11px">'+j.error+'</span>':
(j.hasResult?'<button class="result-btn" onclick="toggle('+i+')">Ver JSON</button>':'-'))+
'<div class="result-json" id="json-'+i+'">'+(j.hasResult?JSON.stringify(lastData[i],null,2):'')+'</div></td>'+
'</tr>';
}).join('');
}catch(e){console.error(e)}
}
function toggle(i){const el=document.getElementById('json-'+i);el.style.display=el.style.display==='block'?'none':'block'}
refresh();setInterval(refresh,5000);
</script>
</body>
</html>`;

app.listen(PORT, () => {
  console.log("ApexAI v2 running on port " + PORT);
  console.log("Keys: Groq=" + groqKeys.length + " Gemini=" + (googleApiKey ? "yes" : "no") + " OR=" + openRouterKeys.length);
});
