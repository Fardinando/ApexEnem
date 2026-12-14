import express from "express";
import path from "path";
import crypto from "crypto";
import dotenv from "dotenv";
import { createClient } from "@supabase/supabase-js";
import rateLimit from "express-rate-limit";
import { PROMPTS, ModelConfig } from "./prompts.js";
import { AwsClient } from "aws4fetch";
import { jsonrepair } from "jsonrepair";
import { z, ZodTypeAny } from "zod";

declare global {
  namespace Express {
    interface Request {
      user?: any;
      userEmail?: string;
    }
  }
}

if (!process.env.VERCEL) dotenv.config();

const app = express();
app.set("trust proxy", 1);
const PORT = 3000;

const RENDER_INTERNAL_KEY = process.env.INTERNAL_API_KEY || "";
if (!RENDER_INTERNAL_KEY) {
  console.warn("WARNING: INTERNAL_API_KEY not set — chamadas ao serviço de IA no Render não serão autenticadas.");
}

function renderHeaders(extra: Record<string, string> = {}): Record<string, string> {
  const h: Record<string, string> = { "Content-Type": "application/json" };
  if (RENDER_INTERNAL_KEY) h["x-internal-key"] = RENDER_INTERNAL_KEY;
  return { ...h, ...extra };
}

// Bot mitigation (achado GoCache): limite global + limites por rota sensível.
// Consultas de status (polling a cada 2,5 s enquanto a IA trabalha) ficam fora
// do limite global: sozinhas já dariam 24 req/min e bloqueariam o próprio aluno
// (e alunos atrás do mesmo IP — escola, 4G com CGNAT).
const POLLING_PATH = /^\/api\/(ai-task|status|questions\/status|questions\/status-batch|repertoires\/status)(\/|$|\?)/;
const apiLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: 90,
  standardHeaders: true,
  legacyHeaders: false,
  skip: (req) => (req.method === "GET" && POLLING_PATH.test(req.originalUrl || req.url)) || (req.originalUrl || req.url).startsWith("/api/ai-callback"),
  message: { error: "Muitas requisições. Tente novamente em 1 minuto." }
});

// Endpoints sensíveis (signup, password reset, denuncia, parent): limite duro.
const sensitiveLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  max: 5,
  standardHeaders: true,
  legacyHeaders: false,
  message: { error: "Muitas tentativas. Aguarde 15 minutos e tente novamente." }
});

// ─── Rate limit "distribuído" (Upstash Redis REST opcional) ───────────────────
// Em serverless, o contador em memória é por instância. Se UPSTASH_REDIS_REST_URL
// e UPSTASH_REDIS_REST_TOKEN existirem, usamos um contador distribuído.
const UPSTASH_URL = process.env.UPSTASH_REDIS_REST_URL;
const UPSTASH_TOKEN = process.env.UPSTASH_REDIS_REST_TOKEN;
const memoryCounters = new Map<string, { count: number; resetAt: number }>();

async function hitUpstash(key: string, windowSec: number): Promise<number | null> {
  if (!UPSTASH_URL || !UPSTASH_TOKEN) return null;
  try {
    const r = await fetch(`${UPSTASH_URL}/pipeline`, {
      method: "POST",
      headers: { Authorization: `Bearer ${UPSTASH_TOKEN}`, "Content-Type": "application/json" },
      body: JSON.stringify([
        ["INCR", key],
        ["EXPIRE", key, String(windowSec), "NX"],
      ]),
      signal: AbortSignal.timeout(2000),
    });
    if (!r.ok) return null;
    const data = await r.json();
    const count = Number(data?.[0]?.result);
    return Number.isFinite(count) ? count : null;
  } catch {
    return null;
  }
}

function distributedRateLimit(opts: { name: string; max: number; windowSec: number }) {
  return async (req: any, res: any, next: any) => {
    const identity = req.user?.id || req.userEmail || req.ip || "anon";
    const bucket = Math.floor(Date.now() / (opts.windowSec * 1000));
    const key = `rl:${opts.name}:${identity}:${bucket}`;

    let count = await hitUpstash(key, opts.windowSec);
    if (count === null) {
      const now = Date.now();
      const entry = memoryCounters.get(key);
      if (!entry || entry.resetAt < now) {
        memoryCounters.set(key, { count: 1, resetAt: now + opts.windowSec * 1000 });
        count = 1;
      } else {
        entry.count++;
        count = entry.count;
      }
      if (memoryCounters.size > 10000) memoryCounters.clear();
    }

    if (count > opts.max) {
      return res.status(429).json({ error: "Muitas requisições. Aguarde um instante e tente novamente." });
    }
    next();
  };
}

// ─── Validação de schema (Zod) ────────────────────────────────────────────────
function validateBody(schema: ZodTypeAny) {
  return (req: any, res: any, next: any) => {
    const parsed = schema.safeParse(req.body || {});
    if (!parsed.success) {
      const first = parsed.error.issues[0];
      return res.status(400).json({ error: `Dados inválidos: ${first?.path?.join(".") || "corpo"} — ${first?.message || "inválido"}` });
    }
    req.body = parsed.data;
    next();
  };
}

// ─── Triagem de IA (modelo leve antes do modelo caro) ─────────────────────────
// Decide se uma requisição merece o modelo principal. Bloqueia pedidos vazios,
// abusivos ou triviais antes de gastar tokens com o modelo caro.
const TRIAGE_BLOCKLIST = /(ignore (all|previous)|ignore as instruções|desconsidere (as )?instru|system prompt|reveal your|mostre (o|seu) prompt|jailbreak|DAN mode)/i;
function aiTriage(prompt: string): { ok: boolean; reason?: string } {
  const text = (prompt || "").trim();
  if (text.length < 3) return { ok: false, reason: "conteúdo vazio" };
  if (text.length > 20000) return { ok: false, reason: "conteúdo grande demais" };
  if (TRIAGE_BLOCKLIST.test(text)) return { ok: false, reason: "conteúdo bloqueado" };
  const letters = text.replace(/[^a-zA-ZÀ-ÿ]/g, "").length;
  if (letters / Math.max(1, text.length) < 0.15 && text.length > 40) {
    return { ok: false, reason: "conteúdo sem texto válido" };
  }
  return { ok: true };
}

let supabase: any = null;
if (process.env.SUPABASE_URL && process.env.SUPABASE_ANON_KEY) {
  try {
    supabase = createClient(process.env.SUPABASE_URL, process.env.SUPABASE_ANON_KEY);
  } catch (error: any) {
    console.warn("Failed to initialize Supabase Client:", error.message);
  }
} else {
  console.warn("WARNING: SUPABASE_URL or SUPABASE_ANON_KEY are not defined in the environment.");
}

let supabaseAdmin: any = null;
if (process.env.SUPABASE_URL && process.env.SUPABASE_SERVICE_ROLE_KEY) {
  try {
    supabaseAdmin = createClient(process.env.SUPABASE_URL, process.env.SUPABASE_SERVICE_ROLE_KEY);
  } catch (error: any) {
    console.warn("Failed to initialize Supabase Admin Client:", error.message);
  }
}

const HMAC_SECRET = process.env.HMAC_SECRET;
if (!HMAC_SECRET) {
  console.warn("WARNING: HMAC_SECRET not set — email confirmation tokens will NOT be signed. Set HMAC_SECRET in env.");
}

function getBaseUrl(): string {
  const explicit = process.env.APP_URL || process.env.SITE_URL;
  if (explicit) return explicit.replace(/\/+$/, "");
  if (process.env.VERCEL_PROJECT_PRODUCTION_URL) return `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}`;
  if (process.env.VERCEL_URL) return `https://${process.env.VERCEL_URL}`;
  return `http://localhost:${PORT}`;
}

function signToken(email: string, code: string): string {
  if (!HMAC_SECRET) throw new Error("HMAC_SECRET não configurado");
  if (typeof email !== "string" || typeof code !== "string") throw new Error("Email e código devem ser strings");
  return crypto.createHmac("sha256", HMAC_SECRET).update(`${email.toLowerCase()}:${code}`).digest("hex");
}

function verifyToken(email: string, code: string, token: string): boolean {
  const expected = signToken(email, code);
  if (token.length !== expected.length) return false;
  return crypto.timingSafeEqual(Buffer.from(token), Buffer.from(expected));
}

app.use(express.json({ limit: "15mb" }));
app.use("/api/", apiLimiter);

app.use((req, res, next) => {
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader("X-Frame-Options", "DENY");
  res.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
  res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=(), usb=(), magnetometer=(), gyroscope=(), accelerometer=(), interest-cohort=()");
  res.setHeader("Cross-Origin-Opener-Policy", "same-origin");
  res.setHeader("Cross-Origin-Resource-Policy", "same-origin");
  res.setHeader("X-Permitted-Cross-Domain-Policies", "none");
  res.setHeader("Content-Security-Policy", [
    "default-src 'self'",
    "script-src 'self' 'unsafe-inline' https://pagead2.googlesyndication.com https://partner.googleadservices.com https://tpc.googlesyndication.com https://www.googletagservices.com https://adservice.google.com https://securepubads.g.doubleclick.net https://www.googletagmanager.com https://www.google-analytics.com https://js.hcaptcha.com https://*.hcaptcha.com",
    "style-src 'self' 'unsafe-inline'",
    "font-src 'self' data:",
    "frame-src https://*.hcaptcha.com https://googleads.g.doubleclick.net https://tpc.googlesyndication.com https://www.google.com https://br.wps.com",
    "connect-src 'self' https://*.r2.cloudflarestorage.com https://*.backblazeb2.com https://*.supabase.co https://openrouter.ai https://enem.dev https://api.enem.dev https://www.google-analytics.com https://region1.google-analytics.com https://pagead2.googlesyndication.com https://securepubads.g.doubleclick.net",
    "img-src 'self' data: https://storage.googleapis.com https://pagead2.googlesyndication.com https://*.gstatic.com https://*.googleusercontent.com https://www.google-analytics.com",
    "media-src 'self' blob:",
    "worker-src 'self' blob:",
    "object-src 'none'",
    "base-uri 'self'",
    "form-action 'self'",
    "frame-ancestors 'none'",
    "upgrade-insecure-requests",
  ].join("; "));
  res.setHeader("Strict-Transport-Security", "max-age=63072000; includeSubDomains; preload");
  next();
});

const DEFAULT_ALLOWED_ORIGINS = [
  "https://apexenem.com.br",
  "https://www.apexenem.com.br",
  "https://apexenem.vercel.app",
  "http://localhost:5173",
  "http://localhost:3000",
];
const ALLOWED_ORIGINS = process.env.ALLOWED_ORIGINS
  ? process.env.ALLOWED_ORIGINS.split(",").map(o => o.trim())
  : DEFAULT_ALLOWED_ORIGINS;
app.use((req, res, next) => {
  const origin = req.headers.origin;
  if (origin && ALLOWED_ORIGINS.includes(origin)) {
    res.header("Access-Control-Allow-Origin", origin);
  }
  res.header("Access-Control-Allow-Headers", "Origin, X-Requested-With, Content-Type, Accept, Authorization");
  res.header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
  res.header("Access-Control-Allow-Credentials", "true");
  if (req.method === "OPTIONS") {
    return res.sendStatus(200);
  }
  next();
});

const requireAuth = async (req: any, res: any, next: any) => {
  // Rotas abertas a visitantes. As de IA NÃO estão aqui: exigem login (gastam
  // cota dos provedores e custam moedas). Exceção: repertórios, página pública
  // com limite apertado por IP para visitante.
  const publicRoutes = [
    "/confirm-email", "/send-confirmation", "/credentials-status",
    "/supabase/keep-alive", "/auth-access", "/repertoires",
    "/enem-questions", "/stats", "/beta-request",
    "/contact", "/denuncia", "/password-reset-request",
    "/send-parental-notice", "/responsavel/dashboard", "/parent/signup",
    "/retention", "/ai-callback", "/question-bank/nightly",
  ];
  const checkPath = req.path.startsWith("/api/") ? req.path : `/api${req.path}`;
  const isPublic = publicRoutes.includes(req.path) || publicRoutes.includes(checkPath) || req.path.startsWith("/repertoires/status/") || checkPath.startsWith("/api/repertoires/status/");
  const authHeader = req.headers.authorization;

  if (isPublic) {
    // Login opcional: se veio token válido, anexa o usuário (cobrança de moedas).
    if (authHeader?.startsWith("Bearer ") && supabaseAdmin) {
      try {
        const { data: { user } } = await supabaseAdmin.auth.getUser(authHeader.replace("Bearer ", ""));
        if (user) { req.user = user; req.userEmail = user.email?.toLowerCase() || ""; }
      } catch { /* segue como visitante */ }
    }
    return next();
  }

  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    return res.status(401).json({ error: "Autenticação necessária. Envie um token Bearer." });
  }
  const token = authHeader.replace("Bearer ", "");
  if (!supabaseAdmin) {
    return res.status(500).json({ error: "Serviço de autenticação indisponível." });
  }
  try {
    const { data: { user }, error } = await supabaseAdmin.auth.getUser(token);
    if (error || !user) {
      return res.status(401).json({ error: "Token inválido ou expirado." });
    }
    req.user = user;
    req.userEmail = user.email?.toLowerCase() || "";
    next();
  } catch {
    return res.status(401).json({ error: "Erro ao verificar token." });
  }
};

app.use("/api/", requireAuth);

// IAs ainda sem custo em moedas: limite por usuário para proteger a cota gratuita.
app.use([
  "/api/lesson-v2", "/api/chapter-lesson", "/api/questoes-ai", "/api/pratica-questoes",
  "/api/simulado-explanation", "/api/generate-learning-exercises", "/api/openrouter-chat", "/api/classify-question",
], distributedRateLimit({ name: "ai-free", max: 60, windowSec: 3600 }));

function tryParse(text: string): any | null {
  try { return JSON.parse(text); } catch { return null; }
}

function repairJson(text: string): string {
  let t = text.replace(/```(?:json)?\s*/gi, '').replace(/\s*```/gi, '').trim();
  t = t.replace(/,(\s*[}\]])/g, '$1');
  t = t.replace(/,\s*$/, '');
  let depth = 0, inStr = false;
  for (const ch of ['[', '{']) {
    const start = t.indexOf(ch);
    if (start === -1) continue;
    depth = 0; inStr = false;
    let candidate = t.substring(start);
    for (let i = 0; i < candidate.length; i++) {
      const c = candidate[i];
      if (c === '"' && (i === 0 || candidate[i-1] !== '\\')) { inStr = !inStr; continue; }
      if (inStr) continue;
      if (c === '[' || c === '{') depth++;
      else if (c === ']' || c === '}') { depth--; if (depth === 0) return candidate.substring(0, i + 1); }
    }
    if (depth > 0) {
      for (let i = 0; i < depth; i++) candidate += (ch === '[' ? ']' : '}');
      return candidate;
    }
  }
  return text;
}

function extractJsonFromText(rawText: string): any {
  const cleaned = rawText.replace(/<think>[\s\S]*?<\/think>/gi, '').trim();
  const trimmed = cleaned || rawText.trim();

  const parsed = tryParse(trimmed) || tryParse(trimmed.replace(/```(?:json)?\s*/gi, '').replace(/\s*```/gi, '').trim());
  if (parsed) { console.error("extract: parsed OK, len=" + trimmed.length); return parsed; }

  const fixed = repairJson(trimmed);
  if (fixed !== trimmed) {
    const p = tryParse(fixed);
    if (p) { console.error("extract: parsed after repair, len=" + fixed.length); return p; }
  }

  const match = trimmed.match(/```(?:json)?\s*([\s\S]*?)\s*```/);
  if (match) {
    const extracted = match[1].trim();
    console.error("extract: regex content, len=" + extracted.length + " start=" + extracted[0] + " end=" + extracted[extracted.length-1]);
    const p = tryParse(extracted) || tryParse(repairJson(extracted));
    if (p) { console.error("extract: parsed regex"); return p; }
  }

  for (const ch of ['[', '{']) {
    const end = ch === '[' ? ']' : '}';
    const startIdx = trimmed.indexOf(ch);
    const endIdx = trimmed.lastIndexOf(end);
    if (startIdx !== -1 && endIdx !== -1 && endIdx > startIdx) {
      const extracted = trimmed.substring(startIdx, endIdx + 1);
      console.error(`extract: bracket ${ch}, len=${extracted.length}`);
      let p = tryParse(extracted) || tryParse(repairJson(extracted));
      if (!p && typeof jsonrepair === 'function') {
        try { p = tryParse(jsonrepair(extracted)); if (p) console.error("extract: jsonrepair on bracket worked"); } catch {}
      }
      if (p) return p;
    }
    if (startIdx !== -1) {
      const sub = trimmed.substring(startIdx);
      let p = tryParse(repairJson(sub));
      if (!p && typeof jsonrepair === 'function') {
        try { p = tryParse(jsonrepair(sub)); if (p) console.error("extract: jsonrepair on substring worked"); } catch {}
      }
      if (p) { console.error(`extract: repaired from ${ch}`); return p; }
    }
  }

  try {
    const repaired = jsonrepair(trimmed);
    console.error("extract: jsonrepair full text, len=" + repaired.length);
    const p = tryParse(repaired);
    if (p && Array.isArray(p)) { console.error("extract: jsonrepair full text returned array"); return p; }
    console.error("extract: jsonrepair full text did not return array, type=" + typeof p);
  } catch (e: any) {
    console.error("extract: jsonrepair full text failed:", e?.message?.slice(0, 100));
  }

  console.error("extract: ALL FAILED. Content preview:", trimmed.slice(0, 500));
  throw new Error("Could not parse JSON from LLM response");
}

const googleApiKey = process.env.GOOGLE_API_KEY;

function cleanText(s: string): string {
  if (typeof s !== "string") return s;
  let t = s.replace(/\r\n?/g, "\n");
  t = t.replace(/\\n/g, "\n");
  t = t.replace(/\\t/g, " ");
  t = t.replace(/\u2223/g, "|").replace(/\u2236/g, ":").replace(/\u223C/g, "~");
  let prev: string;
  do {
    prev = t;
    t = t.replace(/([^\s\n|])\n([^\s\n|])/g, "$1$2");
  } while (t !== prev);
  t = t.replace(/([^\n|])\n(?!\n)(?![|])/g, "$1 ");
  t = t.replace(/ {2,}/g, " ");
  t = t.replace(/\n{3,}/g, "\n\n");
  return t.trim();
}

function fixEncoding(s: string): string {
  if (typeof s !== "string") return s;
  try {
    const latin1Bytes = new Uint8Array([...s].map(c => c.charCodeAt(0) & 0xFF));
    const decoded = new TextDecoder("utf-8", { fatal: false }).decode(latin1Bytes);
    if (!decoded.includes("\uFFFD") && decoded.length < s.length && decoded.length > 0) return decoded;
  } catch {}
  return s;
}

function sanitizeQuestionText(s: string): string {
  return fixEncoding(cleanText(s));
}

function sanitizeQuestions(questions: any[]): any[] {
  if (!Array.isArray(questions)) return questions;
  return questions.map(q => ({
    ...q,
    statement: q.statement ? sanitizeQuestionText(q.statement) : q.statement,
    explanation: q.explanation ? sanitizeQuestionText(q.explanation) : q.explanation,
    correctAnswer: typeof q.correctAnswer === "string" ? q.correctAnswer.toUpperCase().charAt(0) : q.correctAnswer,
    options: Array.isArray(q.options)
      ? q.options.slice(0, 5).map((o: any, i: number) => {
          if (!o || typeof o !== "object") return { letter: String.fromCharCode(65 + i), text: String(o || "") };
          const letter = typeof o.letter === "string" ? o.letter.toUpperCase() : String.fromCharCode(65 + i);
          let text = typeof o.text === "string" ? o.text : "";
          text = fixEncoding(text);
          text = text.replace(/^["\u0027\u201C\u201D]*[A-Ea-e]\)?["\u0027\u201C\u201D]*\s*/g, "").trim();
          if (!text && typeof o === "object") {
            const chars: string[] = [];
            for (let j = 0; j <= 9; j++) {
              if (o[j] !== undefined && o[j] !== null) chars.push(String(o[j]));
            }
            if (chars.length > 0) text = fixEncoding(chars.join(""));
          }
          if (!text) text = JSON.stringify(o);
          return { letter, text };
        })
      : q.options,
  }));
}

