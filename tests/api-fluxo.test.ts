// Sobe a API de verdade com Supabase e serviço de IA simulados: confere cobrança,
// histórico, 2FA e formulários sem tocar em nada real.
import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import type { AddressInfo } from "node:net";
import type { Server } from "node:http";

const DB = "https://banco.test", IA = "https://ia.test";
const ALUNO = "11111111-1111-4111-8111-111111111111", OUTRO = "22222222-2222-4222-8222-222222222222";
const tokenDe = (sub: string, aal = "aal1") => `x.${Buffer.from(JSON.stringify({ sub, aal })).toString("base64url")}.y`;
const redacao = { competencies: [1, 2, 3, 4, 5].map((id) => ({ id, score: 160, feedback: "bom" })), generalFeedback: "ok", strengths: ["a"], weaknesses: ["b"] };

let jobs: Record<string, any>, rpcs: [string, any][], gravados: Record<string, any[]>, fatores: any[], semSaldo: boolean, iaStatus: number, falhaTabela: string;
let server: Server, base = "";
const realFetch = globalThis.fetch;
const json = (body: any, status = 200) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

async function fakeFetch(input: any, init: any = {}): Promise<Response> {
  const url = new URL(String(input?.url || input));
  if (url.hostname === "127.0.0.1") return realFetch(input, init);
  const method = init.method || "GET", body = init.body ? JSON.parse(init.body) : null;
  if (url.origin === IA) return url.pathname.startsWith("/api/process") ? json({}, iaStatus) : json({ status: "processing" });
  if (url.origin !== DB) return json({}, 404);
  if (url.pathname === "/auth/v1/user") {
    const sub = JSON.parse(Buffer.from(new Headers(init.headers).get("authorization")!.split(".")[1], "base64url").toString()).sub;
    return json({ id: sub, email: "aluno@teste.dev", factors: fatores });
  }
  const table = url.pathname.replace("/rest/v1/", "");
  if (table.startsWith("rpc/")) {
    rpcs.push([table.slice(4), body]);
    return json(table === "rpc/ai_reserve" ? !semSaldo : table === "rpc/track_progress" ? { added: 5, total_xp: 5 } : null);
  }
  if (table === falhaTabela) return json({ message: "falhou" }, 500);
  if (table === "ai_batch_jobs") {
    const cura = url.searchParams.get("cura")?.replace("eq.", "") || "";
    if (method === "POST") { jobs[body.cura] = { status: "pending", ...body }; return json(null, 201); }
    const job = jobs[cura], hit = job && (!url.searchParams.has("status") || job.status === "pending");
    if (method === "PATCH" && hit) Object.assign(job, body);
    return json(hit ? [job] : []);
  }
  if (method === "POST") { (gravados[table] ||= []).push(body); return json(null, 201); }
  return json([]);
}

const call = async (path: string, opts: { body?: any; token?: string; key?: string } = {}) => {
  const r = await realFetch(base + path, {
    method: opts.body ? "POST" : "GET",
    headers: { "content-type": "application/json", ...(opts.token ? { authorization: `Bearer ${opts.token}` } : {}), ...(opts.key ? { "x-internal-key": opts.key } : {}) },
    body: opts.body ? JSON.stringify(opts.body) : undefined,
  });
  return { status: r.status, body: await r.json() };
};
const nomes = () => rpcs.map(([n]) => n);

beforeAll(async () => {
  Object.assign(process.env, { VERCEL: "1", SUPABASE_URL: DB, SUPABASE_ANON_KEY: "anon", SUPABASE_SERVICE_ROLE_KEY: "service", RENDER_PROCESS_URL: IA, INTERNAL_API_KEY: "chave-teste", RESEND_API_KEY: "" });
  vi.stubGlobal("fetch", fakeFetch);
  const { default: app } = await import("../api/index");
  server = await new Promise<Server>((ok) => { const s = app.listen(0, "127.0.0.1", () => ok(s)); });
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
}, 30000);
afterAll(() => { server?.close(); vi.unstubAllGlobals(); });
beforeEach(() => { jobs = {}; rpcs = []; gravados = {}; fatores = []; semSaldo = false; iaStatus = 200; falhaTabela = ""; });