async function callAI(opts: { systemPrompt?: string; userPrompt: string; maxTokens?: number; temperature?: number; timeout?: number; type?: string; charge?: { userId: string; feature: AiFeature }; saveAs?: { kind: "repertoire"; payload: Record<string, any> } }): Promise<string> {
  const renderUrl = process.env.RENDER_PROCESS_URL;
  if (!renderUrl) throw new Error("RENDER_PROCESS_URL not set");
  const base = renderUrl.replace(/\/+$/, "");
  const jobType = opts.type || "general";
  const cura = crypto.randomUUID();

  const triage = aiTriage(opts.userPrompt);
  if (!triage.ok) throw new Error(`TRIAGEM:${triage.reason}`);

  // Reserva as moedas ANTES de mandar para a IA (lança InsufficientCoins).
  if (opts.charge) await reserveCoins(opts.charge.userId, opts.charge.feature, [cura]);

  // Resultado que deve ficar guardado (ex.: repertório de tema novo): o serviço
  // de IA avisa o backend por callback, mesmo que o aluno feche a página.
  if (opts.saveAs && supabaseAdmin) {
    await supabaseAdmin.from("ai_batch_jobs").insert({ cura, kind: opts.saveAs.kind, payload: opts.saveAs.payload });
  }

  try {
    const r = await fetch(`${base}/api/process`, {
      method: "POST",
      headers: renderHeaders(),
      body: JSON.stringify({
        cura,
        prompt: opts.userPrompt,
        type: jobType,
        systemPrompt: opts.systemPrompt || null,
        maxTokens: opts.maxTokens || 8192,
        temperature: opts.temperature ?? 0.85,
        ...(opts.saveAs ? { callbackUrl: `${PUBLIC_BASE_URL}/api/ai-callback` } : {}),
      }),
      signal: AbortSignal.timeout(8000),
    });
    if (!r.ok) {
      // Antes isso virava "PENDING" mesmo com o job recusado: o aluno esperava
      // 150 s por uma tarefa que nunca existiu. Agora o erro sobe na hora.
      console.error("[callAI] Render /api/process returned", r.status);
      throw new Error(r.status === 429 ? "AIBUSY" : "AIDOWN");
    }
  } catch (err: any) {
    if (opts.charge) await cancelCharge(cura);
    if (err?.message === "AIBUSY") throw new Error("Servidor de IA lotado no momento. Tente de novo em 1 minuto.");
    console.error("[callAI] failed to reach Render:", err?.message);
    throw new Error("Serviço de IA indisponível. Tente novamente.");
  }

  throw new Error(`PENDING:${cura}`);
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

async function callAISync(opts: { systemPrompt?: string; userPrompt: string; maxTokens?: number; temperature?: number; timeout?: number; type?: string; waitMs?: number }): Promise<string> {
  const renderUrl = process.env.RENDER_PROCESS_URL;
  if (!renderUrl) throw new Error("RENDER_PROCESS_URL not set");
  const base = renderUrl.replace(/\/+$/, "");
  const jobType = opts.type || "general";
  const cura = crypto.randomUUID();

  const triage = aiTriage(opts.userPrompt);
  if (!triage.ok) throw new Error(`TRIAGEM:${triage.reason}`);

  const r = await fetch(`${base}/api/process`, {
    method: "POST",
    headers: renderHeaders(),
    body: JSON.stringify({
      cura,
      prompt: opts.userPrompt,
      type: jobType,
      systemPrompt: opts.systemPrompt || null,
      maxTokens: opts.maxTokens || 8192,
      temperature: opts.temperature ?? 0.85,
    }),
    signal: AbortSignal.timeout(5000),
  });
  if (!r.ok) throw new Error("Serviço de IA indisponível.");

  const deadline = Date.now() + (opts.waitMs || 60000);
  while (Date.now() < deadline) {
    await sleep(2500);
    try {
      const s = await fetch(`${base}/api/status/${cura}`, { headers: renderHeaders(), signal: AbortSignal.timeout(4000) });
      if (!s.ok) continue;
      const data = await s.json();
      if (data?.status === "done" && typeof data?.result === "string" && data.result.length > 0) {
        return data.result;
      }
      if (data?.status === "error") {
        throw new Error("IA não conseguiu processar a solicitação.");
      }
    } catch (err: any) {
      if (err?.message?.startsWith("IA não")) throw err;
    }
  }
  throw new Error("Tempo esgotado ao processar na IA.");
}

const FREE_MODELS = [
  "openrouter/free"
];

let cachedModels: any[] | null = null;
let modelsCacheTime = 0;
const MODELS_CACHE_TTL = 300_000;

async function assertModelIsFree(modelName: string): Promise<void> {
  if (Date.now() - modelsCacheTime > MODELS_CACHE_TTL) {
    try {
      const resp = await fetch("https://openrouter.ai/api/v1/models", { signal: AbortSignal.timeout(5000) });
      if (resp.ok) {
        const data = await resp.json();
        cachedModels = data.data || data;
        modelsCacheTime = Date.now();
      }
    } catch {}
  }
  if (!cachedModels) return;
  const model = cachedModels.find((m: any) => m.id === modelName);
  if (!model) return;
  const promptPrice = parseFloat(model.pricing?.prompt);
  const completionPrice = parseFloat(model.pricing?.completion);
  if (promptPrice > 0 || completionPrice > 0) {
    throw new Error(`Modelo pago bloqueado: ${modelName} (R$ ${promptPrice}/R$ ${completionPrice} por token). Use apenas modelos gratuitos.`);
  }
}



app.post("/api/beta-request",
  distributedRateLimit({ name: "beta-request", max: 3, windowSec: 3600 }),
  validateBody(z.object({
    name: z.string().trim().min(1).max(200),
    email: z.string().email(),
    reason: z.string().max(2000).optional(),
  })),
  async (req, res) => {
  const { name, email, reason } = req.body;
  if (!name || !email) {
    return res.status(400).json({ error: "Nome e e-mail são obrigatórios." });
  }
  console.log(`[beta-request] NEW: name="${name}" email="${email}" reason="${reason || ''}"`);
  try {
    if (supabaseAdmin) {
      const { error } = await supabaseAdmin.from('beta_requests').insert({
        name,
        email: email.toLowerCase().trim(),
        reason: reason || '',
        created_at: new Date().toISOString(),
      });
      if (error) console.error('[beta-request] insert failed:', error.message);
    }
  } catch (e: any) {
    console.error('[beta-request] error:', e?.message);
  }
  return res.json({ ok: true });
});

// ─── Contato (formulário público) ─────────────────────────────────────────────
  const CONTACT_EMAIL = process.env.CONTACT_EMAIL || "apexenem@gmail.com";

app.post(
  "/api/contact",
  distributedRateLimit({ name: "contact", max: 5, windowSec: 3600 }),
  validateBody(z.object({
    name: z.string().trim().min(1).max(200),
    email: z.string().email(),
    subject: z.string().trim().max(200).optional(),
    message: z.string().trim().min(10).max(5000),
  })),
  async (req, res) => {
    const { name, email, subject, message } = req.body;
    const safeName = escapeHtml(name);
    const safeEmail = escapeHtml(email);
    const safeSubject = escapeHtml(subject || "Nova mensagem de contato");
    const safeMessage = escapeHtml(message).replace(/\n/g, "<br>");

    try {
      if (supabaseAdmin) {
        const { error } = await supabaseAdmin.from("contact_messages").insert({
          name,
          email: email.toLowerCase().trim(),
          subject: subject || "",
          message,
          created_at: new Date().toISOString(),
        });
        if (error) console.error("[contact] insert failed:", error.message);
      }
    } catch (e: any) {
      console.error("[contact] error:", e?.message);
    }

    const html = `
      <div style="font-family:sans-serif;max-width:520px;margin:0 auto;padding:32px;background:#f0eeff;border-radius:16px">
        <h1 style="color:#1b1574;font-size:20px;margin:0 0 12px">Nova mensagem de contato — ApexEnem</h1>
        <p style="color:#444;font-size:14px;line-height:1.6"><strong>Nome:</strong> ${safeName}</p>
        <p style="color:#444;font-size:14px;line-height:1.6"><strong>E-mail:</strong> ${safeEmail}</p>
        <p style="color:#444;font-size:14px;line-height:1.6"><strong>Assunto:</strong> ${safeSubject}</p>
        <hr style="border:none;border-top:1px solid #ddd;margin:16px 0" />
        <p style="color:#333;font-size:14px;line-height:1.7">${safeMessage}</p>
      </div>`;

    const sent = await sendEmail(CONTACT_EMAIL, `[Contato] ${subject || "Nova mensagem"}`, html);
    console.log(`[contact] from="${email}" subject="${subject || ""}" sent=${sent}`);

    return res.json({ ok: true, delivered: sent });
  }
);

const SERVER_ALLOWED_EMAILS = (process.env.ALLOWED_EMAILS || "")
  .split(",")
  .map((e) => e.trim().toLowerCase())
  .filter(Boolean);

// POST (e-mail no corpo, fora de logs de URL) e com limite por IP contra varredura da lista.
app.post("/api/auth-access", distributedRateLimit({ name: "auth-access", max: 20, windowSec: 3600 }), (req, res) => {
  const email = String(req.body?.email || "").toLowerCase().trim();
  const restricted = SERVER_ALLOWED_EMAILS.length > 0;
  const allowed = !restricted || SERVER_ALLOWED_EMAILS.includes(email);
  res.json({ restricted, allowed });
});

// ─── F1. Pesquisa de Repertórios ──────────────────────────────────────────────
//
// Sobre os links: a IA erra ao "chutar" a plataforma de streaming (a obra pode
// não estar lá → busca vazia). Por isso NÃO pedimos plataforma nenhuma à IA.
// Montamos os links no servidor por TIPO de obra:
//   - filme/série → JustWatch (agregador "onde assistir", dados do BR) + YouTube
//   - livro       → Google Books + Wikipédia
// Assim o link nunca cai em busca vazia: o JustWatch sempre mostra a obra e em
// quais serviços ela está (ou avisa honestamente que não está disponível).
// Links da pesquisa de repertórios. Para obras com venda direta (livros), damos
// prioridade a Amazon.br com tag de afiliado (AMAZON_AFFILIATE_TAG). Em filmes
// e séries continuamos no JustWatch (agregador honesto de "onde assistir") +
// YouTube como fallback — não há programa de afiliado útil para streaming.
const AMAZON_TAG = process.env.AMAZON_AFFILIATE_TAG || "";
function amazonSearchUrl(query: string): string {
  const base = `https://www.amazon.com.br/s?k=${encodeURIComponent(query)}`;
  return AMAZON_TAG ? `${base}&tag=${encodeURIComponent(AMAZON_TAG)}` : base;
}

function watchLinksFor(title: string, type: string): { platform: string; url: string }[] {
  const clean = title.trim();
  if (!clean) return [];
  const q = encodeURIComponent(clean);
  const t = (type || "").toLowerCase();
  if (t === "filme" || t === "série" || t === "serie" || t === "documentário" || t === "documentario" || t === "animação" || t === "animacao") {
    return [
      { platform: "Onde assistir", url: `https://www.justwatch.com/br/busca?q=${q}` },
      { platform: "Comprar/Alugar (Amazon)", url: amazonSearchUrl(`${clean} filme`) },
      { platform: "YouTube", url: `https://www.youtube.com/results?search_query=${q}` },
    ];
  }
  if (t === "livro" || t === "romance" || t === "poema" || t === "peça" || t === "peca" || t === "quadrinhos" || t === "mangá" || t === "manga") {
    return [
      { platform: "Comprar na Amazon", url: amazonSearchUrl(`${clean} livro`) },
      { platform: "Google Livros", url: `https://www.google.com/search?tbm=bks&q=${q}` },
      { platform: "Wikipédia", url: `https://pt.wikipedia.org/w/index.php?search=${q}` },
    ];
  }
  return [];
}

// Verificação factual de títulos via Wikipédia (PT), sem API key. Confirma que
// a obra existe e devolve o TÍTULO CANÔNICO real, corrigindo nomes errados.
const WIKI_TYPES = new Set(["filme", "serie", "série", "livro", "documentário", "documentario", "animação", "animacao"]);

function normalizeForMatch(s: string): string {
  return (s || "")
    .toLowerCase()
    .normalize("NFD").replace(/[\u0300-\u036f]/g, "")
    .replace(/\(.*?\)/g, " ")      // remove disambiguadores "(filme)", "(livro)"
    .replace(/[^a-z0-9\s]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function stripDisambiguator(title: string): string {
  return title.replace(/\s*\((?:filme|série|serie|livro|romance|obra|minissérie|minisserie|telenovela)[^)]*\)\s*$/i, "").trim();
}

async function wikiSearchTitle(title: string, extra: string): Promise<string | null> {
  const q = encodeURIComponent(`${title} ${extra}`.trim());
  const url = `https://pt.wikipedia.org/w/api.php?action=query&list=search&srsearch=${q}&format=json&srlimit=3&srnamespace=0`;
  try {
    const r = await fetch(url, {
      headers: { "User-Agent": "ApexEnem/1.0 (https://apexenem.com.br; educational repertory checker)" },
      signal: AbortSignal.timeout(6000),
    });
    if (!r.ok) return null;
    const data: any = await r.json();
    const results: any[] = data?.query?.search || [];
    const target = normalizeForMatch(title);
    if (!target) return null;
    for (const res of results) {
      const cand = normalizeForMatch(res?.title || "");
      // aceita quando o título canônico bate (ou contém) o título sugerido
      if (cand === target || cand.startsWith(target + " ") || target.startsWith(cand + " ")) {
        return stripDisambiguator(String(res.title));
      }
    }
    return null;
  } catch {
    return null;
  }
}

/** Confirma/corrige títulos de obras reais. Não é fatal: em falha, mantém o original. */
async function verifyItemTitles(categories: any[]): Promise<any[]> {
  const tasks: Promise<void>[] = [];
  for (const cat of categories) {
    for (const item of cat.items || []) {
      const type = String(item?.type || "").toLowerCase();
      if (!WIKI_TYPES.has(type)) continue;
      const title = String(item?.title || "").trim();
      if (!title) continue;
      const extra = [item?.creator, item?.year].filter(Boolean).join(" ");
      tasks.push(
        wikiSearchTitle(title, extra).then((canonical) => {
          if (canonical && normalizeForMatch(canonical) !== normalizeForMatch(title)) {
            item.title = canonical;
            item.titleVerified = true;
          } else if (canonical) {
            item.titleVerified = true;
          }
        })
      );
    }
  }
  await Promise.allSettled(tasks);
  return categories;
}

/** Normaliza a resposta da IA: títulos limpos + links de confiança montados no servidor. */
function normalizeRepertoires(parsed: any): { categories: any[] } {
  const categories = Array.isArray(parsed?.categories) ? parsed.categories : [];
  const out = categories
    .map((cat: any) => {
      const items = (Array.isArray(cat?.items) ? cat.items : [])
        .map((item: any) => {
          const title = String(item?.title || "").replace(/\s+/g, " ").trim();
          if (!title) return null;
          const type = String(item?.type || "").trim();
          const watch = watchLinksFor(title, type); // ignora qualquer URL vinda da IA
          const cleaned: any = {
            title,
            type: type || undefined,
            creator: item?.creator ? String(item.creator).trim() : undefined,
            studio: item?.studio ? String(item.studio).trim() : undefined,
            year: item?.year,
            synopsis: item?.synopsis ? String(item.synopsis).trim() : undefined,
            rating: item?.rating ? String(item.rating).trim() : undefined,
            titleVerified: !!item?.titleVerified,
          };
          if (watch.length > 0) cleaned.watch = watch;
          return cleaned;
        })
        .filter(Boolean);
      return { name: String(cat?.name || "").trim(), items };
    })
    .filter((cat: any) => cat.name && cat.items.length > 0);
  return { categories: out };
}

app.post(
  "/api/repertoires",
  distributedRateLimit({ name: "repertoires", max: 20, windowSec: 3600 }),
  // Visitante sem login: no máximo 3 pesquisas por hora por IP.
  (req: any, res: any, next: any) => (req.user ? next() : distributedRateLimit({ name: "repertoires-anon", max: 3, windowSec: 3600 })(req, res, next)),
  validateBody(z.object({ theme: z.string().trim().min(4).max(300) })),
  async (req, res) => {
    const { theme } = req.body;
    const systemPrompt =
      "Você é um professor de redação do ENEM com memória enciclopédica de cultura pop e obras conhecidas. " +
      "Você seleciona obras MUITO CONHECIDAS cujo assunto central é exatamente o tema pedido. Nunca inventa títulos. Retorne APENAS JSON puro, sem markdown.";
    const userPrompt = `Tema de redação ENEM: "${theme}".

Escolha repertórios socioculturais para enriquecer uma redação sobre esse tema.

PRIORIDADE MÁXIMA (as duas ao mesmo tempo):
A) OBRAS MUITO CONHECIDAS — coisas que um estudante brasileiro reconhece na hora: cultura pop, best-sellers, clássicos populares, filmes/séries de grande audiência. NÃO escolha obras por prêmios ou por serem "de nicho"/eruditas.
B) CUJO FOCO SEJA O TEMA — a obra precisa tratar CENTRALMENTE desse assunto (não apenas tangenciar). Se a obra só menciona o tema de passagem, não serve: troque por outra mais direta.

Retorne EXATAMENTE este JSON:
{
  "categories": [
    {
      "name": "FILMES",
      "items": [
        {
          "title": "Nome oficial da obra",
          "type": "filme",
          "creator": "Diretor (filme/série) / Autor (livro)",
          "studio": "Estúdio / Editora",
          "year": 2009,
          "synopsis": "Sinopse curta, mostrando POR QUE a obra tem a ver com o tema.",
          "rating": "Nota ou indicação curta de fama (ex.: 4,8/5 no Google)"
        }
      ]
    }
  ]
}

REGRAS CRÍTICAS:
1. "type" deve ser um destes: "filme", "serie", "livro", "dado", "lei", "filosofia".
2. NÃO escreva nenhuma URL e NÃO chute plataformas de streaming. (Deixe os links com o sistema.)
3. Escreva o TÍTULO OFICIAL exato, como é conhecido no Brasil (tradução consagrada quando for o caso). Confira título e ano antes de responder.
4. Inclua ao menos 3 categorias entre: FILMES, SÉRIES, LIVROS, DADOS/ESTATÍSTICAS, LEIS, FILOSOFIA/CIÊNCIA.
5. 2 a 3 itens por categoria, com sinopse curta em português do Brasil que deixe clara a ligação com o tema.
6. Para DADOS/LEIS/FILOSOFIA, use "type" correspondente, "creator" com a fonte e "year".
7. Revise cada item antes de responder: o título existe? o ano está certo? é uma obra MUITO conhecida? o tema é o FOCO dela? Se alguma resposta for "não", substitua por outra obra.
Apenas JSON puro.`;

    // 1) Tema já pesquisado: mostra do banco, sem IA (mesmo preço para quem está logado).
    try {
      const cached = await pickCachedRepertoire(theme);
      if (cached) {
        if ((req as any).user) {
          const { data: paid } = await supabaseAdmin.rpc("wallet_spend", { p_user: (req as any).user.id, p_cost: AI_COSTS.repertoires, p_reason: "Uso: repertoires" });
          if (paid === false) return insufficientResponse(res);
        }
        if (cached.shouldRefresh) await refreshRepertoire(theme, { systemPrompt, userPrompt }).catch(() => null);
        return res.json({ theme, categories: cached.categories, cached: true });
      }
    } catch (err: any) {
      console.error("[repertoires] cache falhou:", err?.message); // segue para a IA
    }

    // 2) Tema novo: a IA pesquisa e o resultado fica salvo para os próximos.
    try {
      const raw = await callAI({ systemPrompt, userPrompt, maxTokens: 4096, temperature: 0.5, timeout: 25000, type: "repertoires", charge: (req as any).user ? { userId: (req as any).user.id, feature: "repertoires" } : undefined, saveAs: { kind: "repertoire", payload: { theme, theme_key: repertoireThemeKey(theme) } } });
      const data = extractJsonFromText(raw);
      if (!data?.categories) {
        return res.status(503).json({ error: "Resposta da IA inválida. Tente novamente." });
      }
      if (Array.isArray(data.categories)) {
        await verifyItemTitles(data.categories);
      }
      return res.json({ theme, ...normalizeRepertoires(data) });
    } catch (err: any) {
      if (err?.message?.startsWith("PENDING:")) {
        return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Repertórios em processamento via IA..." });
      }
      if (err instanceof InsufficientCoins) return insufficientResponse(res);
      if (err?.message?.startsWith("TRIAGEM:")) {
        return res.status(400).json({ error: "Tema não aceito pela triagem de IA." });
      }
      console.error("[repertoires] failed:", err?.message);
      return res.status(503).json({ error: "Serviço de IA indisponível no momento. Tente novamente." });
    }
  }
);

// Status dos repertórios: quando o job termina, normalizamos (títulos + links
// de busca válidos) ANTES de devolver ao cliente.
app.get("/api/repertoires/status/:cura", async (req, res) => {
  const cura = req.params.cura;
  const s = await fetchRenderStatus(cura);
  if (!s.ok) return res.status(s.httpStatus).json({ error: "Serviço de IA indisponível." });
  const data = s.data;
  if (data?.status === "done" && typeof data.result === "string") {
    let parsed: any = null;
    try { parsed = extractJsonFromText(data.result); } catch { parsed = null; }
    if (parsed?.categories) {
      await verifyItemTitles(parsed.categories); // confirma/corrige título via Wikipédia
    }
    const normalized = normalizeRepertoires(parsed);
    await settleCharge(cura);
    return res.json({ status: "done", result: { categories: normalized.categories } });
  }
  if (data?.status === "error") await cancelCharge(cura);
  return res.json({ status: data?.status, error: data?.error });
});

// ─── IA Professora (Apex) — planos de aula ───────────────────────────────────
app.post(
  "/api/teacher-plan",
  distributedRateLimit({ name: "teacher-plan", max: 30, windowSec: 3600 }),
  validateBody(z.object({ subject: z.string().trim().min(2).max(120), topic: z.string().trim().min(2).max(200), level: z.string().max(60).optional() })),
  async (req, res) => {
    const { subject, topic, level } = req.body;
    const systemPrompt =
      "Você é um professor experiente que elabora planos de aula alinhados à BNCC e ao ENEM. Retorne APENAS JSON puro, sem markdown.";
    const userPrompt = `Crie um plano de aula de "${subject}" sobre "${topic}" (nível: ${level || "Ensino Médio"}).
Retorne EXATAMENTE:
{
  "title": "...",
  "objectives": ["..."],
  "materials": ["..."],
  "steps": [{ "title": "...", "duration": "10 min", "description": "..." }],
  "assessment": ["..."],
  "homework": ["..."]
}
Apenas JSON puro.`;

    try {
      const raw = await callAI({ systemPrompt, userPrompt, maxTokens: 3072, temperature: 0.7, timeout: 25000, charge: { userId: (req as any).user.id, feature: "teacherPlan" } });
      const data = extractJsonFromText(raw);
      if (!data?.steps) return res.status(503).json({ error: "Resposta da IA inválida." });
      return res.json(data);
    } catch (err: any) {
      if (err?.message?.startsWith("PENDING:")) {
        return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Plano de aula em processamento..." });
      }
      if (err instanceof InsufficientCoins) return insufficientResponse(res);
      if (err?.message?.startsWith("TRIAGEM:")) return res.status(400).json({ error: "Conteúdo não aceito pela triagem." });
      return res.status(503).json({ error: "Serviço de IA indisponível." });
    }
  }
);



app.post("/api/correct",
  distributedRateLimit({ name: "correct", max: 30, windowSec: 3600 }),
  validateBody(z.object({
    title: z.string().max(300).optional(),
    text: z.string().max(30000).optional(),
    imageBase64: z.string().max(15_000_000).optional(),
  })),
  async (req, res) => {
  const { title, text, imageBase64 } = req.body;

  if (!text && !imageBase64) {
    return res.status(400).json({ error: "É necessário digitar um texto ou enviar uma foto." });
  }

  const contentToEvaluate = text || "[O aluno enviou uma imagem contendo o manuscrito de redação para transcrição e correção direta.]";

  const prompt = `Você é corretor oficial do ENEM. Siga RIGOROSAMENTE a Cartilha do Participante ENEM 2025, publicada pelo INEP. Pontue EXATAMENTE no nível descrito; não suba nem desça por simpatia ou rigor pessoal.

Tema proposto: "${title || "Sem título"}"

Redação do estudante:
"""
${contentToEvaluate}
"""

ESCALA GERAL: cada competência recebe EXATAMENTE um destes seis valores: 0, 40, 80, 120, 160 ou 200. Nota final = soma das cinco competências (de 0 a 1000).

═══════════════════════════════════════════════════════════
DESCRITORES OFICIAIS DA CARTILHA ENEM 2025 (reproduzidos)
═══════════════════════════════════════════════════════════

► COMPETÊNCIA 1 — Demonstrar domínio da modalidade escrita formal da Língua Portuguesa.
 200 (nível 5): Demonstra EXCELENTE domínio da modalidade escrita formal e de escolha de registro. Desvios gramaticais ou de convenções da escrita só são aceitos como excepcionalidade e quando não caracterizam reincidência.
 160 (nível 4): BOM domínio, com POUCOS desvios gramaticais e de convenções da escrita.
 120 (nível 3): Domínio MEDIANO, com ALGUNS desvios gramaticais e de convenções.
 80 (nível 2): Domínio INSUFICIENTE, com MUITOS desvios.
 40 (nível 1): Domínio PRECÁRIO, de forma sistemática, com diversificados e frequentes desvios.
 0 (nível 0): Demonstra DESCONHECIMENTO da modalidade escrita formal.

► COMPETÊNCIA 2 — Compreender a proposta de redação e aplicar conceitos de várias áreas para desenvolver o tema, dentro dos limites estruturais do texto dissertativo-argumentativo em prosa.
 200: Desenvolve o tema por argumentação CONSISTENTE, com repertório sociocultural PRODUTIVO (legitimamente usado para enriquecer a argumentação), e apresenta EXCELENTE domínio do texto dissertativo-argumentativo.
 160: Argumentação consistente e BOM domínio do dissertativo-argumentativo, com proposição, argumentação e conclusão.
 120: Argumentação PREVISÍVEL, domínio MEDIANO, com proposição, argumentação e conclusão.
 80: Desenvolve o tema por CÓPIA dos textos motivadores OU domínio INSUFICIENTE do dissertativo-argumentativo (não atende à estrutura proposição-argumentação-conclusão).
 40: TANGENCIAMENTO do tema OU traços CONSTANTES de outros tipos textuais (narrativo, injuntivo, descritivo).
 0: FUGA ao tema OU não atendimento ao tipo textual dissertativo-argumentativo. Isso acarreta nota zero também em C3, C4 e C5 (regra oficial de nulidade em cascata).

► COMPETÊNCIA 3 — Selecionar, relacionar, organizar e interpretar informações, fatos, opiniões e argumentos em defesa de um ponto de vista.
 200: Apresenta informações, fatos e opiniões relacionados ao tema de forma CONSISTENTE e ORGANIZADA, configurando AUTORIA, em defesa de um ponto de vista.
 160: Apresenta de forma ORGANIZADA, com INDÍCIOS de autoria.
 120: Apresenta informações LIMITADAS aos argumentos dos textos motivadores, POUCO ORGANIZADAS.
 80: Apresenta informações DESORGANIZADAS ou CONTRADITÓRIAS, limitadas aos textos motivadores.
 40: Informações POUCO relacionadas ao tema ou INCOERENTES, sem defesa de ponto de vista.
 0: Informações NÃO relacionadas ao tema, sem defesa de ponto de vista.

► COMPETÊNCIA 4 — Demonstrar conhecimento dos mecanismos linguísticos necessários para a construção da argumentação (coesão).
 200: Articula BEM as partes do texto e apresenta repertório DIVERSIFICADO de recursos coesivos.
 160: Articula com POUCAS inadequações, repertório DIVERSIFICADO.
 120: Articula de forma MEDIANA, com inadequações, repertório POUCO DIVERSIFICADO.
 80: Articula de forma INSUFICIENTE, com MUITAS inadequações, repertório LIMITADO (ex: só "e", "mas", "porque", "então").
 40: Articula de forma PRECÁRIA.
 0: NÃO articula as informações.

► COMPETÊNCIA 5 — Elaborar proposta de intervenção para o problema abordado, respeitando os direitos humanos.
 CINCO ELEMENTOS da proposta (contados individualmente):
  1. AGENTE   — quem executa (ex: Ministério da Educação, escolas públicas, família)
  2. AÇÃO     — o que fazer (ex: criar programas de monitoria)
  3. MODO/MEIO — como (ex: por meio de parcerias com universidades)
  4. EFEITO/FINALIDADE — pra quê (ex: reduzir a evasão escolar)
  5. DETALHAMENTO — especifica/aprofunda um dos quatro elementos acima
 200: Proposta MUITO BEM elaborada, DETALHADA, relacionada ao tema e articulada à discussão. Apresenta OS CINCO elementos.
 160: Proposta BEM elaborada, articulada à discussão. Apresenta QUATRO elementos.
 120: Proposta MEDIANAMENTE elaborada. Apresenta TRÊS elementos.
 80: Proposta INSUFICIENTE ou não articulada à discussão. Apresenta DOIS elementos.
 40: Proposta VAGA, PRECÁRIA ou só ao assunto. Apresenta UM elemento.
 0: Não apresenta proposta OU proposta não relacionada ao tema/assunto OU proposta que DESRESPEITA os direitos humanos (nota zero obrigatória — regra oficial).

═══════════════════════════════════════════════════════════
REGRAS DE NOTA ZERO AUTOMÁTICA (nulidade)
═══════════════════════════════════════════════════════════
A redação recebe NOTA ZERO em todas as competências se:
• FUGA total ao tema
• NÃO ATENDIMENTO ao tipo textual dissertativo-argumentativo
• Texto com ATÉ 7 LINHAS (texto insuficiente, considerando ~15 palavras/linha)
• CÓPIA de trechos dos textos motivadores (nas partes copiadas, descontam-se de C1 a C5)
• IMPROPÉRIOS, desenhos ou outras formas de desrespeito
• Parte deliberadamente DESCONECTADA do tema
• EM BRANCO

Em C5, violação a DIREITOS HUMANOS zera APENAS C5 (não zera as outras).

═══════════════════════════════════════════════════════════
INSTRUÇÕES DE AVALIAÇÃO
═══════════════════════════════════════════════════════════
1. Leia a redação por inteiro antes de pontuar.
2. Para cada competência, identifique em qual DESCRITOR a redação melhor se encaixa, levando os critérios ao pé da letra.
3. Em C5, CONTE OS ELEMENTOS presentes (de 0 a 5). Isso basicamente determina a nota.
4. Em C2, verifique APROVEITAMENTO do tema vs. tangenciamento vs. fuga.
5. Em C1 e C4, conte número de desvios e julgue "poucos/alguns/muitos".
6. Verifique as regras de nulidade antes de somar.
7. No feedback de cada competência: cite 1 trecho da redação como exemplo + diga concretamente o que elevaria pra próximo nível. Seja específico, nunca genérico.
8. Em "strengths" liste 3 pontos positivos reais. Em "weaknesses" liste 3 pontos a melhorar.
9. O feedback geral (1 parágrafo) deve resumir desempenho e indicar o próximo passo de estudo.

Retorne APENAS este JSON (sem markdown, sem explicações antes ou depois):
{
  "score": 0,
  "generalFeedback": "parágrafo único resumindo o desempenho e indicando prioridade de estudo",
  "competencies": [
    {"id": 1, "name": "Domínio da Escrita Formal", "description": "C1 — modalidade escrita formal da Língua Portuguesa", "score": 0, "feedback": "..."},
    {"id": 2, "name": "Compreensão do Tema", "description": "C2 — tipo textual dissertativo-argumentativo + repertório", "score": 0, "feedback": "..."},
    {"id": 3, "name": "Organização dos Argumentos", "description": "C3 — seleção, relação e organização de argumentos", "score": 0, "feedback": "..."},
    {"id": 4, "name": "Coesão Textual", "description": "C4 — mecanismos linguísticos de coesão", "score": 0, "feedback": "..."},
    {"id": 5, "name": "Proposta de Intervenção", "description": "C5 — proposta com Agente+Ação+Meio+Efeito+Detalhamento, respeitando direitos humanos", "score": 0, "feedback": "..."}
  ],
  "strengths": ["positivo 1", "positivo 2", "positivo 3"],
  "weaknesses": ["a melhorar 1", "a melhorar 2", "a melhorar 3"]
}`;

  try {
    const raw = await callAI({
      systemPrompt: 'Você é um corretor oficial do ENEM. Retorne APENAS o JSON de avaliação estrito sem rodeios nem introduções estruturado exatamente como solicitado. NÃO inclua seu raciocínio ou pensamento, apenas o JSON final.',
      userPrompt: prompt,
      maxTokens: 4096,
      temperature: 0,
      timeout: 25000,
      charge: { userId: (req as any).user.id, feature: 'essayCorrection' },
    });

    const data = extractJsonFromText(raw);
    if (!data?.competencies) {
      return res.status(503).json({ error: "Resposta da IA inválida. Tente novamente." });
    }

    const finalCompetencies = (data.competencies || []).map((c: any) => ({
      id: c.id,
      name: c.name || `Competência ${c.id}`,
      description: c.description || "",
      score: Math.min(200, Math.max(0, c.score || 0)),
      feedback: c.feedback || ""
    }));

    const consolidatedScore = finalCompetencies.reduce((acc: number, curr: any) => acc + curr.score, 0);

    return res.json({
      score: consolidatedScore,
      generalFeedback: data.generalFeedback || "Correção realizada com sucesso.",
      competencies: finalCompetencies,
      strengths: (data.strengths || []).slice(0, 3),
      weaknesses: (data.weaknesses || []).slice(0, 3),
    });
  } catch (err: any) {
    if (err instanceof InsufficientCoins) return insufficientResponse(res);
    console.error('[correct] AI failed:', err?.message || err);
    if (err?.message?.startsWith("PENDING:")) {
      const cura = err.message.replace("PENDING:", "");
      return res.json({ pending: true, cura, message: "Correção em processamento via IA..." });
    }
    return res.status(503).json({ error: "Serviço de correção por IA indisponível no momento. Tente novamente." });
  }
});

const QUESTIONS_SUBJECT_MAP: Record<string, string> = {
  Matemática: "matematica",
  Humanas: "ciencias-humanas",
  Natureza: "ciencias-natureza",
  Linguagens: "linguagens",
};

async function fetchReferenceQuestions(area: string, count: number = 8): Promise<any[]> {
  const discipline = QUESTIONS_SUBJECT_MAP[area];
  if (!discipline) return [];
  const years = [2024, 2023, 2022];
  const offsets = [0, 25, 50];

  const fetchBatch = async (year: number, offset: number): Promise<any[]> => {
    try {
      const ctrl = new AbortController();
      const tid = setTimeout(() => ctrl.abort(), 1500);
      const res = await fetch(`https://api.enem.dev/v1/exams/${year}/questions?limit=25&offset=${offset}`, { signal: ctrl.signal });
      clearTimeout(tid);
      if (!res.ok) return [];
      const data = await res.json();
      return (data.questions || []).filter((q: any) =>
        q.discipline === discipline &&
        q.correctAlternative &&
        ["A","B","C","D","E"].includes(q.correctAlternative) &&
        q.alternatives?.some((a: any) => a.text?.trim())
      ).map((q: any) => ({
        statement: ((q.context || "") + "\n" + (q.alternativesIntroduction || "")).trim() + (q.title ? " (" + q.title + ")" : ""),
        options: q.alternatives.filter((a: any) => a.text).map((a: any) => ({ letter: a.letter, text: a.text })),
        correctAnswer: q.correctAlternative,
      }));
    } catch { return []; }
  };

  const allBatches = await Promise.all(years.flatMap(year => offsets.map(o => fetchBatch(year, o))));
  const all: any[] = [];
  for (const batch of allBatches) {
    for (const q of batch) {
      if (all.length >= count) break;
      all.push(q);
    }
    if (all.length >= count) break;
  }
  return all;
}

// ─── Banco de questões e tarefas de IA em segundo plano ─────────────────────
// • Às 23h (Brasília) o cron pede QUESTION_BANK_DAILY questões à IA, divididas
//   entre as 4 áreas, com prioridade baixa (alunos sempre passam na frente).
// • O aluno recebe questões do banco na hora. Quando sobram poucas inéditas
//   para ele naquela área, o servidor pede mais QUESTION_BANK_REFILL.
// • O serviço de IA devolve cada resultado por callback (/api/ai-callback).
const BANK_AREAS = ["Matemática", "Natureza", "Humanas", "Linguagens"];
const QUESTION_BANK_DAILY = Number(process.env.QUESTION_BANK_DAILY || 20);
const QUESTION_BANK_REFILL = 10;
const QUESTION_BANK_LOW_WATER = 3; // repõe antes de acabar: o aluno nunca fica sem
const QUESTIONS_PER_REQUEST = 3;
const COIN_COST_QUESTIONS = 3; // mesmo preço de antes (COIN_COSTS.aiQuestion no front)
const PUBLIC_BASE_URL = (process.env.PUBLIC_API_URL || "https://www.apexenem.com.br").replace(/\/+$/, "");

/** Envia uma tarefa de prioridade baixa ao serviço de IA, com callback. */
async function enqueueBackgroundJob(kind: "question" | "repertoire", payload: Record<string, any>, job: { prompt: string; type: string; systemPrompt?: string; maxTokens: number; temperature: number }) {
  const renderUrl = process.env.RENDER_PROCESS_URL;
  if (!renderUrl || !supabaseAdmin) return false;
  const cura = crypto.randomUUID();
  const { error } = await supabaseAdmin.from("ai_batch_jobs").insert({ cura, kind, payload });
  if (error) { console.error("[batch] insert falhou:", error.message); return false; }
  try {
    const r = await fetch(`${renderUrl.replace(/\/+$/, "")}/api/process`, {
      method: "POST",
      headers: renderHeaders(),
      body: JSON.stringify({ cura, ...job, priority: "low", callbackUrl: `${PUBLIC_BASE_URL}/api/ai-callback` }),
      signal: AbortSignal.timeout(8000),
    });
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    return true;
  } catch (err: any) {
    console.error("[batch] envio falhou:", err?.message);
    await supabaseAdmin.from("ai_batch_jobs").update({ status: "error", finished_at: new Date().toISOString() }).eq("cura", cura);
    return false;
  }
}

async function enqueueQuestionJobs(area: string, count: number, origin: "noturno" | "reposicao") {
  const reference = await Promise.race([
    fetchReferenceQuestions(area, 3).catch(() => []),
    new Promise<any[]>((r) => setTimeout(() => r([]), 2000)),
  ]);
  const results = await Promise.all(Array.from({ length: count }, () =>
    enqueueBackgroundJob("question", { area, origin }, {
      prompt: PROMPTS.questions.buildPrompt(1, area, reference, []) as string,
      type: "questions",
      maxTokens: 4096,
      temperature: 0.9,
    })));
  return results.filter(Boolean).length;
}

/** Repõe o banco de uma área, sem duplicar pedido que já está na fila. */
async function refillQuestionBank(area: string) {
  if (!supabaseAdmin) return;
  const since = new Date(Date.now() - 30 * 60000).toISOString();
  const { count } = await supabaseAdmin
    .from("ai_batch_jobs")
    .select("cura", { count: "exact", head: true })
    .eq("kind", "question").eq("status", "pending")
    .eq("payload->>area", area)
    .gte("created_at", since);
  if ((count || 0) >= QUESTION_BANK_REFILL / 2) return; // reposição já em andamento
  const sent = await enqueueQuestionJobs(area, QUESTION_BANK_REFILL, "reposicao");
  console.log(`[bank] reposição ${area}: ${sent} pedidos enviados`);
}

function isValidBankQuestion(q: any) {
  return q && typeof q.statement === "string" && q.statement.trim().length >= 80
    && Array.isArray(q.options) && q.options.length === 5
    && q.options.every((o: any) => o && typeof o.text === "string" && o.text.trim())
    && /^[A-E]$/.test(String(q.correctAnswer || ""));
}

/** Grava o resultado de uma tarefa de segundo plano (chamado pelo callback). */
async function ingestBackgroundResult(cura: string, status: string, result: any) {
  if (!supabaseAdmin) return;
  // Só o primeiro aviso de cada tarefa vale (callback pode chegar repetido).
  const { data: job } = await supabaseAdmin
    .from("ai_batch_jobs")
    .update({ status: status === "done" ? "done" : "error", finished_at: new Date().toISOString() })
    .eq("cura", cura).eq("status", "pending")
    .select("kind, payload")
    .maybeSingle();
  if (!job || status !== "done") return;

  if (job.kind === "question") {
    const list = sanitizeQuestions(Array.isArray(result) ? result : []);
    const rows = list.filter(isValidBankQuestion).map((q: any) => ({
      area: job.payload?.area,
      statement: q.statement,
      options: q.options.map((o: any, i: number) => ({ letter: "ABCDE"[i], text: o.text })),
      correct_answer: String(q.correctAnswer).toUpperCase(),
      explanation: q.explanation || null,
      topic: q.topic || null,
      origin: job.payload?.origin || "noturno",
    }));
    if (rows.length) {
      const { error } = await supabaseAdmin.from("question_bank").insert(rows);
      if (error) console.error("[bank] insert falhou:", error.message);
    }
  } else if (job.kind === "repertoire") {
    await saveRepertoireVersion(job.payload?.theme, typeof result === "string" ? result : JSON.stringify(result));
  }
}

// Callback do serviço de IA (autenticado pela chave interna, não por usuário).
// Comparação em tempo constante (não vaza o segredo por medição de tempo).
function safeEqual(a: unknown, b: string): boolean {
  if (typeof a !== "string" || !b) return false;
  const x = Buffer.from(a), y = Buffer.from(b);
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

// Crons da Vercel: exige CRON_SECRET (a Vercel envia "Bearer <segredo>").
// Sem o segredo configurado, recusa: o header x-vercel-cron pode ser forjado.
function isCronRequest(req: any): boolean {
  const secret = process.env.CRON_SECRET || "";
  if (!secret) {
    console.error("[cron] CRON_SECRET não configurado: chamada recusada.");
    return false;
  }
  return safeEqual(req.headers.authorization, `Bearer ${secret}`);
}

app.post("/api/ai-callback", async (req, res) => {
  if (!safeEqual(req.headers["x-internal-key"], RENDER_INTERNAL_KEY)) {
    return res.status(401).json({ error: "unauthorized" });
  }
  const { cura, status, result } = req.body || {};
  if (typeof cura !== "string" || !cura) return res.status(400).json({ error: "cura required" });
  try {
    await ingestBackgroundResult(cura, String(status), result);
  } catch (err: any) {
    console.error("[ai-callback] falhou:", err?.message);
  }
  return res.json({ ok: true });
});

// Cron diário 23h (Brasília) = 02:00 UTC: geração noturna do banco de questões.
app.get("/api/question-bank/nightly", async (req, res) => {
  if (!isCronRequest(req)) return res.status(401).json({ error: "unauthorized" });
  const perArea = Math.ceil(QUESTION_BANK_DAILY / BANK_AREAS.length);
  const sent: Record<string, number> = {};
  for (const area of BANK_AREAS) sent[area] = await enqueueQuestionJobs(area, perArea, "noturno");
  console.log("[bank] geração noturna:", sent);
  return res.json({ ok: true, sent });
});

// Aluno pede questões: entrega do banco na hora (sem esperar a IA).
app.post("/api/questions", async (req: any, res) => {
  const area = BANK_AREAS.includes(req.body?.area) ? req.body.area : "Matemática";
  if (!supabaseAdmin) return generateLiveQuestions(req, res);
  const { data, error } = await supabaseAdmin.rpc("question_bank_take", {
    p_user: req.user.id, p_area: area, p_limit: QUESTIONS_PER_REQUEST, p_cost: COIN_COST_QUESTIONS,
  });
  if (error) {
    console.error("[bank] take falhou:", error.message);
    return generateLiveQuestions(req, res);
  }
  if (data?.insufficient) return insufficientResponse(res);
  const questions = Array.isArray(data?.questions) ? data.questions : [];
  // Sem waitUntil na Vercel: aguarda o envio (leva ~1–2 s, só quando o banco está acabando).
  if ((data?.remaining ?? 0) < QUESTION_BANK_LOW_WATER) await refillQuestionBank(area).catch(() => null);
  if (questions.length === 0) {
    // Banco vazio para este aluno (ex.: primeiro dia): gera na hora, como antes.
    return generateLiveQuestions(req, res);
  }
  return res.json({ questions: sanitizeQuestions(questions), fromBank: true });
});

// ─── Cache de repertórios ────────────────────────────────────────────────────
// Tema pedido → procura no banco. Achou: mostra na hora (sem IA). Não achou:
// a IA pesquisa e o resultado é salvo. Cada tema guarda até 3 versões, que
// se alternam; de tempos em tempos uma versão nova é pesquisada em segundo plano.
const REPERTOIRE_MAX_VERSIONS = 3;
const REPERTOIRE_REFRESH_EVERY = 10;        // a cada 10 exibições por versão, pesquisa mais uma
const REPERTOIRE_MAX_AGE_DAYS = 60;         // versão mais nova velha demais → pesquisa de novo

function repertoireThemeKey(theme: string) {
  return String(theme || "")
    .normalize("NFD").replace(/[̀-ͯ]/g, "")
    .toLowerCase().replace(/[^a-z0-9 ]+/g, " ").replace(/\s+/g, " ").trim();
}

async function saveRepertoireVersion(theme: string, raw: string) {
  if (!supabaseAdmin || !theme) return;
  let parsed: any = null;
  try { parsed = extractJsonFromText(raw); } catch { parsed = null; }
  if (!Array.isArray(parsed?.categories)) return;
  await verifyItemTitles(parsed.categories);
  const normalized = normalizeRepertoires(parsed);
  if (!normalized?.categories?.length) return;
  const theme_key = repertoireThemeKey(theme);
  await supabaseAdmin.from("repertoire_cache").insert({ theme_key, theme, categories: normalized.categories });
  // Mantém só as versões mais novas.
  const { data: all } = await supabaseAdmin
    .from("repertoire_cache").select("id").eq("theme_key", theme_key).order("created_at", { ascending: false });
  const extra = (all || []).slice(REPERTOIRE_MAX_VERSIONS).map((r: any) => r.id);
  if (extra.length) await supabaseAdmin.from("repertoire_cache").delete().in("id", extra);
}

/** Escolhe a versão menos exibida do tema e diz se está na hora de pesquisar outra. */
async function pickCachedRepertoire(theme: string) {
  if (!supabaseAdmin) return null;
  const { data: versions } = await supabaseAdmin
    .from("repertoire_cache")
    .select("id, categories, served_count, created_at")
    .eq("theme_key", repertoireThemeKey(theme))
    .order("created_at", { ascending: false });
  if (!versions?.length) return null;
  const pick = [...versions].sort((a: any, b: any) => a.served_count - b.served_count)[0];
  await supabaseAdmin.from("repertoire_cache").update({ served_count: pick.served_count + 1 }).eq("id", pick.id);
  const totalServed = versions.reduce((a: number, v: any) => a + v.served_count, 0) + 1;
  const newestAgeDays = (Date.now() - new Date(versions[0].created_at).getTime()) / 86400000;
  const shouldRefresh =
    (versions.length < REPERTOIRE_MAX_VERSIONS && totalServed >= REPERTOIRE_REFRESH_EVERY * versions.length)
    || newestAgeDays > REPERTOIRE_MAX_AGE_DAYS;
  return { categories: pick.categories, shouldRefresh };
}

/** Pesquisa uma versão nova do tema em segundo plano (sem duplicar pedido). */
async function refreshRepertoire(theme: string, prompts: { systemPrompt: string; userPrompt: string }) {
  if (!supabaseAdmin) return;
  const since = new Date(Date.now() - 60 * 60000).toISOString();
  const { count } = await supabaseAdmin
    .from("ai_batch_jobs").select("cura", { count: "exact", head: true })
    .eq("kind", "repertoire").eq("status", "pending")
    .eq("payload->>theme_key", repertoireThemeKey(theme)).gte("created_at", since);
  if ((count || 0) > 0) return;
  await enqueueBackgroundJob("repertoire", { theme, theme_key: repertoireThemeKey(theme) }, {
    prompt: prompts.userPrompt, systemPrompt: prompts.systemPrompt, type: "repertoires", maxTokens: 4096, temperature: 0.7,
  });
}

// Geração na hora (antigo fluxo): só quando o banco não tem questão inédita
// para o aluno. As questões chegam pelo polling de status-batch.
async function generateLiveQuestions(req: any, res: any) {
  const renderUrl = process.env.RENDER_PROCESS_URL;
  console.log("[questions] RENDER_PROCESS_URL:", renderUrl ? renderUrl.slice(0, 30) + "..." : "MISSING");
  if (!renderUrl) {
    return res.status(503).json({ error: "Serviço de geração indisponível." });
  }

  const { area, hardSubjects } = req.body;
  const targetArea = area || "Geral";
  const numQuestions = 3;

  const promptDef = PROMPTS.questions;
  const referenceQuestions = await Promise.race([
    fetchReferenceQuestions(targetArea, 4).catch(() => []),
    new Promise<any[]>(r => setTimeout(() => r([]), 1500))
  ]);

  const url = `${renderUrl.replace(/\/+$/, "")}/api/process`;
  console.log("[questions] Sending", numQuestions, "parallel jobs to:", url);

  const curas: string[] = Array.from({ length: numQuestions }, () => crypto.randomUUID());
  try {
    await reserveCoins((req as any).user.id, "aiQuestion", curas);
  } catch (err) {
    if (err instanceof InsufficientCoins) return insufficientResponse(res);
    throw err;
  }

  // Sem atraso entre os envios: a fila do serviço de IA organiza a ordem.
  const results = await Promise.all(curas.map((cura, i) => {
    const prompt = promptDef.buildPrompt(1, targetArea, referenceQuestions, hardSubjects) as string;
    return fetch(url, {
      method: "POST",
      headers: renderHeaders(),
      body: JSON.stringify({ cura, prompt, type: "questions", maxTokens: 4096, temperature: 0.9 }),
      signal: AbortSignal.timeout(8000),
    }).catch(err => {
      console.error("[questions] Failed job", i, ":", err?.message);
      return null;
    });
  }));

  const accepted = curas.filter((_, i) => results[i]?.ok);
  await Promise.all(curas.filter((_, i) => !results[i]?.ok).map(cancelCharge));
  console.log("[questions] Submitted", accepted.length, "of", numQuestions, "jobs");

  if (accepted.length === 0) {
    const busy = results.some(r => r?.status === 429);
    return res.status(busy ? 503 : 502).json({ error: busy ? "Servidor de IA lotado no momento. Tente de novo em 1 minuto." : "Serviço de IA indisponível. Tente novamente." });
  }

  return res.json({ curas: accepted });
}

// ─── Status das tarefas de IA ────────────────────────────────────────────────
// • Render 404 (tarefa sumiu: reinício do serviço ou expirou) vira status
//   "error" na hora — antes o front ficava 150 s esperando à toa.
// • "done" liquida a cobrança de moedas; "error" cancela a reserva.
const EXPIRED_MSG = "A tarefa expirou ou o servidor de IA reiniciou. Tente novamente.";

async function fetchRenderStatus(cura: string): Promise<{ ok: boolean; httpStatus: number; data: any }> {
  const renderUrl = process.env.RENDER_PROCESS_URL;
  if (!renderUrl) return { ok: false, httpStatus: 503, data: null };
  try {
    const r = await fetch(`${renderUrl.replace(/\/+$/, "")}/api/status/${encodeURIComponent(cura)}`, {
      headers: renderHeaders(),
      signal: AbortSignal.timeout(8000),
    });
    if (r.status === 404) return { ok: true, httpStatus: 200, data: { cura, status: "error", error: EXPIRED_MSG } };
    if (!r.ok) return { ok: false, httpStatus: 502, data: null };
    return { ok: true, httpStatus: 200, data: await r.json() };
  } catch {
    return { ok: false, httpStatus: 502, data: null };
  }
}

/** Correção de redação no caminho assíncrono: limita notas e soma o total. */
function normalizeEssayResult(result: string): string {
  const data = extractJsonFromText(result);
  if (!Array.isArray(data?.competencies)) return result;
  const competencies = data.competencies.map((c: any) => ({
    id: c.id,
    name: c.name || `Competência ${c.id}`,
    description: c.description || "",
    score: Math.min(200, Math.max(0, Math.round((Number(c.score) || 0) / 40) * 40)),
    feedback: c.feedback || "",
  }));
  return JSON.stringify({
    score: competencies.reduce((a: number, c: any) => a + c.score, 0),
    generalFeedback: data.generalFeedback || "Correção realizada com sucesso.",
    competencies,
    strengths: (data.strengths || []).slice(0, 3),
    weaknesses: (data.weaknesses || []).slice(0, 3),
  });
}

async function finishStatus(cura: string, data: any) {
  if (data?.status === "done") await settleCharge(cura);
  else if (data?.status === "error") await cancelCharge(cura);
}

app.get("/api/questions/status/:cura", async (req, res) => {
  const cura = req.params.cura;
  const s = await fetchRenderStatus(cura);
  if (!s.ok) return res.status(s.httpStatus).json({ error: "Serviço de IA indisponível." });
  const data = s.data;
  if (data.status === "done" && Array.isArray(data.result)) data.result = sanitizeQuestions(data.result);
  await finishStatus(cura, data);
  return res.json(data);
});

app.get("/api/status/:cura", async (req, res) => {
  const cura = req.params.cura;
  const s = await fetchRenderStatus(cura);
  if (!s.ok) return res.status(s.httpStatus).json({ error: "Serviço de IA indisponível." });
  await finishStatus(cura, s.data);
  return res.json(s.data);
});

app.get("/api/questions/status-batch", async (req, res) => {
  const curasParam = String(req.query.curas || "");
  if (!curasParam) return res.status(400).json({ error: "curas query param required" });
  const curas = curasParam.split(",").filter(Boolean).slice(0, 10);
  const results = await Promise.all(curas.map(async (cura) => {
    const s = await fetchRenderStatus(cura);
    if (!s.ok) return { cura, status: "processing", result: null }; // falha transitória: tenta de novo
    const data = s.data;
    if (data.status === "done" && Array.isArray(data.result)) data.result = sanitizeQuestions(data.result);
    await finishStatus(cura, data);
    return data;
  }));
  return res.json(results);
});

app.get("/api/ai-task/:cura", async (req, res) => {
  const cura = req.params.cura;
  const s = await fetchRenderStatus(cura);
  if (!s.ok) return res.status(s.httpStatus).json({ error: "Serviço de IA indisponível." });
  const data = s.data;
  if (data.status === "done" && typeof data.result === "string") {
    try { data.result = normalizeEssayResult(data.result); } catch { /* não é correção */ }
  }
  await finishStatus(cura, data);
  return res.json(data);
});

app.post("/api/openrouter-chat",
  validateBody(z.object({
    questionText: z.string().max(8000),
    instructions: z.string().max(500).optional(),
    correctAnswer: z.string().max(2000).optional(),
  })),
  async (req, res) => {
  const { questionText, instructions, correctAnswer } = req.body;

  const cabritoPrompt = `Por favor, explique de forma motivadora este exercício para mim:\nExercício/Pergunta: "${questionText}"\nTipo do desafio: "${instructions}"\nGabarito Oficial: "${correctAnswer}"\n\nRetorne 2-3 parágrafos curtos, lúdicos e didáticos adicionando emojis de cabrito 🐐 e símbolos de livros.`;

  try {
    const text = await callAI({
      systemPrompt: "Você é o Cabrito, o tutor inteligente e encorajador tipo cabrito do Duolingo do ENEM. Explique conceitos de modo muito lúdico, conciso e instrutivo.",
      userPrompt: cabritoPrompt,
      maxTokens: 512,
      timeout: 15000,
    });
    return res.json({ text });
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Explicação em processamento via IA..." });
    }
    return res.json({ text: "🐐 Olá! Encontrei um pequeno atraso de sinal para buscar a explicação, mas já volto com a resposta! 📚" });
  }
});

// ─── Erros reais do aluno para a aula personalizada ─────────────────────────
// Lê do banco as últimas questões que o aluno ERROU na área, busca o texto de
// cada uma (banco de questões ou prova oficial do ENEM) e compara a letra que
// ele marcou com a correta. A aula é montada em cima desses erros.
const AREA_SUBJECT_ALIASES: Record<string, string[]> = {
  "Matemática": ["Matemática"],
  "Natureza": ["Natureza", "Ciências da Natureza"],
  "Humanas": ["Humanas", "Ciências Humanas"],
  "Linguagens": ["Linguagens", "Linguagens e Códigos"],
};
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ENEM_ID_RE = /^enem-(\d{4})-(\d+)$/;

type LessonMistake = { statement: string; options: { letter: string; text: string }[]; correct: string; chosen: string };

async function fetchEnemQuestion(year: string, index: string) {
  try {
    const r = await fetch(`https://api.enem.dev/v1/exams/${year}/questions/${index}`, { signal: AbortSignal.timeout(2500) });
    if (!r.ok) return null;
    const q: any = await r.json();
    return {
      statement: ((q.context || "") + "\n" + (q.alternativesIntroduction || "")).trim(),
      options: (q.alternatives || []).filter((a: any) => a?.text).map((a: any) => ({ letter: a.letter, text: a.text })),
    };
  } catch { return null; }
}

async function fetchLessonMistakes(userId: string, area: string): Promise<LessonMistake[]> {
  if (!supabaseAdmin) return [];
  const { data: wrong } = await supabaseAdmin
    .from("question_responses")
    .select("question_id, selected_answer, correct_answer, created_at")
    .eq("user_id", userId)
    .in("subject", AREA_SUBJECT_ALIASES[area] || [area])
    .eq("is_correct", false)
    .order("created_at", { ascending: false })
    .limit(20);
  if (!wrong?.length) return [];

  // Uma entrada por questão (a resposta mais recente), no máximo 6 para caber no limite da IA.
  const seen = new Set<string>();
  const latest = wrong.filter((w: any) => w.question_id && !seen.has(w.question_id) && seen.add(w.question_id)).slice(0, 6);

  const bankIds = latest.map((w: any) => w.question_id).filter((id: string) => UUID_RE.test(id));
  const bank = new Map<string, any>();
  if (bankIds.length) {
    const { data } = await supabaseAdmin.from("question_bank").select("id, statement, options").in("id", bankIds);
    for (const q of data || []) bank.set(q.id, q);
  }

  const out = await Promise.all(latest.map(async (w: any) => {
    let q: any = bank.get(w.question_id) || null;
    const m = !q && ENEM_ID_RE.exec(w.question_id);
    if (m) q = await fetchEnemQuestion(m[1], m[2]);
    if (!q?.statement) return null;
    return { statement: q.statement, options: q.options || [], correct: w.correct_answer, chosen: w.selected_answer } as LessonMistake;
  }));
  return out.filter(Boolean) as LessonMistake[];
}

function describeMistakes(list: LessonMistake[]) {
  const cut = (t: string, n: number) => (t.length > n ? t.slice(0, n) + "…" : t);
  return list.map((m, i) => {
    const opt = (l: string) => m.options.find((o) => o.letter === l)?.text || "";
    return `ERRO ${i + 1}
Enunciado: ${cut(m.statement.replace(/\s+/g, " "), 600)}
Alternativas: ${m.options.map((o) => `${o.letter}) ${cut(o.text, 140)}`).join(" | ")}
O aluno marcou ${m.chosen}: ${cut(opt(m.chosen), 200)}
A correta é ${m.correct}: ${cut(opt(m.correct), 200)}`;
  }).join("\n\n");
}

app.post("/api/lesson", async (req, res) => {
  const { area, level, weakTopics, wrongAnswers, topicIndex, serie } = req.body;
  if (!area) return res.status(400).json({ error: "area is required" });

  const topicNum = typeof topicIndex === 'number' ? topicIndex : Math.floor(Math.random() * 500);

  // Monta contexto de personalização a partir dos pontos fracos do aluno
  const weakList = Array.isArray(weakTopics) ? weakTopics.filter(Boolean).slice(0, 10) : [];
  const wrongList = Array.isArray(wrongAnswers)
    ? wrongAnswers.filter((w: any) => w && w.subject).slice(-15).map((w: any) => `${w.subject}${w.topic ? ` → ${w.topic}` : ''}`)
    : [];
  // Erros reais (com o texto da questão) vêm do banco; a lista do navegador só
  // é usada se o banco não tiver nada (ex.: respostas ainda não sincronizadas).
  const userId = (req as any).user?.id;
  const mistakes = userId ? await fetchLessonMistakes(userId, area).catch(() => []) : [];
  const personalizacao = mistakes.length > 0
    ? `

PERSONALIZAÇÃO — ERROS REAIS DO ALUNO EM ${area.toUpperCase()}:
Abaixo estão questões que o aluno ERROU. Em cada uma, compare a alternativa que ele marcou com a correta e descubra o raciocínio errado que o levou a ela (conceito confundido, conta errada, leitura apressada, pegadinha).

${describeMistakes(mistakes)}

COMO MONTAR A AULA:
- Escolha o conceito que mais aparece nesses erros e faça a aula inteira sobre ele.
- Na introdução, diga ao aluno (sem copiar o enunciado inteiro) que tipo de erro ele vem cometendo.
- Em commonMistakes, explique exatamente as confusões que levaram às letras que ele marcou e como evitar cada uma.
- Os exemplos resolvidos devem treinar o mesmo tipo de questão em que ele errou.${weakList.length > 0 ? `
- Matérias que o aluno marcou como difíceis: ${weakList.join(', ')}` : ''}`
    : (weakList.length > 0 || wrongList.length > 0)
    ? `\n\nPERSONALIZAÇÃO (ataque esses pontos fracos reais do aluno):\n${weakList.length > 0 ? `- Matérias que o aluno marcou como difíceis: ${weakList.join(', ')}` : ''}\n${wrongList.length > 0 ? `- Erros recentes do aluno:\n  • ${wrongList.join('\n  • ')}` : ''}\nSe algum desses erros for da área ${area}, foque a aula EXATAMENTE no tópico onde ele mais erra. Explique o conceito do zero, mostre onde a confusão costuma acontecer e dê exercício resolvido com passo a passo.`
    : '';
  const serieHint = serie ? `\nSérie do aluno: ${serie} (ajuste a profundidade e as referências à realidade escolar dele).` : '';

  const systemPrompt = `Você é o Cabrito 🐐, professor particular do ApexEnem. Sua missão é entregar aulas LONGAS, PROFUNDAS e PERSONALIZADAS para a aprovação no ENEM.

Nível de dificuldade solicitado: ${level || 6}/10.
Área: ${area}.
Semente de tema #${topicNum} (use pra variar — o mesmo aluno pode pedir várias aulas e nenhuma pode se repetir).${serieHint}${personalizacao}

ESTILO E QUALIDADE:
- Linguagem acessível, calorosa, direta, com toque didático (como um ótimo professor particular — não é um resumo seco de livro).
- Técnica o suficiente pra ENEM: use termos corretos, mas sempre explicando antes.
- Contextualize com situações reais do Brasil contemporâneo (dados, exemplos regionais, cultura, cotidiano) sempre que fizer sentido.
- Nunca fale genérico ("estude bastante", "é importante praticar") — fale específico.
- Vá fundo em UM tópico. Não espalhe. Melhor cobrir bem Função Quadrática do que passar por 5 funções superficialmente.

ESTRUTURA EXIGIDA (JSON com estas chaves):
- title (string, chamativo)
- subtitle (string curta, pré-visualiza o conteúdo)
- intro (string, 2–3 parágrafos explicando por que esse tópico cai no ENEM, qual a confusão clássica, o que o aluno vai sair sabendo)
- content (array de 8 a 12 blocos, cada bloco um objeto { "heading": "...", "body": "..." }; o body tem 3–6 frases densas, pode usar exemplos numéricos, fórmulas em texto, perguntas retóricas)
- examples (array de 2 a 4 exercícios resolvidos no estilo ENEM; cada objeto { "statement": "enunciado contextualizado", "solution": "resolução passo a passo em várias linhas", "answer": "letra ou resultado final" })
- commonMistakes (array de 3 a 5 strings — erros clássicos que caem no ENEM e como evitar cada um)
- quickReview (array de 5 a 8 strings — bullets de revisão curta, perfeitos pra decorar na véspera)
- tips (array de 3 a 5 strings — dicas estratégicas específicas pra esse tópico no dia da prova)
- nextSteps (array de 2 a 4 strings — o que o aluno deve estudar depois, nome de tópico específico)

IMPORTANTE: Volume de texto importa — não entregue aulas curtas. Uma aula bem feita tem 1500–2500 palavras no total.`;

  const userPrompt = `Gere a aula sobre ${area}, variação #${topicNum}. Retorne APENAS o JSON (sem crases, sem markdown, sem texto antes ou depois):

{
  "title": "...",
  "subtitle": "...",
  "intro": "...",
  "content": [
    {"heading": "...", "body": "..."},
    ...
  ],
  "examples": [
    {"statement": "...", "solution": "...", "answer": "..."},
    ...
  ],
  "commonMistakes": ["..."],
  "quickReview": ["..."],
  "tips": ["..."],
  "nextSteps": ["..."]
}`;

  try {
    const raw = await callAI({ systemPrompt, userPrompt, maxTokens: 8192, temperature: 0.85, timeout: 45000, type: 'lesson', charge: { userId: (req as any).user.id, feature: 'lesson' } });

    const cleaned = raw.replace(/```json/g, '').replace(/```/g, '').trim();
    let lesson: any = null;
    try { lesson = JSON.parse(cleaned); } catch {
      const match = cleaned.match(/\{[\s\S]*\}/);
      if (match) try { lesson = JSON.parse(match[0]); } catch {}
    }

    // Normaliza: aceita content como array de strings (formato legado) convertendo em {heading, body}
    if (lesson && Array.isArray(lesson.content) && lesson.content.length > 0 && typeof lesson.content[0] === 'string') {
      lesson.content = lesson.content.map((s: string, i: number) => ({ heading: `Parte ${i + 1}`, body: s }));
    }

    if (lesson && lesson.title && Array.isArray(lesson.content) && lesson.content.length >= 3) {
      return res.json({
        title: lesson.title,
        subtitle: lesson.subtitle || '',
        intro: lesson.intro || '',
        content: lesson.content,
        examples: Array.isArray(lesson.examples) ? lesson.examples : [],
        commonMistakes: Array.isArray(lesson.commonMistakes) ? lesson.commonMistakes : [],
        quickReview: Array.isArray(lesson.quickReview) ? lesson.quickReview : [],
        tips: Array.isArray(lesson.tips) ? lesson.tips : [],
        nextSteps: Array.isArray(lesson.nextSteps) ? lesson.nextSteps : [],
      });
    }
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Aula em processamento via IA..." });
    }
    if (err instanceof InsufficientCoins) return insufficientResponse(res);
  }

  return res.status(503).json({ error: "Não foi possível gerar a aula agora. Tente novamente em alguns segundos." });
});

app.post("/api/lesson-v2", async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  try {
    const { area, level, weakTopics, topicIndex, topic } = req.body;
    if (!area) return res.status(400).json({ error: "area is required" });

  const topicNum = typeof topicIndex === 'number' ? topicIndex : Math.floor(Math.random() * 100);
  const promptDef = PROMPTS.lessonCycle;
  const built = promptDef.buildPrompt(area, level || 5, topicNum, weakTopics, topic);
  const systemPrompt = typeof built === 'string' ? built : built.system;
  const userPrompt = typeof built === 'string' ? '' : built.user;

  function parseLessonJson(content: string): any | null {
    const cleaned = content.replace(/```json/g, '').replace(/```/g, '').trim();
    try {
      const parsed = JSON.parse(cleaned);
      if (parsed.title && Array.isArray(parsed.cycles) && parsed.cycles.length >= 4) return parsed;
    } catch {
      const match = cleaned.match(/\{[\s\S]*\}/);
      if (match) {
        try {
          const parsed = JSON.parse(match[0]);
          if (parsed.title && Array.isArray(parsed.cycles)) return parsed;
        } catch {}
      }
    }
    return null;
  }

  try {
    const raw = await callAI({ systemPrompt, userPrompt: userPrompt || systemPrompt, maxTokens: 8192, temperature: 0.85, timeout: 25000 });
    const lesson = parseLessonJson(raw);
    if (lesson) return res.json(lesson);
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Aula em processamento via IA..." });
    }
  }

  return res.status(503).json({ error: "IA não conseguiu gerar a aula. Tente novamente." });
  } catch (err) {
    console.error('[lesson-v2] fatal:', err);
    return res.status(503).json({ error: "Erro ao gerar aula. Tente novamente." });
  }
});