describe("Correção de redação", () => {
  const pedir = () => call("/api/correct", { token: tokenDe(ALUNO), body: { title: "Tema", text: "Uma redação de teste sobre educação.", serverSave: true } });

  it("reserva, entrega pelo callback, cobra uma vez e grava no histórico", async () => {
    const { body } = await pedir();
    expect(body.pending).toBe(true);
    expect(nomes()).toEqual(["ai_reserve"]);
    expect(rpcs[0][1].p_cost_each).toBe(13);

    const aviso = { cura: body.cura, status: "done", result: JSON.stringify(redacao) };
    expect((await call("/api/ai-callback", { key: "chave-teste", body: aviso })).status).toBe(200);
    await call("/api/ai-callback", { key: "chave-teste", body: aviso }); // aviso repetido
    expect(nomes().filter((n) => n === "ai_settle")).toHaveLength(1);
    expect(gravados.essay_corrections).toHaveLength(1);
    expect(gravados.essay_corrections[0]).toMatchObject({ id: `cor-${body.cura}`, user_id: ALUNO, score: 800, general_feedback: "ok" });

    const status = await call(`/api/ai-task/${body.cura}`, { token: tokenDe(ALUNO) });
    expect(JSON.parse(status.body.result).score).toBe(800);
    expect((await call(`/api/ai-task/${body.cura}`, { token: tokenDe(OUTRO) })).body.status).toBe("error");
  });

  it("resposta inútil da IA devolve as moedas", async () => {
    const { body } = await pedir();
    await call("/api/ai-callback", { key: "chave-teste", body: { cura: body.cura, status: "done", result: "não sei corrigir" } });
    expect(nomes()).toEqual(["ai_reserve", "ai_cancel"]);
    expect(gravados.essay_corrections).toBeUndefined();
  });

  it("serviço de IA lotado: cancela a reserva e avisa", async () => {
    iaStatus = 429;
    const r = await pedir();
    expect(r.status).toBe(503);
    expect(r.body.error).toMatch(/lotado/);
    expect(nomes()).toEqual(["ai_reserve", "ai_cancel"]);
  });

  it("sem saldo não envia; foto sem texto não vira nota inventada", async () => {
    semSaldo = true;
    expect((await pedir()).status).toBe(402);
    expect(Object.keys(jobs)).toHaveLength(0);
    const foto = await call("/api/correct", { token: tokenDe(ALUNO), body: { imageBase64: "abc" } });
    expect(foto.status).toBe(400);
    expect(foto.body.error).toMatch(/foto ainda não/);
  });

  it("callback sem a chave interna é recusado", async () => {
    expect((await call("/api/ai-callback", { body: { cura: "x", status: "done" } })).status).toBe(401);
  });
});

describe("Moedas nas IAs do Aprendizado", () => {
  it.each([
    ["/api/lesson-v2", { area: "Matemática" }, 7],
    ["/api/chapter-lesson", { subject: "Matemática", chapterTitle: "Funções" }, 7],
    ["/api/questoes-ai", { area: "Natureza" }, 3],
    ["/api/pratica-questoes", { area: "Humanas", topic: "República" }, 3],
    ["/api/simulado-explanation", { questions: [{ id: "q", statement: "s", correctAnswer: "A" }] }, 3],
  ])("%s cobra", async (rota, body, custo) => {
    const r = await call(rota, { token: tokenDe(ALUNO), body });
    expect(r.body.pending).toBe(true);
    expect(rpcs[0][0]).toBe("ai_reserve");
    expect(rpcs[0][1].p_cost_each).toBe(custo);
  });
});

describe("Segurança e formulários", () => {
  it("2FA ativo: sem o código a API recusa, com o código libera", async () => {
    fatores = [{ id: "f", status: "verified" }];
    const body = { kind: "xp", value: 5 };
    const sem = await call("/api/salas/track", { token: tokenDe(ALUNO), body });
    expect(sem.status).toBe(403);
    expect(sem.body.mfaRequired).toBe(true);
    expect((await call("/api/salas/track", { token: tokenDe(ALUNO, "aal2"), body })).body.total_xp).toBe(5);
  });

  it("não diz que enviou quando a mensagem se perdeu", async () => {
    const body = { name: "Ana", email: "ana@teste.dev", message: "Uma mensagem de teste." };
    expect((await call("/api/contact", { body })).status).toBe(200);
    falhaTabela = "contact_messages";
    expect((await call("/api/contact", { body })).status).toBe(503);
    falhaTabela = "denuncias";
    expect((await call("/api/denuncia", { body: { categoria: "outro", descricao: "Descrição longa o suficiente." } })).status).toBe(503);
  });
});