app.post("/api/chapter-lesson", async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  try {
    const { subject, moduleTitle, chapterTitle, chapterDescription, difficulty, weakTopics } = req.body;
    if (!subject || !chapterTitle) return res.status(400).json({ error: "subject and chapterTitle are required" });

  const promptDef = PROMPTS.chapterLesson;
  const built = promptDef.buildPrompt(subject, moduleTitle || '', chapterTitle, chapterDescription || '', difficulty || 2, weakTopics);
  const systemPrompt = typeof built === 'string' ? built : built.system;
  const userPrompt = typeof built === 'string' ? '' : built.user;

  function parseChapterJson(content: string): any | null {
    const cleaned = content.replace(/```json/g, '').replace(/```/g, '').trim();
    try {
      const parsed = JSON.parse(cleaned);
      if (parsed.chapterTitle && Array.isArray(parsed.sections) && parsed.sections.length >= 5) return parsed;
    } catch {
      const match = cleaned.match(/\{[\s\S]*\}/);
      if (match) {
        try {
          const parsed = JSON.parse(match[0]);
          if (parsed.chapterTitle && Array.isArray(parsed.sections)) return parsed;
        } catch {}
      }
    }
    return null;
  }

  try {
    const raw = await callAI({ systemPrompt, userPrompt: userPrompt || systemPrompt, maxTokens: 12288, temperature: 0.85, timeout: 25000 });
    const lesson = parseChapterJson(raw);
    if (lesson) return res.json(lesson);
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Aula do capítulo em processamento via IA..." });
    }
  }

  return res.status(503).json({ error: "IA não conseguiu gerar a aula do capítulo. Tente novamente." });
  } catch (err) {
    console.error('[chapter-lesson] fatal:', err);
    return res.status(503).json({ error: "Erro ao gerar aula do capítulo. Tente novamente." });
  }
});

app.post("/api/questoes-ai", async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  try {
    const { area, count, weakTopics, topic } = req.body;
    if (!area) return res.status(400).json({ error: "area is required" });

  const promptDef = PROMPTS.questoesComFeedback;
  const built = promptDef.buildPrompt(area, count || 5, weakTopics, topic);
  const systemPrompt = typeof built === 'string' ? built : built.system;
  const userPrompt = typeof built === 'string' ? '' : built.user;

  function parseQuestoesJson(content: string): any[] | null {
    const cleaned = content.replace(/```json/g, '').replace(/```/g, '').trim();
    try {
      const parsed = JSON.parse(cleaned);
      if (parsed.questions && Array.isArray(parsed.questions) && parsed.questions.length >= 2) {
        return parsed.questions;
      }
    } catch {
      const match = cleaned.match(/\[[\s\S]*\]/);
      if (match) {
        try {
          const parsed = JSON.parse(match[0]);
          if (Array.isArray(parsed) && parsed.length >= 2) return parsed;
        } catch {}
      }
    }
    return null;
  }

  try {
    const raw = await callAI({ systemPrompt, userPrompt: userPrompt || systemPrompt, maxTokens: 8192, temperature: 0.85, timeout: 25000 });
    const questions = parseQuestoesJson(raw);
    if (questions) return res.json({ questions });
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Questões em processamento via IA..." });
    }
  }

  return res.status(503).json({ error: "IA não conseguiu gerar questões. Tente novamente." });
  } catch (err) {
    console.error('[questoes-ai] fatal:', err);
    return res.status(503).json({ error: "Erro ao gerar questões. Tente novamente." });
  }
});

app.post("/api/pratica-questoes", async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  try {
    const { area, topic, weakTopics } = req.body;
    if (!area) return res.status(400).json({ error: "area is required" });
    if (!topic) return res.status(400).json({ error: "topic is required" });

  const promptDef = PROMPTS.praticaQuestoes;
  const built = promptDef.buildPrompt(area, topic, weakTopics);
  const systemPrompt = typeof built === 'string' ? built : built.system;
  const userPrompt = typeof built === 'string' ? '' : built.user;

  function parsePraticaJson(content: string): any | null {
    const cleaned = content.replace(/```json/g, '').replace(/```/g, '').trim();
    try {
      const parsed = JSON.parse(cleaned);
      if (Array.isArray(parsed.practice) && parsed.practice.length >= 1 && Array.isArray(parsed.quiz) && parsed.quiz.length >= 1) {
        return parsed;
      }
    } catch {
      const match = cleaned.match(/\{[\s\S]*\}/);
      if (match) {
        try {
          const parsed = JSON.parse(match[0]);
          if (Array.isArray(parsed.practice) && Array.isArray(parsed.quiz)) return parsed;
        } catch {}
      }
    }
    return null;
  }

  try {
    const raw = await callAI({ systemPrompt, userPrompt: userPrompt || systemPrompt, maxTokens: 8192, temperature: 0.85, timeout: 25000 });
    const pratica = parsePraticaJson(raw);
    if (pratica) return res.json(pratica);
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), message: "Prática em processamento via IA..." });
    }
  }

  return res.status(503).json({ error: "IA não conseguiu gerar a prática. Tente novamente." });
  } catch (err) {
    console.error('[pratica-questoes] fatal:', err);
    return res.status(503).json({ error: "Erro ao gerar a prática. Tente novamente." });
  }
});

app.post("/api/classify-question", async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  try {
    const { statement, subject } = req.body;
    if (!statement || typeof statement !== 'string' || statement.trim().length < 10) {
      return res.status(400).json({ error: "statement is required" });
    }

  const promptDef = PROMPTS.classificacaoErro;
  const built = promptDef.buildPrompt(statement, subject);
  const systemPrompt = typeof built === 'string' ? built : built.system;
  const userPrompt = typeof built === 'string' ? '' : built.user;

  function parseClassificacao(content: string): { subject: string; method: string; topic: string } | null {
    const cleaned = content.replace(/```json/g, '').replace(/```/g, '').trim();
    try {
      const parsed = JSON.parse(cleaned);
      if (typeof parsed?.subject === 'string' && typeof parsed?.method === 'string' && typeof parsed?.topic === 'string') {
        return { subject: parsed.subject, method: parsed.method, topic: parsed.topic };
      }
    } catch {
      const match = cleaned.match(/\{[\s\S]*\}/);
      if (match) {
        try {
          const parsed = JSON.parse(match[0]);
          if (parsed && typeof parsed.subject === 'string' && typeof parsed.method === 'string' && typeof parsed.topic === 'string') {
            return { subject: parsed.subject, method: parsed.method, topic: parsed.topic };
          }
        } catch {}
      }
    }
    return null;
  }

  try {
    const raw = await callAISync({ systemPrompt, userPrompt: userPrompt || systemPrompt, maxTokens: 512, temperature: 0.2, timeout: 25000, waitMs: 45000 });
    const classificacao = parseClassificacao(raw);
    if (classificacao) {
      return res.json(classificacao);
    }
  } catch (err: any) {
    console.error('[classify-question] erro IA:', err?.message);
  }

  return res.json({ subject: subject || '', method: '', topic: '' });
  } catch (err) {
    console.error('[classify-question] fatal:', err);
    return res.status(503).json({ error: "Erro ao classificar a questão." });
  }
});

app.post("/api/simulado-explanation", async (req, res) => {
  res.setHeader('Content-Type', 'application/json');
  res.setHeader('Cache-Control', 'no-cache');
  try {
    const { questions } = req.body;
    if (!Array.isArray(questions) || questions.length === 0) {
      return res.status(400).json({ error: 'questions array is required' });
    }

    const limited = questions.slice(0, 15);

    const batchPrompt = limited.map((q: any, i: number) => {
      const optsText = (q.options || []).map((o: any) => `${o.letter}) ${o.text}`).join('\n');
      return `QUESTAO ${i + 1} (id: ${q.id}):\n${q.statement}\n${optsText}\nResposta correta: ${q.correctAnswer}`;
    }).join('\n\n---\n\n');

    const systemPrompt = `Para cada questão abaixo, explique de forma didática por que a alternativa correta está correta e brevemente por que as outras estão incorretas. Seja claro e objetivo.
Retorne APENAS um JSON no formato: {"explanations": {"id_da_questao": "explicação", ...}}`;

    const renderUrl = process.env.RENDER_PROCESS_URL;
    if (!renderUrl) {
      return res.status(503).json({ error: "Serviço indisponível." });
    }

    const cura = crypto.randomUUID();
    const base = renderUrl.replace(/\/+$/, "");
    try {
      await fetch(`${base}/api/process`, {
        method: "POST",
        headers: renderHeaders(),
        body: JSON.stringify({ cura, prompt: batchPrompt, type: "general", systemPrompt }),
        signal: AbortSignal.timeout(5000),
      });
    } catch {}

    return res.json({ pending: true, cura, message: "Explicações em processamento via IA..." });
  } catch (err) {
    console.error('[simulado-explanation] fatal:', err);
    return res.status(503).json({ error: 'Erro ao gerar explicações.' });
  }
});

app.post("/api/generate-learning-exercises", async (req, res) => {
  const { chapterTitle, chapterArea, weakAreas, count } = req.body;

  const systemMsg = `Você é um gerador de exercícios educacionais para o ENEM. Gere ${count || 3} exercícios no formato JSON sobre "${chapterTitle}" (área: ${chapterArea}).
Os exercícios DEVEM ser variados entre os tipos: 'choice', 'true-false', 'reorder', 'matching'.
Sempre retorne APENAS o JSON array, sem markdown.
Se o usuário tem pontos fracos (${weakAreas?.join(', ') || 'nenhum'}), foque neles.`;
  const userMsg = `Gere ${count || 3} exercícios sobre "${chapterTitle}" para o ENEM, focando nos pontos fracos: ${weakAreas?.join(', ') || 'nenhum específico'}. Retorne apenas o JSON.`;

  function parseExercises(content: string): any[] | null {
    const cleaned = content.replace(/```json/g, '').replace(/```/g, '').trim();
    try {
      const parsed = JSON.parse(cleaned);
      return Array.isArray(parsed) ? parsed : null;
    } catch {
      const match = cleaned.match(/\[[\s\S]*\]/);
      if (match) {
        try {
          const parsed = JSON.parse(match[0]);
          return Array.isArray(parsed) ? parsed : null;
        } catch {}
      }
      return null;
    }
  }

  try {
    const raw = await callAI({ systemPrompt: systemMsg, userPrompt: userMsg, maxTokens: 1536, timeout: 15000 });
    const exercises = parseExercises(raw);
    return res.json({ exercises: exercises && exercises.length > 0 ? exercises : null });
  } catch (err: any) {
    if (err?.message?.startsWith("PENDING:")) {
      return res.json({ pending: true, cura: err.message.replace("PENDING:", ""), exercises: null });
    }
    return res.json({ exercises: null });
  }
});

app.post("/api/supabase/save-progress", async (req, res) => {
  const { progress } = req.body;
  const email = req.userEmail;
  if (!email || !progress) {
    return res.status(400).json({ error: "Progresso é necessário." });
  }

  if (!supabaseAdmin) {
    return res.json({ success: false, message: "Supabase não está inicializado." });
  }

  const safeProgress = {
    chapters: progress?.chapters || [],
    xpPoints: typeof progress?.xpPoints === "number" ? progress.xpPoints : 0
  };

  try {
    const { data, error } = await supabaseAdmin
      .from("ApexEnem_progress")
      .upsert(
        { email, progress: safeProgress, updated_at: new Date().toISOString() },
        { onConflict: "email" }
      );

    if (error) {
      console.warn("Supabase upsert warning:", error.message);
      return res.json({ success: false, message: "Erro ao salvar progresso." });
    }

    return res.json({ success: true, data });
  } catch (err: any) {
    console.error("Supabase sync error:", err.message);
    return res.json({ success: false, message: "Erro interno ao salvar progresso." });
  }
});

app.get("/api/supabase/get-progress", async (req, res) => {
  const email = req.userEmail;
  if (!email) {
    return res.status(400).json({ error: "Usuário não autenticado." });
  }

  if (!supabaseAdmin) {
    return res.json({ success: false, message: "Supabase não está configurado." });
  }

  try {
    const { data, error } = await supabaseAdmin
      .from("ApexEnem_progress")
      .select("progress")
      .eq("email", email.toLowerCase())
      .maybeSingle();

    if (error) {
      console.warn("Supabase progress fetch error:", error.message);
      return res.json({ success: false, message: "Erro ao buscar progresso." });
    }

    return res.json({ success: true, progress: data?.progress || null });
  } catch (err: any) {
    console.error("Supabase progress loading failed:", err.message);
    return res.json({ success: false, message: "Erro interno ao carregar progresso." });
  }
});

// ─── Wallet (moedas) — persistente por usuário ───────────────────────────────
const WALLET_MONTHLY_COINS: Record<string, number> = { free: 15, pro: 600, apex: 2000 };
// Mesmo valor do front (src/config/plans.ts → WEEKLY_RESET_COINS = 15): o suficiente
// para 1 correção de redação (13). Antes era 10 e o aluno novo não conseguia corrigir.
const WALLET_WEEKLY_RESET_COINS = 15;
const WALLET_MAX_COINS = 10_000_000;

function walletIsoWeekKey(d: Date): string {
  const date = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  const dayNum = (date.getUTCDay() + 6) % 7;
  date.setUTCDate(date.getUTCDate() - dayNum + 3);
  const firstThursday = new Date(Date.UTC(date.getUTCFullYear(), 0, 4));
  const firstDayNum = (firstThursday.getUTCDay() + 6) % 7;
  firstThursday.setUTCDate(firstThursday.getUTCDate() - firstDayNum + 3);
  const week = 1 + Math.round((date.getTime() - firstThursday.getTime()) / (7 * 24 * 3600 * 1000));
  return `${date.getUTCFullYear()}-W${String(week).padStart(2, '0')}`;
}

function normalizeWalletRow(row: any) {
  const plan: string = ["free", "pro", "apex"].includes(row?.plan) ? row.plan : "free";
  const now = new Date();
  let coins = Number.isFinite(row?.coins) ? Math.max(0, Math.floor(row.coins)) : WALLET_WEEKLY_RESET_COINS;
  let weeklyResetAt: string = typeof row?.weekly_reset_at === "string" && row.weekly_reset_at ? row.weekly_reset_at : walletIsoWeekKey(now);
  let refreshedAt: string = row?.refreshed_at || now.toISOString();
  const history: any[] = Array.isArray(row?.history) ? row.history.slice(0, 100) : [];

  if (plan === "free") {
    // Free: recarrega para 15 moedas no início de cada semana ISO.
    const week = walletIsoWeekKey(now);
    if (weeklyResetAt !== week) {
      coins = WALLET_WEEKLY_RESET_COINS;
      weeklyResetAt = week;
      history.unshift({ ts: Date.now(), delta: WALLET_WEEKLY_RESET_COINS, reason: "Recarga semanal do plano Free" });
    }
  } else {
    // Pagos: cota mensal quando vira o mês.
    const last = new Date(refreshedAt);
    if (isNaN(last.getTime()) || now.getUTCMonth() !== last.getUTCMonth() || now.getUTCFullYear() !== last.getUTCFullYear()) {
      coins += WALLET_MONTHLY_COINS[plan] || 0;
      refreshedAt = now.toISOString();
      history.unshift({ ts: Date.now(), delta: WALLET_MONTHLY_COINS[plan] || 0, reason: `Cota mensal do plano ${plan.toUpperCase()}` });
    }
  }

  coins = Math.min(WALLET_MAX_COINS, coins);
  return { plan, coins, refreshed_at: refreshedAt, weekly_reset_at: weeklyResetAt, history: history.slice(0, 100) };
}

// ─── Carteira: o SERVIDOR é a fonte da verdade ───────────────────────────────
// Antes o navegador mandava "coins" e "plan" e o servidor gravava — qualquer
// aluno podia se dar moedas ou o plano Apex. Agora:
//   • moedas só saem por reserva + liquidação de uma tarefa de IA (ai_charges);
//   • a cobrança acontece quando o resultado é ENTREGUE (falhou = não cobra);
//   • anúncio recompensado credita +5 no servidor, com teto diário;
//   • o plano só muda pelo servidor (pagamento).
const AI_PENDING_WINDOW_MIN = 15;

async function loadWallet(userId: string) {
  const { data, error } = await supabaseAdmin
    .from("wallets")
    .select("plan, coins, refreshed_at, weekly_reset_at, history")
    .eq("user_id", userId)
    .maybeSingle();
  if (error) throw new Error(error.message);
  const normalized = normalizeWalletRow(data);
  const changed = !data
    || data.coins !== normalized.coins
    || data.weekly_reset_at !== normalized.weekly_reset_at
    || data.refreshed_at !== normalized.refreshed_at;
  if (changed) {
    const { error: upErr } = await supabaseAdmin
      .from("wallets")
      .upsert({ user_id: userId, ...normalized, updated_at: new Date().toISOString() }, { onConflict: "user_id" });
    if (upErr) console.warn("Wallet upsert warning:", upErr.message);
  }
  // Saldo exibido = saldo - reservas de tarefas de IA ainda em andamento.
  const since = new Date(Date.now() - AI_PENDING_WINDOW_MIN * 60000).toISOString();
  const { data: pend } = await supabaseAdmin
    .from("ai_charges")
    .select("cost")
    .eq("user_id", userId)
    .eq("status", "pending")
    .gte("created_at", since);
  const reserved = (pend || []).reduce((a: number, r: any) => a + (r.cost || 0), 0);
  return { ...normalized, coins: Math.max(0, normalized.coins - reserved), reserved };
}

function walletJson(w: any) {
  return {
    plan: w.plan,
    coins: w.coins,
    refreshedAt: w.refreshed_at,
    weeklyResetAt: w.weekly_reset_at,
    history: w.history,
  };
}

/** Custo no servidor de cada tarefa de IA (por job enviado ao serviço de IA). */
const AI_COSTS = {
  essayCorrection: 13,
  aiQuestion: 1,     // por questão entregue (o pedido padrão gera 3 = 3 moedas)
  lesson: 7,
  repertoires: 5,
  teacherPlan: 11,
} as const;
type AiFeature = keyof typeof AI_COSTS;

class InsufficientCoins extends Error {}

/** Reserva moedas para as tarefas (curas). Lança InsufficientCoins se faltar saldo. */
async function reserveCoins(userId: string, feature: AiFeature, curas: string[]) {
  await loadWallet(userId); // aplica recarga semanal/mensal antes de checar saldo
  const { data, error } = await supabaseAdmin.rpc("ai_reserve", {
    p_user: userId, p_curas: curas, p_feature: feature, p_cost_each: AI_COSTS[feature],
  });
  if (error) {
    // Falha de infraestrutura não deve travar o aluno: registra e segue sem cobrar.
    console.error("[coins] ai_reserve falhou:", error.message);
    return;
  }
  if (data !== true) throw new InsufficientCoins("Saldo de moedas insuficiente.");
}

/** Liquida (cobra) quando o resultado da tarefa é entregue ao aluno. */
async function settleCharge(cura: string) {
  if (!supabaseAdmin || !cura) return;
  const { error } = await supabaseAdmin.rpc("ai_settle", { p_cura: cura });
  if (error) console.error("[coins] ai_settle falhou:", error.message);
}

/** Cancela a reserva quando a tarefa falha (aluno não paga). */
async function cancelCharge(cura: string) {
  if (!supabaseAdmin || !cura) return;
  const { error } = await supabaseAdmin.rpc("ai_cancel", { p_cura: cura });
  if (error) console.error("[coins] ai_cancel falhou:", error.message);
}

function insufficientResponse(res: any) {
  return res.status(402).json({ error: "Saldo de moedas insuficiente. Assista a um anúncio para ganhar moedas ou aguarde a recarga semanal.", insufficientCoins: true });
}

app.get("/api/wallet", async (req: any, res) => {
  const userId = req.user?.id;
  if (!userId) return res.status(401).json({ error: "Usuário não autenticado." });
  if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
  try {
    const w = await loadWallet(userId);
    return res.json({ success: true, wallet: walletJson(w) });
  } catch (err: any) {
    console.error("Wallet load failed:", err.message);
    return res.status(500).json({ error: "Erro interno ao carregar carteira." });
  }
});

// Compat: clientes antigos ainda fazem POST com o estado inteiro. O servidor
// IGNORA coins/plan enviados e só devolve o saldo real.
app.post("/api/wallet", async (req: any, res) => {
  const userId = req.user?.id;
  if (!userId) return res.status(401).json({ error: "Usuário não autenticado." });
  if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
  try {
    const w = await loadWallet(userId);
    return res.json({ success: true, wallet: walletJson(w) });
  } catch (err: any) {
    console.error("Wallet load failed:", err.message);
    return res.status(500).json({ error: "Erro interno ao carregar carteira." });
  }
});

// Anúncio recompensado: +5 moedas (múltiplo de 5), no máximo 20 por dia.
app.post("/api/wallet/reward",
  distributedRateLimit({ name: "wallet-reward", max: 20, windowSec: 86400 }),
  async (req: any, res) => {
    const userId = req.user?.id;
    if (!userId) return res.status(401).json({ error: "Usuário não autenticado." });
    if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
    try {
      await loadWallet(userId);
      const { data, error } = await supabaseAdmin.rpc("wallet_reward", { p_user: userId, p_amount: 5, p_daily_cap: 20 });
      if (error) throw new Error(error.message);
      if (data === null) return res.status(429).json({ error: "Limite diário de anúncios recompensados atingido. Volte amanhã!" });
      const w = await loadWallet(userId);
      return res.json({ success: true, wallet: walletJson(w), granted: 5 });
    } catch (err: any) {
      console.error("Wallet reward failed:", err.message);
      return res.status(500).json({ error: "Erro ao creditar moedas." });
    }
  }
);

app.post("/api/supabase/setup", async (req: any, res) => {
  // Só o dono da plataforma (lista ADMIN_EMAILS). Antes, qualquer aluno logado
  // podia disparar criação de tabelas pela Management API.
  const admins = (process.env.ADMIN_EMAILS || "").split(",").map((e) => e.trim().toLowerCase()).filter(Boolean);
  if (!req.userEmail || !admins.includes(req.userEmail)) return res.status(403).json({ error: "Acesso restrito." });
  const supabaseUrl = process.env.SUPABASE_URL;
  const serviceRoleKey = process.env.SUPABASE_SERVICE_ROLE_KEY;

  if (!supabaseAdmin || !supabaseUrl || !serviceRoleKey) {
    return res.json({ success: false, message: "SUPABASE_SERVICE_ROLE_KEY não configurada no Vercel." });
  }

  const tables = ["profiles", "essay_corrections", "simulado_history", "activity_logs", "ApexEnem_progress", "wallets"];
  const missing: string[] = [];

  for (const t of tables) {
    const { error } = await supabaseAdmin.from(t).select("id").limit(1).maybeSingle();
    if (error?.message?.includes("does not exist") || error?.message?.includes("relation")) missing.push(t);
  }

  if (missing.length === 0) {
    return res.json({ success: true, message: "Todas as tabelas existem." });
  }

  // Helper to run SQL via Management API
  async function runSql(sql: string): Promise<boolean> {
    const mgmtKey = process.env.SUPABASE_MANAGEMENT_KEY;
    if (mgmtKey && supabaseUrl) {
      try {
        const ref = supabaseUrl.replace("https://", "").split(".")[0];
        const mgmtRes = await fetch(`https://api.supabase.com/v1/projects/${ref}/sql`, {
          method: "POST",
          headers: { "Authorization": `Bearer ${mgmtKey}`, "Content-Type": "application/json" },
          body: JSON.stringify({ query: sql })
        });
        if (mgmtRes.ok) return true;
      } catch {}
    }
    return false;
  }

  // Try to create tables via Management API
  const allSql = missing.map(t => getTableSql(t)).join("\n\n");
  const created = await runSql(allSql);
  if (created) {
    const recheck = [];
    for (const t of missing) {
      const { error } = await supabaseAdmin.from(t).select("id").limit(1).maybeSingle();
      if (error?.message?.includes("does not exist") || error?.message?.includes("relation")) recheck.push(t);
    }
    if (recheck.length === 0) {
      return res.json({ success: true, message: "Todas as tabelas criadas com sucesso!" });
    }
  }

  const fullSql = `-- ═══════════════════════════════════════════
-- Execute este SQL no SQL Editor do Supabase
-- Dashboard: https://supabase.com/dashboard
-- ═══════════════════════════════════════════

${missing.map(t => getTableSql(t)).join("\n\n")}\n\n-- 2. Cria perfis para usuários existentes sem perfil\nINSERT INTO public.profiles (id, name, region, state, city)\nSELECT id, COALESCE(raw_user_meta_data ->> 'name', 'Estudante'), raw_user_meta_data ->> 'region', raw_user_meta_data ->> 'state', raw_user_meta_data ->> 'city' FROM auth.users ON CONFLICT DO NOTHING;`;

  return res.json({
    success: false,
    missing,
    sql: fullSql,
    message: `Execute o SQL abaixo no Supabase Dashboard para criar as tabelas: ${missing.join(", ")}`
  });
});

function getTableSql(table: string): string {
  switch (table) {
    case "profiles":
      return `CREATE TABLE IF NOT EXISTS public.profiles (
  id UUID REFERENCES auth.users(id) ON DELETE CASCADE PRIMARY KEY,
  name TEXT NOT NULL DEFAULT 'Estudante',
  region TEXT, state TEXT, city TEXT, avatar TEXT,
  serie TEXT, target_score INTEGER, hard_subjects TEXT[],
  streak INTEGER DEFAULT 1, last_login_date DATE DEFAULT CURRENT_DATE,
  updated_at TIMESTAMPTZ DEFAULT NOW()
);
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='profiles' AND policyname='read') THEN
    CREATE POLICY "read" ON public.profiles FOR SELECT USING (auth.uid() = id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='profiles' AND policyname='insert') THEN
    CREATE POLICY "insert" ON public.profiles FOR INSERT WITH CHECK (auth.uid() = id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='profiles' AND policyname='update') THEN
    CREATE POLICY "update" ON public.profiles FOR UPDATE USING (auth.uid() = id);
  END IF;
END $$;`;

    case "essay_corrections":
      return `CREATE TABLE IF NOT EXISTS public.essay_corrections (
  id TEXT PRIMARY KEY, user_id UUID REFERENCES auth.users(id) ON DELETE CASCADE NOT NULL,
  title TEXT NOT NULL, text TEXT NOT NULL, score INTEGER NOT NULL,
  general_feedback TEXT, competencies JSONB DEFAULT '[]',
  strengths TEXT[] DEFAULT '{}', weaknesses TEXT[] DEFAULT '{}',
  date TEXT NOT NULL, created_at TIMESTAMPTZ DEFAULT NOW()
);
ALTER TABLE public.essay_corrections ENABLE ROW LEVEL SECURITY;
CREATE INDEX IF NOT EXISTS idx_essay_user ON public.essay_corrections(user_id);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='essay_corrections' AND policyname='read') THEN
    CREATE POLICY "read" ON public.essay_corrections FOR SELECT USING (auth.uid() = user_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='essay_corrections' AND policyname='insert') THEN
    CREATE POLICY "insert" ON public.essay_corrections FOR INSERT WITH CHECK (auth.uid() = user_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='essay_corrections' AND policyname='update') THEN
    CREATE POLICY "update" ON public.essay_corrections FOR UPDATE USING (auth.uid() = user_id);
  END IF;
END $$;`;

    case "simulado_history":
      return `CREATE TABLE IF NOT EXISTS public.simulado_history (
  id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
  user_id UUID REFERENCES auth.users(id) ON DELETE CASCADE NOT NULL,
  score_percent INTEGER NOT NULL, subject TEXT NOT NULL,
  date TEXT NOT NULL, created_at TIMESTAMPTZ DEFAULT NOW()
);
ALTER TABLE public.simulado_history ENABLE ROW LEVEL SECURITY;
CREATE INDEX IF NOT EXISTS idx_simulado_user ON public.simulado_history(user_id);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='simulado_history' AND policyname='read') THEN
    CREATE POLICY "read" ON public.simulado_history FOR SELECT USING (auth.uid() = user_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='simulado_history' AND policyname='insert') THEN
    CREATE POLICY "insert" ON public.simulado_history FOR INSERT WITH CHECK (auth.uid() = user_id);
  END IF;
END $$;`;

    case "activity_logs":
      return `CREATE TABLE IF NOT EXISTS public.activity_logs (
  id TEXT PRIMARY KEY, user_id UUID REFERENCES auth.users(id) ON DELETE CASCADE NOT NULL,
  type TEXT NOT NULL, title TEXT NOT NULL, description TEXT,
  time_ago TEXT, date TEXT NOT NULL, created_at TIMESTAMPTZ DEFAULT NOW()
);
ALTER TABLE public.activity_logs ENABLE ROW LEVEL SECURITY;
CREATE INDEX IF NOT EXISTS idx_logs_user ON public.activity_logs(user_id);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='activity_logs' AND policyname='read') THEN
    CREATE POLICY "read" ON public.activity_logs FOR SELECT USING (auth.uid() = user_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='activity_logs' AND policyname='insert') THEN
    CREATE POLICY "insert" ON public.activity_logs FOR INSERT WITH CHECK (auth.uid() = user_id);
  END IF;
END $$;`;

    case "ApexEnem_progress":
      return `CREATE TABLE IF NOT EXISTS public."ApexEnem_progress" (
  email text PRIMARY KEY, progress jsonb DEFAULT '{}'::jsonb, updated_at timestamptz DEFAULT now()
);
ALTER TABLE public."ApexEnem_progress" ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "all_access" ON public."ApexEnem_progress";
CREATE POLICY "all_access" ON public."ApexEnem_progress"
  USING (auth.jwt() ->> 'email' = email)
  WITH CHECK (auth.jwt() ->> 'email' = email);`;

    case "wallets":
      return `CREATE TABLE IF NOT EXISTS public.wallets (
  user_id UUID REFERENCES auth.users(id) ON DELETE CASCADE PRIMARY KEY,
  plan TEXT NOT NULL DEFAULT 'free',
  coins INTEGER NOT NULL DEFAULT 10,
  refreshed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  weekly_reset_at TEXT,
  history JSONB NOT NULL DEFAULT '[]'::jsonb,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.wallets ENABLE ROW LEVEL SECURITY;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='wallets' AND policyname='read') THEN
    CREATE POLICY "read" ON public.wallets FOR SELECT USING (auth.uid() = user_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='wallets' AND policyname='insert') THEN
    CREATE POLICY "insert" ON public.wallets FOR INSERT WITH CHECK (auth.uid() = user_id);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='public' AND tablename='wallets' AND policyname='update') THEN
    CREATE POLICY "update" ON public.wallets FOR UPDATE USING (auth.uid() = user_id);
  END IF;
END $$;`;

    default:
      return "";
  }
}

// ─── Videoaulas (armazenamento S3: Backblaze B2 agora, Cloudflare R2 depois) ─
// Bucket PRIVADO. Os vídeos estão em HLS com os pedaços criptografados
// (AES-128). Para o aluno logado, o servidor devolve uma playlist com links
// assinados que expiram e entrega a chave por esta API, só para quem está
// logado. Link copiado ou arquivo baixado não toca sem a chave.
// Trocar de provedor = trocar as variáveis VIDEO_S3_* (e reenviar os arquivos).
const R2_ACCOUNT_ID = process.env.R2_ACCOUNT_ID || "";
const VIDEO_S3_ENDPOINT = (process.env.VIDEO_S3_ENDPOINT
  || (R2_ACCOUNT_ID ? `https://${R2_ACCOUNT_ID}.r2.cloudflarestorage.com` : "")).replace(/\/+$/, "");
// B2: a região está no endereço (s3.us-east-005.backblazeb2.com). R2: "auto".
const VIDEO_S3_REGION = process.env.VIDEO_S3_REGION
  || VIDEO_S3_ENDPOINT.match(/s3\.([a-z0-9-]+)\.backblazeb2\.com/)?.[1] || "auto";
const VIDEO_S3_KEY_ID = process.env.VIDEO_S3_KEY_ID || process.env.R2_ACCESS_KEY_ID || "";
const VIDEO_S3_SECRET = process.env.VIDEO_S3_SECRET || process.env.R2_SECRET_ACCESS_KEY || "";
const R2_BUCKET = process.env.VIDEO_S3_BUCKET || process.env.R2_BUCKET || "apexenem-videos";
const R2_LINK_TTL_S = 3 * 3600; // o link de cada pedaço vale 3 h (dá para ver a aula inteira)
let r2Client: AwsClient | null = null;
function r2() {
  if (!r2Client && VIDEO_S3_ENDPOINT && VIDEO_S3_KEY_ID && VIDEO_S3_SECRET) {
    r2Client = new AwsClient({
      accessKeyId: VIDEO_S3_KEY_ID,
      secretAccessKey: VIDEO_S3_SECRET,
      service: "s3",
      region: VIDEO_S3_REGION,
    });
  }
  return r2Client;
}
const r2ObjectUrl = (key: string) =>
  `${VIDEO_S3_ENDPOINT}/${R2_BUCKET}/${key.split("/").map(encodeURIComponent).join("/")}`;

async function r2Presign(key: string, ttl = R2_LINK_TTL_S) {
  const url = new URL(r2ObjectUrl(key));
  url.searchParams.set("X-Amz-Expires", String(ttl));
  const signed = await r2()!.sign(new Request(url, { method: "GET" }), { aws: { signQuery: true } });
  return signed.url;
}
async function r2GetText(key: string) {
  const r = await r2()!.fetch(r2ObjectUrl(key));
  if (!r.ok) throw new Error(`R2 ${r.status}`);
  return r.text();
}

const VIDEO_ID_RE = /^[a-z0-9-]{3,80}$/;
const videoLimiter = distributedRateLimit({ name: "videos", max: 300, windowSec: 3600 });

app.get("/api/videos", async (_req, res) => {
  if (!supabaseAdmin) return res.status(503).json({ error: "Indisponível." });
  const { data, error } = await supabaseAdmin
    .from("video_lessons")
    .select("id, title, area, topic, teacher, duration_s, has_captions, sort")
    .eq("published", true)
    .order("area").order("sort").order("title");
  if (error) return res.status(500).json({ error: "Falha ao listar videoaulas." });
  res.set("Cache-Control", "private, max-age=300");
  return res.json({ videos: data || [] });
});

async function loadVideo(id: string) {
  if (!VIDEO_ID_RE.test(id) || !supabaseAdmin) return null;
  const { data } = await supabaseAdmin
    .from("video_lessons").select("id, hls_prefix, has_captions").eq("id", id).eq("published", true).maybeSingle();
  return data;
}

// Playlist do aluno: troca cada pedaço por um link assinado e aponta a chave para esta API.
app.get("/api/videos/:id/playlist.m3u8", videoLimiter, async (req, res) => {
  if (!r2()) return res.status(503).json({ error: "Videoaulas ainda não configuradas." });
  const video = await loadVideo(req.params.id);
  if (!video) return res.status(404).json({ error: "Videoaula não encontrada." });
  try {
    const playlist = await r2GetText(`${video.hls_prefix}/index.m3u8`);
    const lines = await Promise.all(playlist.split(/\r?\n/).map(async (line) => {
      if (line.startsWith("#EXT-X-KEY")) {
        return line.replace(/URI="[^"]*"/, `URI="/api/videos/${video.id}/key"`);
      }
      if (line && !line.startsWith("#")) return r2Presign(`${video.hls_prefix}/${line.trim()}`);
      return line;
    }));
    res.set("Content-Type", "application/vnd.apple.mpegurl");
    res.set("Cache-Control", "private, no-store");
    return res.send(lines.join("\n"));
  } catch (err: any) {
    console.error("[videos] playlist falhou:", err?.message);
    return res.status(502).json({ error: "Não foi possível carregar a videoaula." });
  }
});

// Chave AES-128 do vídeo (16 bytes). Só sai para quem está logado.
app.get("/api/videos/:id/key", videoLimiter, async (req, res) => {
  if (!supabaseAdmin || !VIDEO_ID_RE.test(req.params.id)) return res.status(404).end();
  const { data } = await supabaseAdmin.from("video_keys").select("key_hex").eq("video_id", req.params.id).maybeSingle();
  if (!data?.key_hex) return res.status(404).end();
  res.set("Content-Type", "application/octet-stream");
  res.set("Cache-Control", "private, no-store");
  return res.send(Buffer.from(data.key_hex, "hex"));
});

// Legenda em WebVTT (português).
app.get("/api/videos/:id/captions.vtt", videoLimiter, async (req, res) => {
  if (!r2()) return res.status(503).end();
  const video = await loadVideo(req.params.id);
  if (!video?.has_captions) return res.status(404).end();
  try {
    const vtt = await r2GetText(`${video.hls_prefix}/pt.vtt`);
    res.set("Content-Type", "text/vtt; charset=utf-8");
    res.set("Cache-Control", "private, max-age=3600");
    return res.send(vtt);
  } catch {
    return res.status(502).end();
  }
});

// ─── LGPD Arts. 15/16: retenção automática via cron do Vercel ────────────────
app.get("/api/retention", async (req, res) => {
  if (!isCronRequest(req)) return res.status(401).json({ error: "unauthorized" });
  if (!supabaseAdmin) return res.json({ status: "supabase_not_configured" });

  const now = new Date();
  const cutoff90d = new Date(now.getTime() - 90 * 86400 * 1000).toISOString();
  const cutoff365d = new Date(now.getTime() - 365 * 86400 * 1000).toISOString();

  const results: Record<string, any> = {};
  try {
    const { count: aiTasks } = await supabaseAdmin
      .from("ai_tasks")
      .delete({ count: "exact" })
      .lt("created_at", cutoff90d);
    results.ai_tasks_deleted = aiTasks ?? 0;
  } catch (e: any) { results.ai_tasks_error = e.message; }

  try {
    const { count: logs } = await supabaseAdmin
      .from("activity_logs")
      .delete({ count: "exact" })
      .lt("created_at", cutoff365d);
    results.activity_logs_deleted = logs ?? 0;
  } catch (e: any) { results.activity_logs_error = e.message; }

  console.log("[retention] cleanup run:", results);
  return res.json({ at: now.toISOString(), ...results });
});

app.get("/api/supabase/keep-alive", async (req, res) => {
  if (!supabaseAdmin) {
    return res.json({ status: "supabase_not_configured" });
  }

  try {
    const { data, error } = await supabaseAdmin
      .from("profiles")
      .select("id", { head: true, count: "exact" })
      .limit(1);

    if (error) {
      console.warn("Supabase keep-alive error:", error.message);
      return res.json({ status: "error" });
    }

    return res.json({ 
      status: "ok", 
      timestamp: new Date().toISOString()
    });
  } catch (err: any) {
    console.error("Supabase keep-alive error:", err.message);
    return res.json({ status: "error" });
  }
});

const RESEND_API_KEY = process.env.RESEND_API_KEY;
const EMAIL_FROM = process.env.EMAIL_FROM || "ApexEnem <onboarding@resend.dev>";

async function sendEmail(to: string, subject: string, html: string): Promise<boolean> {
  if (!RESEND_API_KEY) return false;
  try {
    const r = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: { Authorization: `Bearer ${RESEND_API_KEY}`, "Content-Type": "application/json" },
      body: JSON.stringify({ from: EMAIL_FROM, to: [to], subject, html }),
      signal: AbortSignal.timeout(10000),
    });
    if (!r.ok) {
      console.error("[sendEmail] Resend returned", r.status, (await r.text().catch(() => "")).slice(0, 200));
      return false;
    }
    return true;
  } catch (err: any) {
    console.error("[sendEmail] failed:", err?.message);
    return false;
  }
}

// ─── Painel do Responsável (menores de 18, ECA Digital + LGPD Art. 14) ──────
// Signup de menor dispara e-mail ao responsável com link assinado HMAC;
// link mostra uma página read-only com nome, idade e atividade recente.
function signParentToken(studentId: string): string {
  if (!HMAC_SECRET) throw new Error("HMAC_SECRET não configurado");
  return crypto.createHmac("sha256", HMAC_SECRET).update(`parent:${studentId}`).digest("hex");
}

function verifyParentToken(studentId: string, token: string): boolean {
  try {
    const expected = signParentToken(studentId);
    if (token.length !== expected.length) return false;
    return crypto.timingSafeEqual(Buffer.from(token), Buffer.from(expected));
  } catch { return false; }
}

app.post("/api/send-parental-notice",
  distributedRateLimit({ name: "parental-notice", max: 10, windowSec: 3600 }),
  validateBody(z.object({
    student_id: z.string().uuid(),
    // Os demais campos ainda chegam de clientes antigos, mas são ignorados.
    student_name: z.string().max(200).optional(),
    student_email: z.string().max(320).optional(),
    parent_email: z.string().max(320).optional(),
    birthdate: z.string().max(20).optional(),
  })),
  async (req, res) => {
    const { student_id } = req.body;
    // Antes qualquer pessoa podia disparar este e-mail para qualquer endereço,
    // com qualquer nome. Agora os dados vêm do CADASTRO REAL do aluno: só sai
    // para o responsável que o próprio aluno informou, uma única vez, e só
    // logo após o cadastro.
    if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
    const { data: got, error: getErr } = await supabaseAdmin.auth.admin.getUserById(student_id);
    const u = got?.user;
    const meta: any = u?.user_metadata || {};
    const createdMs = u?.created_at ? new Date(u.created_at).getTime() : 0;
    if (getErr || !u || !meta.parent_email || meta.parent_notice_sent_at || Date.now() - createdMs > 2 * 3600 * 1000) {
      return res.json({ ok: true }); // resposta neutra: não revela nada
    }
    const student_name = String(meta.name || "Estudante").slice(0, 120);
    const student_email = String(u.email || "").toLowerCase();
    const parent_email = String(meta.parent_email).toLowerCase().trim();
    const birthdate = String(meta.birthdate || "").slice(0, 20);
    let token: string;
    try { token = signParentToken(student_id); } catch {
      return res.status(500).json({ error: "Serviço de responsável indisponível." });
    }
    const link = `${getBaseUrl()}/controleparental/${encodeURIComponent(student_id)}`;
    const html = `
<!DOCTYPE html>
<html lang="pt-BR"><body style="margin:0;padding:0;background:#f0eeff;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#1b1b24">
  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="padding:32px 16px">
    <tr><td align="center">
      <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:560px;background:#fff;border-radius:24px;overflow:hidden;box-shadow:0 10px 25px rgba(27,21,116,0.08)">
        <tr><td style="background:linear-gradient(135deg,#1b1574 0%,#3525cd 50%,#712ae2 100%);padding:40px 32px;text-align:center">
          <h1 style="margin:0 0 8px;color:#fff;font-size:24px;font-weight:800">ApexEnem — Aviso ao responsável</h1>
          <p style="margin:0;color:rgba(255,255,255,.9);font-size:14px">Confirmação de cadastro de estudante menor de 18 anos</p>
        </td></tr>
        <tr><td style="padding:40px 32px">
          <p style="margin:0 0 16px;color:#334155;font-size:15px;line-height:1.6">
            Olá! Você está recebendo este e-mail porque <strong>${escapeHtml(student_name)}</strong> (${escapeHtml(student_email)}, nascimento ${escapeHtml(birthdate)}) indicou você como responsável legal durante o cadastro no <strong>ApexEnem</strong>, uma plataforma brasileira de preparação para o ENEM.
          </p>
          <p style="margin:0 0 16px;color:#334155;font-size:15px;line-height:1.6">
            Como exige a <strong>LGPD (Art. 14)</strong> e o <strong>ECA Digital (Lei nº 15.211/2025)</strong>, o cadastro de adolescentes depende da sua autorização expressa. Clique no botão abaixo para acessar o <strong>Painel do Responsável</strong>, onde você pode:
          </p>
          <ul style="margin:0 0 24px;padding-left:20px;color:#475569;font-size:14px;line-height:1.8">
            <li>Ver qual conteúdo o(a) estudante tem acessado</li>
            <li>Acompanhar progresso e horas de estudo</li>
            <li>Pedir a exclusão da conta a qualquer momento (direito ao esquecimento)</li>
            <li>Entrar em contato direto com nossa equipe</li>
          </ul>
          <p style="text-align:center;margin:32px 0"><a href="${link}" style="display:inline-block;padding:14px 36px;background:#2563eb;color:#fff;border-radius:12px;text-decoration:none;font-weight:800;font-size:15px;box-shadow:0 4px 12px rgba(37,99,235,.3)">Acessar painel do responsável</a></p>
          <p style="margin:0 0 12px;color:#64748b;font-size:12px;line-height:1.6">Se preferir, copie e cole este link:</p>
          <p style="margin:0 0 20px;padding:12px;background:#f1f5f9;border-radius:8px;color:#475569;font-size:11px;font-family:'Courier New',monospace;word-break:break-all;line-height:1.5">${escapeHtml(link)}</p>
          <div style="padding:16px;background:#fef3c7;border-left:4px solid #f59e0b;border-radius:8px">
            <p style="margin:0;color:#92400e;font-size:12px;line-height:1.5"><strong>Não autorizou?</strong> Responda a este e-mail ou escreva para apexenem@gmail.com — removemos a conta imediatamente.</p>
          </div>
        </td></tr>
        <tr><td style="padding:24px 32px 32px;background:#f8fafc;border-top:1px solid #e2e8f0">
          <p style="margin:0;color:#94a3b8;font-size:11px;text-align:center">ApexEnem © ${new Date().getFullYear()} — Projeto independente, sem vínculo com INEP/MEC.</p>
        </td></tr>
      </table>
    </td></tr>
  </table>
</body></html>`;
    const sent = await sendEmail(parent_email, "Autorização para cadastro de menor — ApexEnem", html);
    if (sent) {
      await supabaseAdmin.auth.admin.updateUserById(student_id, { user_metadata: { ...meta, parent_notice_sent_at: new Date().toISOString() } }).catch(() => null);
    }
    if (!sent) console.log(`[parental-notice simulated] ${parent_email}: ${link}`);
    return res.json({ ok: true });
  }
);

// ─── Painel do Responsável — Auth próprio ────────────────────────────────────
// O pai cria uma conta separada no mesmo Supabase, mas o email dele PRECISA
// coincidir com algum profiles.parent_email (ou seja, pelo menos um estudante
// menor cadastrou aquele email como responsável durante o signup).

/** Checa se este email está autorizado — algum estudante o tem como parent_email. */
async function parentEmailAutorizado(email: string): Promise<boolean> {
  if (!supabaseAdmin || !email) return false;
  const { data, error } = await supabaseAdmin
    .from("profiles")
    .select("id", { count: "exact", head: true })
    .ilike("parent_email", email.toLowerCase().trim())
    .limit(1);
  if (error) { console.warn("[parent] check error:", error.message); return false; }
  // supabaseAdmin.select(..., {head:true,count:'exact'}) retorna data=[] e count no header
  // Workaround: fazer um select normal pra garantir
  const { data: rows } = await supabaseAdmin
    .from("profiles")
    .select("id")
    .ilike("parent_email", email.toLowerCase().trim())
    .limit(1);
  return !!(rows && rows.length > 0);
}

// Signup separado para pais
app.post("/api/parent/signup",
  distributedRateLimit({ name: "parent-signup", max: 5, windowSec: 3600 }),
  validateBody(z.object({
    email: z.string().email(),
    password: z.string().min(8).max(128),
  })),
  async (req, res) => {
    if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
    const email = req.body.email.toLowerCase().trim();
    const autorizado = await parentEmailAutorizado(email);
    if (!autorizado) {
      return res.status(403).json({
        error: "Este e-mail não está cadastrado como responsável de nenhum estudante no ApexEnem. Peça ao(à) estudante para cadastrar seu e-mail como responsável legal durante o signup.",
      });
    }
    const { error } = await supabaseAdmin.auth.admin.createUser({
      email,
      password: req.body.password,
      email_confirm: true,
      user_metadata: { role: 'parent', created_at: new Date().toISOString() },
    });
    if (error) {
      if (error.message?.includes('already') || error.message?.includes('duplicate')) {
        return res.status(409).json({ error: "Já existe uma conta com esse e-mail. Faça login." });
      }
      console.error("[parent-signup] failed:", error.message);
      return res.status(500).json({ error: "Falha ao criar conta de responsável." });
    }
    return res.json({ ok: true });
  }
);

// Lista os estudantes vinculados a este responsável (via parent_email).
app.get("/api/parent/students", async (req, res) => {
  if (!req.user || !req.userEmail) return res.status(401).json({ error: "Autenticação necessária." });
  if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
  const { data: students, error } = await supabaseAdmin
    .from("profiles")
    .select("id, name, birthdate, serie, target_score, last_login_date, longest_streak, is_minor")
    .ilike("parent_email", req.userEmail);
  if (error) {
    console.error("[parent-students] query failed:", error.message);
    return res.status(500).json({ error: "Erro ao buscar estudantes." });
  }
  const lista = await Promise.all((students || []).map(async (s) => ({ ...s, created_at: await contaCriadaEm(s.id) })));
  return res.json({ students: lista });
});

// simulado_history guarda matéria e porcentagem de acerto.
function simuladosDoPainel(rows: { subject?: string | null; scorePercent?: number | null; created_at: string }[] | null) {
  return (rows || []).map((r) => ({ area: r.subject || "Simulado", percent: r.scorePercent ?? 0, created_at: r.created_at }));
}

// profiles não tem created_at: a data de criação da conta fica no Supabase Auth.
async function contaCriadaEm(userId: string): Promise<string | null> {
  if (!supabaseAdmin) return null;
  try {
    const { data } = await supabaseAdmin.auth.admin.getUserById(userId);
    return data?.user?.created_at ?? null;
  } catch {
    return null;
  }
}

// Dashboard COMPLETO de um estudante específico (verificando ownership por email)
app.get("/api/parent/student/:id", async (req, res) => {
  if (!req.user || !req.userEmail) return res.status(401).json({ error: "Autenticação necessária." });
  if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
  const studentId = req.params.id;

  // Verifica que o email do responsável está vinculado a este estudante
  const { data: student, error: errProfile } = await supabaseAdmin
    .from("profiles")
    .select("id, name, birthdate, parent_email, serie, target_score, last_login_date, longest_streak, target_courses, is_minor, hard_subjects, total_xp")
    .eq("id", studentId)
    .maybeSingle();

  if (errProfile) {
    console.error("[parent-student] query failed:", errProfile.message);
    return res.status(500).json({ error: "Erro ao buscar o estudante." });
  }
  if (!student) return res.status(404).json({ error: "Estudante não encontrado." });
  if (!student.parent_email || student.parent_email.toLowerCase() !== req.userEmail.toLowerCase()) {
    return res.status(403).json({ error: "Você não é o responsável legal deste estudante." });
  }

  const [logsRes, essaysRes, simRes] = await Promise.all([
    supabaseAdmin.from("activity_logs").select("type,title,description,date").eq("user_id", studentId).order("date", { ascending: false }).limit(40),
    supabaseAdmin.from("essay_corrections").select("score,title,created_at,competencies").eq("user_id", studentId).order("created_at", { ascending: false }).limit(20),
    supabaseAdmin.from("simulado_history").select("subject,scorePercent,created_at").eq("user_id", studentId).order("created_at", { ascending: false }).limit(20),
  ]);
  return res.json({
    profile: { ...student, created_at: await contaCriadaEm(studentId) },
    activity: logsRes.data || [],
    essays: essaysRes.data || [],
    simulados: simuladosDoPainel(simRes.data),
  });
});

// Compat: endpoint legado que o botão de reenviar link ainda poderia chamar.
// (O painel oficial agora é /controleparental/[id] + /api/parent/*)
app.get("/api/responsavel/dashboard", async (req, res) => {
  const studentId = String(req.query.s || "");
  const token     = String(req.query.t || "");
  if (!studentId || !token || !verifyParentToken(studentId, token)) {
    return res.status(401).json({ error: "Link inválido ou expirado." });
  }
  if (!supabaseAdmin) return res.status(503).json({ error: "Serviço indisponível." });
  const [profileRes, logsRes, essaysRes, simRes] = await Promise.all([
    supabaseAdmin.from("profiles").select("name,birthdate,parent_email,serie,target_score,last_login_date,longest_streak").eq("id", studentId).maybeSingle(),
    supabaseAdmin.from("activity_logs").select("type,title,date").eq("user_id", studentId).order("date", { ascending: false }).limit(20),
    supabaseAdmin.from("essay_corrections").select("score,title,created_at").eq("user_id", studentId).order("created_at", { ascending: false }).limit(10),
    supabaseAdmin.from("simulado_history").select("subject,scorePercent,created_at").eq("user_id", studentId).order("created_at", { ascending: false }).limit(10),
  ]);
  return res.json({
    profile: profileRes.data ? { ...profileRes.data, created_at: await contaCriadaEm(studentId) } : null,
    activity: logsRes.data || [],
    essays: essaysRes.data || [],
    simulados: simuladosDoPainel(simRes.data),
  });
});

// ─── Password reset com e-mail HTML bonito ───────────────────────────────────
// Usa supabaseAdmin.auth.admin.generateLink({type:'recovery'}) para gerar o
// link oficial do Supabase e envelopa num e-mail HTML customizado via Resend.
// Sempre responde {ok:true} (não revela se o e-mail existe no banco).
app.post("/api/password-reset-request",
  distributedRateLimit({ name: "pwd-reset", max: 5, windowSec: 3600 }),
  validateBody(z.object({ email: z.string().email() })),
  async (req, res) => {
    const { email } = req.body;
    const emailLower = email.toLowerCase().trim();

    if (!supabaseAdmin) {
      return res.json({ ok: true, simulated: true });
    }

    const redirectTo = `${getBaseUrl()}/reset-password`;
    let actionLink: string | null = null;
    try {
      const { data, error } = await supabaseAdmin.auth.admin.generateLink({
        type: "recovery",
        email: emailLower,
        options: { redirectTo },
      });
      if (error) {
        console.warn("[password-reset] generateLink error:", error.message);
      } else {
        actionLink = data?.properties?.action_link || null;
      }
    } catch (err: any) {
      console.warn("[password-reset] generateLink threw:", err?.message);
    }

    if (!actionLink) {
      // user não existe (ou erro silencioso): não revelamos
      return res.json({ ok: true });
    }

    const html = `
<!DOCTYPE html>
<html lang="pt-BR">
<body style="margin:0;padding:0;background:#f0eeff;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#1b1b24">
  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#f0eeff;padding:32px 16px">
    <tr><td align="center">
      <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:520px;background:#ffffff;border-radius:24px;overflow:hidden;box-shadow:0 10px 25px rgba(27,21,116,0.08)">
        <tr><td style="background:linear-gradient(135deg,#1b1574 0%,#3525cd 50%,#712ae2 100%);padding:40px 32px;text-align:center">
          <h1 style="margin:0 0 8px;color:#ffffff;font-size:24px;font-weight:800;letter-spacing:-0.5px">ApexEnem</h1>
          <p style="margin:0;color:rgba(255,255,255,0.9);font-size:14px">Redefinir sua senha</p>
        </td></tr>
        <tr><td style="padding:40px 32px 24px">
          <h2 style="margin:0 0 16px;color:#1b1574;font-size:20px;font-weight:800">Olá! 👋</h2>
          <p style="margin:0 0 16px;color:#334155;font-size:15px;line-height:1.6">
            Recebemos um pedido para redefinir a senha da sua conta no ApexEnem. Se foi você, clique no botão abaixo para escolher uma nova senha:
          </p>
          <p style="text-align:center;margin:32px 0">
            <a href="${actionLink}" style="display:inline-block;padding:14px 36px;background:#2563eb;color:#ffffff;border-radius:12px;text-decoration:none;font-weight:800;font-size:15px;box-shadow:0 4px 12px rgba(37,99,235,0.3)">
              Redefinir minha senha
            </a>
          </p>
          <p style="margin:0 0 16px;color:#64748b;font-size:13px;line-height:1.6">
            Este link expira em 60 minutos e só pode ser usado uma vez. Se não funcionar ao clicar, copie e cole no navegador:
          </p>
          <p style="margin:0 0 24px;padding:12px;background:#f1f5f9;border-radius:8px;color:#475569;font-size:11px;font-family:'Courier New',monospace;word-break:break-all;line-height:1.5">
            ${escapeHtml(actionLink)}
          </p>
          <div style="padding:16px;background:#fef3c7;border-left:4px solid #f59e0b;border-radius:8px;margin:0 0 16px">
            <p style="margin:0;color:#92400e;font-size:12px;line-height:1.5">
              <strong>Não foi você?</strong> Pode ignorar este e-mail — nenhuma alteração será feita na sua conta e seu acesso continua seguro.
            </p>
          </div>
        </td></tr>
        <tr><td style="padding:24px 32px 32px;background:#f8fafc;border-top:1px solid #e2e8f0">
          <p style="margin:0 0 8px;color:#64748b;font-size:12px;text-align:center;line-height:1.5">
            Precisa de ajuda? Envie um e-mail para <a href="mailto:apexenem@gmail.com" style="color:#2563eb;text-decoration:none">apexenem@gmail.com</a>
          </p>
          <p style="margin:0;color:#94a3b8;font-size:11px;text-align:center">
            ApexEnem © ${new Date().getFullYear()} — Plataforma Educacional Adaptativa
          </p>
        </td></tr>
      </table>
      <p style="margin:16px 0 0;color:#94a3b8;font-size:11px;text-align:center">
        Projeto independente, sem vínculo com INEP/MEC. ENEM® é marca registrada do INEP.
      </p>
    </td></tr>
  </table>
</body>
</html>`;

    const sent = await sendEmail(emailLower, "Redefinir sua senha — ApexEnem", html);
    if (!sent) {
      console.log(`[password-reset simulated] ${emailLower}: ${actionLink}`);
    }
    return res.json({ ok: true });
  }
);

app.post("/api/send-confirmation",
  distributedRateLimit({ name: "send-confirmation", max: 5, windowSec: 3600 }),
  validateBody(z.object({ email: z.string().email(), code: z.string().min(4).max(12) })), async (req, res) => {
  const { email, code } = req.body;

  let token: string;
  try {
    token = signToken(email, code);
  } catch (err: any) {
    console.warn("Failed to sign token:", err.message);
    return res.status(500).json({ error: "Erro ao gerar token de confirmação" });
  }

  const confirmLink = `${getBaseUrl()}/api/confirm-email?email=${encodeURIComponent(email)}&code=${encodeURIComponent(code)}&token=${encodeURIComponent(token)}`;

  const html = `
    <div style="font-family:sans-serif;max-width:480px;margin:0 auto;padding:32px;background:#f0eeff;border-radius:16px">
      <h1 style="color:#1b1574;font-size:22px;margin:0 0 12px">Confirmar e-mail — ApexEnem</h1>
      <p style="color:#444;font-size:14px;line-height:1.6">Use o código abaixo para confirmar seu e-mail e ativar sua conta:</p>
      <p style="font-size:32px;font-weight:800;letter-spacing:6px;color:#2563eb;text-align:center;margin:24px 0">${escapeHtml(code)}</p>
      <p style="text-align:center"><a href="${confirmLink}" style="display:inline-block;padding:12px 28px;background:#2563eb;color:#fff;border-radius:12px;text-decoration:none;font-weight:700;font-size:14px">Confirmar e-mail</a></p>
      <p style="color:#888;font-size:12px;line-height:1.6;margin-top:20px">Se você não criou uma conta no ApexEnem, ignore este e-mail.</p>
    </div>`;

  const sent = await sendEmail(email, "Seu código de confirmação — ApexEnem", html);

  if (!sent) {
    console.log(`[SIMULATED] Confirmation code for ${email}: ${code}`);
    return res.json({ sent: true, simulated: true, token, confirmLink });
  }
  return res.json({ sent: true, simulated: false });
});

function escapeHtml(str: string): string {
  return str.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#039;");
}

app.get("/api/confirm-email", (req, res) => {
  const { email, code, token } = req.query;

  if (typeof email !== "string" || typeof code !== "string") {
    return res.status(400).json({ error: "Email e código são obrigatórios" });
  }

  const isHtml = req.headers.accept?.includes("text/html");

  if (token && typeof token === "string") {
    let valid = false;
    try {
      valid = verifyToken(email, code, token);
    } catch {
      valid = false;
    }
    if (valid && isHtml) {
      const safeEmail = escapeHtml(email);
      return res.type("html").send(`
        <!DOCTYPE html>
        <html lang="pt-BR">
        <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>E-mail Confirmado - ApexEnem</title>
        <style>body{font-family:sans-serif;background:#f0eeff;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:16px}
        .card{background:#fff;padding:48px 32px;border-radius:24px;box-shadow:0 4px 24px rgba(0,0,0,.08);text-align:center;max-width:400px}
        .check{width:64px;height:64px;background:#22c55e;border-radius:50%;display:flex;align-items:center;justify-content:center;margin:0 auto 16px;font-size:32px;color:#fff}
        h1{font-size:24px;color:#1b1574;margin:0 0 8px} p{color:#666;font-size:14px;line-height:1.6;margin:0 0 24px}
        .btn{display:inline-block;padding:12px 28px;background:#2563eb;color:#fff;border-radius:12px;text-decoration:none;font-weight:700;font-size:14px}
        </style></head>
        <body><div class="card"><div class="check">✓</div>
        <h1>E-mail Confirmado!</h1><p>Seu e-mail <strong>${safeEmail}</strong> foi verificado com sucesso. Sua conta ApexEnem já está ativa.</p>
        <a class="btn" href="${getBaseUrl()}">Ir para o ApexEnem</a></div></body></html>
      `);
    }
    if (valid) {
      return res.json({ confirmed: true });
    }
    if (isHtml) {
      return res.type("html").send(`
        <!DOCTYPE html>
        <html lang="pt-BR">
        <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Código Inválido - ApexEnem</title>
        <style>body{font-family:sans-serif;background:#f0eeff;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:16px}
        .card{background:#fff;padding:48px 32px;border-radius:24px;box-shadow:0 4px 24px rgba(0,0,0,.08);text-align:center;max-width:400px}
        .x{width:64px;height:64px;background:#ef4444;border-radius:50%;display:flex;align-items:center;justify-content:center;margin:0 auto 16px;font-size:32px;color:#fff}
        h1{font-size:24px;color:#1b1574;margin:0 0 8px} p{color:#666;font-size:14px;line-height:1.6;margin:0 0 8px}
        </style></head>
        <body><div class="card"><div class="x">✕</div>
        <h1>Link Inválido</h1><p>Este link de confirmação é inválido ou expirou. Tente copiar o código manualmente no app.</p></div></body></html>
      `);
    }
    return res.status(400).json({ error: "Token inválido ou expirado" });
  }

  return res.status(400).json({ error: "Token de confirmação não enviado" });
});

const SUBJECT_MAP: Record<string, string> = {
  Matemática: "matematica",
  Humanas: "ciencias-humanas",
  Natureza: "ciencias-natureza",
  Linguagens: "linguagens",
};

app.get("/api/enem-questions", async (req, res) => {
  const subject = (req.query.subject as string) || "Geral";
  const count = Math.max(1, Math.min(50, parseInt(req.query.count as string) || 10));
  const usedIds = (req.query.used as string) || "";

  const years = [2023, 2022, 2021, 2020];
  const allQuestions: any[] = [];
  const BATCH_SIZE = 50;
  const MAX_BATCHES = 4;

  const results = await Promise.allSettled(
    years.flatMap(year =>
      Array.from({ length: MAX_BATCHES }, (_, i) => i * BATCH_SIZE).map(async (offset) => {
        const controller = new AbortController();
        const timeoutId = setTimeout(() => controller.abort(), 8000);
        try {
          const url = `https://api.enem.dev/v1/exams/${year}/questions?limit=${BATCH_SIZE}&offset=${offset}`;
          const response = await fetch(url, { signal: controller.signal });
          if (!response.ok) return [];
          const data = await response.json();
          const questions = data.questions || [];

          return (questions || [])
            .filter((q: any) => q && typeof q === "object")
            .filter((q: any) => {
              if (subject !== "Geral" && q.discipline !== SUBJECT_MAP[subject]) return false;
              const letter = q.correctAlternative;
              if (!letter || !["A","B","C","D","E"].includes(letter)) return false;
              const hasText = q.alternatives?.some((a: any) => a.text?.trim());
              if (!hasText) return false;
              if (usedIds.includes(`enem-${q.year}-${q.index}`)) return false;
              return true;
            })
            .map((q: any) => ({
              id: `enem-${q.year}-${q.index}`,
              statement: ((q.title || `ENEM ${q.year} - Questão ${q.index}`) + "\n\n" + (q.context || "") + "\n" + (q.alternativesIntroduction || "")).trim(),
              options: q.alternatives?.filter((a: any) => a.text).map((a: any) => ({
                letter: a.letter,
                text: a.text || "",
                image: a.image || undefined
              })) || [],
              correctAnswer: q.correctAlternative,
              explanation: `Alternativa correta: ${q.correctAlternative}. ${(q.alternatives?.find((a: any) => a.letter === q.correctAlternative)?.text || q.alternatives?.find((a: any) => a.letter === q.correctAlternative)?.image) || ""}`,
              year: q.year,
              index: q.index,
              image: q.image || undefined,
              imageAlt: q.title || undefined,
            }));
        } catch (err: any) {
          console.warn(`Failed to fetch year ${year} offset ${offset}:`, err.message);
          return [];
        } finally {
          clearTimeout(timeoutId);
        }
      })
    )
  );

  for (const result of results) {
    if (result.status === 'fulfilled') {
      allQuestions.push(...result.value);
    }
  }

  for (let i = allQuestions.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [allQuestions[i], allQuestions[j]] = [allQuestions[j], allQuestions[i]];
  }

  const selected = allQuestions.slice(0, Math.min(count, allQuestions.length));

  if (selected.length === 0) {
    return res.json({ questions: [], error: "Nenhuma questão encontrada para este filtro." });
  }

  res.json({ questions: selected });
});

let statsCache: { at: number; data: any } | null = null;

app.get("/api/stats", async (_req, res) => {
  if (statsCache && Date.now() - statsCache.at < 5 * 60 * 1000) {
    return res.json(statsCache.data);
  }
  const sendStats = (data: any) => {
    statsCache = { at: Date.now(), data };
    return res.json(data);
  };
  let totalUsers = 0;
  let tablesExist = false;
  const regionCounts: Record<string, number> = { Norte: 0, Nordeste: 0, "Centro-Oeste": 0, Sudeste: 0, Sul: 0 };
  const stateCounts: Record<string, number> = {};
  const cityCounts: Record<string, number> = {};

  // Try profiles table first
  if (supabaseAdmin) {
    try {
      const { data, error } = await supabaseAdmin.from("profiles").select("region, state, city");
      if (!error && data) {
        tablesExist = true;
        totalUsers = data.length;
        for (const p of data) {
          if (p.region && regionCounts[p.region] !== undefined) {
            regionCounts[p.region]++;
          }
          if (p.state) {
            stateCounts[p.state] = (stateCounts[p.state] || 0) + 1;
          }
          if (p.city) {
            cityCounts[p.city] = (cityCounts[p.city] || 0) + 1;
          }
        }
        return sendStats({ totalUsers, regionCounts, stateCounts, cityCounts, tablesExist });
      }
    } catch {}
  }

  // Fallback: try GoTrue Admin API to count users with their metadata
  if (supabaseAdmin) {
    try {
      const supabaseUrl = process.env.SUPABASE_URL;
      if (supabaseUrl) {
        const authRes = await fetch(`${supabaseUrl}/auth/v1/admin/users`, {
          headers: {
            "Authorization": `Bearer ${process.env.SUPABASE_SERVICE_ROLE_KEY}`,
            "apikey": process.env.SUPABASE_SERVICE_ROLE_KEY || "",
          }
        });
        if (authRes.ok) {
          const authData = await authRes.json();
          const users = authData.users || [];
          totalUsers = users.length;
          for (const u of users) {
            const meta = u.user_metadata || {};
            const region = meta.region || meta.state || "";
            if (region && regionCounts[region] !== undefined) {
              regionCounts[region]++;
            }
          }
          tablesExist = true;
          return sendStats({ totalUsers, regionCounts, stateCounts, cityCounts, tablesExist });
        }
      }
    } catch {}
  }

  sendStats({ totalUsers, regionCounts, tablesExist });
});

app.post("/api/delete-account",
  distributedRateLimit({ name: "delete-account", max: 3, windowSec: 3600 }),
  validateBody(z.object({ confirm: z.literal("APAGAR MINHA CONTA") })),
  async (req, res) => {
  if (!supabaseAdmin) {
    return res.status(500).json({ error: "Serviço de autenticação indisponível." });
  }

  const userId = req.user?.id;
  if (!userId) {
    return res.status(401).json({ error: "Usuário não autenticado." });
  }

  const tables = ["essay_corrections", "simulado_history", "activity_logs", "profiles"];
  for (const table of tables) {
    const { error } = await supabaseAdmin.from(table).delete().eq(table === "profiles" ? "id" : "user_id", userId);
    if (error) {
      console.error(`delete-account: failed to delete from ${table}:`, error.message);
    }
  }

  const { error } = await supabaseAdmin.auth.admin.deleteUser(userId);
  if (error) {
    console.error("delete-account: failed to delete auth user:", error.message);
    return res.status(500).json({ error: "Erro ao excluir conta." });
  }

  return res.json({ success: true });
});

// ─── LGPD Art. 18: exportação de dados do próprio usuário ────────────────────
app.get("/api/user-data-export",
  distributedRateLimit({ name: "data-export", max: 5, windowSec: 3600 }),
  async (req: any, res) => {
    if (!supabaseAdmin) return res.status(500).json({ error: "Serviço indisponível." });
    const userId = req.user?.id;
    const email = req.userEmail;
    if (!userId) return res.status(401).json({ error: "Não autenticado." });

    const pick = async (table: string, col: string) => {
      try {
        const { data } = await supabaseAdmin.from(table).select("*").eq(col, col === "email" ? email : userId);
        return data || [];
      } catch { return []; }
    };

    const [profile, essays, simulados, logs, questions, wallet] = await Promise.all([
      pick("profiles", "id"),
      pick("essay_corrections", "user_id"),
      pick("simulado_history", "user_id"),
      pick("activity_logs", "user_id"),
      pick("question_responses", "user_id"),
      pick("wallets", "user_id"),
    ]);

    const payload = {
      exported_at: new Date().toISOString(),
      user: { id: userId, email },
      base_legal: "LGPD Art. 18, II (acesso aos dados)",
      profile,
      essay_corrections: essays,
      simulado_history: simulados,
      activity_logs: logs,
      question_responses: questions,
      wallet,
    };
    res.setHeader("Content-Type", "application/json; charset=utf-8");
    res.setHeader("Content-Disposition", `attachment; filename="apexenem-meus-dados-${new Date().toISOString().slice(0,10)}.json"`);
    return res.send(JSON.stringify(payload, null, 2));
  });

// ─── Salas (competição com amigos) ───────────────────────────────────────────
function genRoomCode(): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // sem 0/O/1/I
  let out = "";
  const bytes = crypto.randomBytes(6);
  for (let i = 0; i < 6; i++) out += alphabet[bytes[i] % alphabet.length];
  return out;
}

app.post("/api/salas",
  distributedRateLimit({ name: "sala-create", max: 10, windowSec: 3600 }),
  validateBody(z.object({ name: z.string().trim().min(2).max(60), max_members: z.number().int().min(2).max(50).optional() })),
  async (req, res) => {
    if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
    const { name, max_members } = req.body;
    const code = genRoomCode();
    const { data, error } = await supabaseAdmin.from("salas").insert({
      name, code, owner_id: req.user.id, max_members: max_members || 20
    }).select().single();
    if (error) return res.status(500).json({ error: "Falha ao criar sala." });
    await supabaseAdmin.from("sala_membros").insert({ sala_id: data.id, user_id: req.user.id, xp_sala: 0 });
    return res.json({ sala: data });
  }
);

app.post("/api/salas/join",
  distributedRateLimit({ name: "sala-join", max: 30, windowSec: 3600 }),
  validateBody(z.object({ code: z.string().trim().min(4).max(20) })),
  async (req, res) => {
    if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
    const code = String(req.body.code).toUpperCase();
    const { data: sala } = await supabaseAdmin.from("salas").select("*").eq("code", code).maybeSingle();
    if (!sala) return res.status(404).json({ error: "Código inválido." });
    const { count } = await supabaseAdmin.from("sala_membros").select("*", { count: "exact", head: true }).eq("sala_id", sala.id);
    if ((count || 0) >= sala.max_members) return res.status(409).json({ error: "Sala lotada." });
    const { error } = await supabaseAdmin.from("sala_membros").upsert({ sala_id: sala.id, user_id: req.user.id, xp_sala: 0 });
    if (error) return res.status(500).json({ error: "Falha ao entrar na sala." });
    return res.json({ sala });
  }
);

app.get("/api/salas", async (req, res) => {
  if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
  const { data: mine } = await supabaseAdmin
    .from("sala_membros").select("sala_id, salas:salas(id, name, code, owner_id, created_at)")
    .eq("user_id", req.user.id);
  return res.json({ salas: (mine || []).map((m: any) => m.salas).filter(Boolean) });
});

// Helpers de semana (segunda-feira em UTC)
function weekStartISO(d: Date = new Date()): string {
  const u = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  const dow = u.getUTCDay(); // 0=dom,1=seg,...
  const diff = (dow + 6) % 7;
  u.setUTCDate(u.getUTCDate() - diff);
  return u.toISOString().slice(0, 10);
}

// Reseta métricas semanais do membro se a semana virou
async function resetWeeklyIfNeeded(membro: any): Promise<any> {
  const cur = weekStartISO();
  if (!membro || !membro.week_start || membro.week_start < cur) {
    return { ...membro, week_start: cur, essay_max: 0, xp_week: 0, lessons_week: 0, video_minutes_week: 0 };
  }
  return membro;
}

app.get("/api/salas/:id", async (req, res) => {
  if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
  const salaId = req.params.id;
  const { data: isMember } = await supabaseAdmin
    .from("sala_membros").select("sala_id").eq("sala_id", salaId).eq("user_id", req.user.id).maybeSingle();
  if (!isMember) return res.status(403).json({ error: "Você não é membro desta sala." });
  const { data: sala } = await supabaseAdmin.from("salas").select("*").eq("id", salaId).maybeSingle();
  if (!sala) return res.status(404).json({ error: "Sala não encontrada." });
  const { data: membrosRaw } = await supabaseAdmin
    .from("sala_membros")
    .select("user_id, xp_sala, joined_at, week_start, essay_max, xp_week, lessons_week, video_minutes_week")
    .eq("sala_id", salaId);
  // Força reset de semana lendo (DB trigger também faz, mas no SELECT não dispara — então aplicamos no server)
  const cur = weekStartISO();
  const membros = (membrosRaw || []).map((m: any) => ({
    ...m,
    week_start: m.week_start && m.week_start >= cur ? m.week_start : cur,
    essay_max: m.week_start && m.week_start >= cur ? (m.essay_max || 0) : 0,
    xp_week: m.week_start && m.week_start >= cur ? (m.xp_week || 0) : 0,
    lessons_week: m.week_start && m.week_start >= cur ? (m.lessons_week || 0) : 0,
    video_minutes_week: m.week_start && m.week_start >= cur ? (m.video_minutes_week || 0) : 0,
  }));

  const ids = membros.map((m: any) => m.user_id);
  const { data: profiles } = ids.length
    ? await supabaseAdmin.from("profiles").select("id, name").in("id", ids)
    : { data: [] };
  const nameMap: Record<string, string> = {};
  (profiles || []).forEach((p: any) => { nameMap[p.id] = p.name || 'Estudante'; });

  const build = (sorted: any[]) => sorted.map((m: any, i: number) => ({
    user_id: m.user_id,
    name: nameMap[m.user_id] || 'Estudante',
    xp_sala: m.xp_sala || 0,
    essay_max: m.essay_max || 0,
    xp_week: m.xp_week || 0,
    lessons_week: m.lessons_week || 0,
    video_minutes_week: m.video_minutes_week || 0,
    position: i + 1,
    is_me: m.user_id === req.user.id,
  }));

  // Ranking principal: total XP (acumulado desde que entrou), igual antes
  const rankingTotal = build([...membros].sort((a, b) => (b.xp_sala || 0) - (a.xp_sala || 0)));

  // Categorias semanais
  const weekly = {
    essay: build([...membros].sort((a, b) => (b.essay_max || 0) - (a.essay_max || 0))),
    xp: build([...membros].sort((a, b) => (b.xp_week || 0) - (a.xp_week || 0))),
    lessons: build([...membros].sort((a, b) => (b.lessons_week || 0) - (a.lessons_week || 0))),
    video: build([...membros].sort((a, b) => (b.video_minutes_week || 0) - (a.video_minutes_week || 0))),
  };

  return res.json({ sala, ranking: rankingTotal, weekly, week_start: cur });
});

app.post("/api/salas/:id/xp",
  distributedRateLimit({ name: "sala-xp", max: 300, windowSec: 3600 }),
  validateBody(z.object({ delta: z.number().int().min(1).max(1000) })),
  async (req, res) => {
    if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
    const salaId = req.params.id;
    const { data: cur } = await supabaseAdmin
      .from("sala_membros").select("*").eq("sala_id", salaId).eq("user_id", req.user.id).maybeSingle();
    if (!cur) return res.status(403).json({ error: "Você não é membro desta sala." });
    const resetado = await resetWeeklyIfNeeded(cur);
    const novoTotal = (resetado.xp_sala || 0) + req.body.delta;
    const novoSemana = (resetado.xp_week || 0) + req.body.delta;
    await supabaseAdmin.from("sala_membros").update({
      xp_sala: novoTotal,
      xp_week: novoSemana,
      week_start: resetado.week_start,
      essay_max: resetado.essay_max,
      lessons_week: resetado.lessons_week,
      video_minutes_week: resetado.video_minutes_week,
    }).eq("sala_id", salaId).eq("user_id", req.user.id);
    return res.json({ xp_sala: novoTotal, xp_week: novoSemana });
  }
);

// Tracking semanal multi-categoria. Chamado por frontend após cada evento
// relevante (redação corrigida, aula lida, vídeo assistido). Atualiza TODAS as
// salas em que o aluno é membro.
app.post("/api/salas/track",
  distributedRateLimit({ name: "sala-track", max: 500, windowSec: 3600 }),
  validateBody(z.object({
    kind: z.enum(['essay', 'lesson', 'video_minutes', 'xp']),
    value: z.number().int().min(0).max(10000),
  })),
  async (req, res) => {
    if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
    const { kind, value } = req.body;
    const { data: membros } = await supabaseAdmin
      .from("sala_membros").select("*").eq("user_id", req.user.id);
    if (!membros || membros.length === 0) return res.json({ ok: true, updated: 0 });

    const atualizados = await Promise.all(membros.map(async (m: any) => {
      const resetado = await resetWeeklyIfNeeded(m);
      const update: any = {
        week_start: resetado.week_start,
        xp_sala: resetado.xp_sala || 0,
        xp_week: resetado.xp_week || 0,
        essay_max: resetado.essay_max || 0,
        lessons_week: resetado.lessons_week || 0,
        video_minutes_week: resetado.video_minutes_week || 0,
      };
      if (kind === 'essay') {
        // Guarda a MAIOR nota de redação da semana
        update.essay_max = Math.max(update.essay_max, value);
      } else if (kind === 'lesson') {
        update.lessons_week = update.lessons_week + Math.max(1, value || 1);
      } else if (kind === 'video_minutes') {
        update.video_minutes_week = update.video_minutes_week + value;
      } else if (kind === 'xp') {
        update.xp_week = update.xp_week + value;
        update.xp_sala = update.xp_sala + value;
      }
      await supabaseAdmin.from("sala_membros").update(update)
        .eq("sala_id", m.sala_id).eq("user_id", req.user.id);
      return m.sala_id;
    }));
    return res.json({ ok: true, updated: atualizados.length });
  }
);

app.delete("/api/salas/:id/leave", async (req, res) => {
  if (!supabaseAdmin || !req.user) return res.status(401).json({ error: "Autenticação necessária." });
  await supabaseAdmin.from("sala_membros").delete().eq("sala_id", req.params.id).eq("user_id", req.user.id);
  return res.json({ ok: true });
});

// ─── Denúncia extrajudicial (ECA Digital Lei 15.211/2025) ────────────────────
app.post("/api/denuncia",
  distributedRateLimit({ name: "denuncia", max: 10, windowSec: 3600 }),
  validateBody(z.object({
    categoria: z.string().min(2).max(60),
    descricao: z.string().trim().min(20).max(5000),
    url: z.string().max(500).optional().default(""),
    contato: z.string().max(200).optional().default(""),
  })),
  async (req, res) => {
    const { categoria, descricao, url, contato } = req.body;
    const ip = (req.headers["x-forwarded-for"] as string || req.ip || "").split(",")[0].trim();
    const payload = {
      categoria,
      descricao,
      url_conteudo: url || null,
      contato: contato || null,
      ip_hash: ip ? crypto.createHash("sha256").update(ip).digest("hex").slice(0, 16) : null,
      user_id: req.user?.id || null,
      created_at: new Date().toISOString(),
    };
    if (supabaseAdmin) {
      const { error } = await supabaseAdmin.from("denuncias").insert(payload);
      if (error) console.warn("[denuncia] insert failed:", error.message);
    } else {
      console.log("[denuncia]", JSON.stringify(payload));
    }
    return res.json({ ok: true });
  }
);

app.get("/api/credentials-status", (req, res) => {
  res.json({
    openRouter: !!process.env.RENDER_PROCESS_URL,
    supabase: !!(process.env.SUPABASE_URL && process.env.SUPABASE_ANON_KEY),
    supabaseAdmin: !!(process.env.SUPABASE_URL && process.env.SUPABASE_SERVICE_ROLE_KEY),
    gemini: false
  });
});


if (!process.env.VERCEL) {
  async function startServer() {
    if (process.env.NODE_ENV !== "production") {
      const { createServer: createViteServer } = await import("vite");
      const vite = await createViteServer({
        server: { middlewareMode: true },
        appType: "spa",
      });
      app.use(vite.middlewares);
    } else {
      const distPath = path.join(process.cwd(), "dist");
      app.use(express.static(distPath));
      app.get("*", (req, res) => {
        res.sendFile(path.join(distPath, "index.html"));
      });
    }

    app.listen(PORT, "0.0.0.0", () => {
      console.log(`Server running on port ${PORT}`);
    });
  }

  startServer().catch((err) => {
    console.error("Failed to start server:", err?.message || err);
    process.exit(1);
  });
}

app.use((err: any, req: express.Request, res: express.Response, next: express.NextFunction) => {
  console.error("Unhandled error:", err?.message || err);
  res.status(500).json({ error: "Erro interno do servidor" });
});

export default app;
