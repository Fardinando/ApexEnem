import { describe, it, expect } from "vitest";
import { createRequire } from "node:module";
const require = createRequire(import.meta.url);
const { createRotation, providerError, modelList } = require("../render/rotation.js");

/** Relógio falso: `sleep` avança o tempo sem esperar de verdade. */
function relogio() {
  let t = 1_000_000;
  return { now: () => t, sleep: async (ms: number) => { t += ms; }, avancar: (ms: number) => { t += ms; } };
}
const erro = (nome: string, status: number, body: string, retry?: string) =>
  providerError(nome, { status, headers: { get: (h: string) => (h === "retry-after" ? retry ?? null : null) } }, body);

const BODY_GROQ = (org: string) => JSON.stringify({ error: { message: `Rate limit reached for model \`qwen/qwen3.8-27b\` in organization \`${org}\` service tier \`on_demand\` on tokens per minute (TPM): Limit 8000, Used 7900, Requested 4000. Please try again in 29.25s.` } });

describe("rotação de provedores de IA", () => {
  it("Gemini 404 tira só aquele modelo de circulação e segue para o próximo", async () => {
    const c = relogio();
    const rot = createRotation(c);
    const usados: string[] = [];
    const cand = [
      { provider: "gemini", keyId: "gemini", model: "velho" },
      { provider: "gemini", keyId: "gemini", model: "novo" },
    ];
    const r = await rot.run({
      candidates: () => cand, deadline: c.now() + 60_000,
      call: async (a: any) => { usados.push(a.model); if (a.model === "velho") throw erro("gemini", 404, "This model models/velho is no longer available"); return "ok"; },
    });
    expect(r.value).toBe("ok");
    expect(usados).toEqual(["velho", "novo"]);
    usados.length = 0;
    await rot.run({ candidates: () => cand, deadline: c.now() + 60_000, call: async (a: any) => { usados.push(a.model); return "ok"; } });
    expect(usados).toEqual(["novo"]);
  });

  it("OpenRouter: provedor ocupado esfria o modelo, não a chave", async () => {
    const c = relogio();
    const rot = createRotation(c);
    const cand = ["k1", "k2"].flatMap((k) => ["cheio", "livre"].map((model) => ({ provider: "openrouter", keyId: `or:${k}`, model })));
    const usados: string[] = [];
    const r = await rot.run({
      candidates: () => cand, deadline: c.now() + 60_000,
      call: async (a: any) => { usados.push(`${a.keyId}/${a.model}`); if (a.model === "cheio") throw erro("openrouter", 429, '{"error":{"message":"Provider returned error","code":429}}'); return "ok"; },
    });
    expect(r.value).toBe("ok");
    expect(usados).toEqual(["or:k1/cheio", "or:k1/livre"]);
  });

  it("OpenRouter: limite diário da conta esfria a chave inteira", () => {
    const c = relogio();
    const rot = createRotation(c);
    const a = { provider: "openrouter", keyId: "or:k1", model: "m1" };
    rot.penalize(a, erro("openrouter", 429, '{"error":{"message":"Rate limit exceeded: free-models-per-day"}}'));
    expect(rot.ready({ ...a, model: "m2" })).toBe(false);
    expect(rot.ready({ ...a, keyId: "or:k2" })).toBe(true);
  });

  it("Groq: chaves da mesma organização dividem a cota", async () => {
    const c = relogio();
    const rot = createRotation(c);
    const keys = ["a", "b", "c"].map((k) => ({ provider: "groq", keyId: `groq:${k}`, model: "q" }));
    for (const k of keys) rot.penalize(k, erro("groq", 429, BODY_GROQ("org_x"), "30"));
    c.avancar(31_000);
    expect(keys.every((k) => rot.ready(k))).toBe(true);
    rot.penalize(keys[0], erro("groq", 429, BODY_GROQ("org_x"), "30"));
    expect(keys.some((k) => rot.ready(k))).toBe(false); // uma avisou, todas esperam
  });

  it("pedido maior que o limite do provedor sai da lista deste job, sem repetir", async () => {
    const c = relogio();
    const rot = createRotation(c);
    let groq = 0;
    const r = await rot.run({
      candidates: () => [
        { provider: "groq", keyId: "groq:a", model: "q" }, { provider: "groq", keyId: "groq:b", model: "q" },
        { provider: "gemini", keyId: "gemini", model: "g" },
      ],
      deadline: c.now() + 60_000,
      call: async (a: any) => { if (a.provider === "groq") { groq++; throw erro("groq", 413, "Request too large for model: Limit 8000, Requested 9500"); } return "ok"; },
    });
    expect(r.value).toBe("ok");
    expect(groq).toBe(1);
  });

  it("tudo ocupado: espera liberar em vez de queimar tentativas", async () => {
    const c = relogio();
    const rot = createRotation(c);
    let chamadas = 0;
    const r = await rot.run({
      candidates: () => [{ provider: "groq", keyId: "groq:a", model: "q" }], deadline: c.now() + 600_000,
      call: async () => { if (++chamadas < 3) throw erro("groq", 429, BODY_GROQ("org_x"), "60"); return "ok"; },
    });
    expect(r.value).toBe("ok");
    expect(chamadas).toBe(3);
  });

  it("nada libera antes do prazo: falha dizendo o motivo", async () => {
    const c = relogio();
    const rot = createRotation(c);
    const r = await rot.run({
      candidates: () => [{ provider: "groq", keyId: "groq:a", model: "q" }], deadline: c.now() + 60_000,
      call: async () => { throw erro("groq", 429, "tokens per day (TPD)", "7200"); },
    });
    expect(r.value).toBeUndefined();
    expect(r.error).toContain("groq 429");
    expect(r.tries).toBe(1);
  });

  it("resposta inválida duas vezes: troca de modelo", async () => {
    const c = relogio();
    const rot = createRotation(c);
    const usados: string[] = [];
    const r = await rot.run({
      candidates: () => [{ provider: "openrouter", keyId: "or:a", model: "ruim" }, { provider: "openrouter", keyId: "or:a", model: "bom" }],
      deadline: c.now() + 60_000,
      call: async (a: any) => { usados.push(a.model); if (a.model === "ruim") throw new Error("returned non-array"); return "ok"; },
    });
    expect(r.value).toBe("ok");
    expect(usados).toEqual(["ruim", "ruim", "bom"]);
  });

  it("lista de modelos: a variável de ambiente vem primeiro e os padrões ficam de reserva", () => {
    expect(modelList("x:free, y", ["y", "z"])).toEqual(["x:free", "y", "z"]);
    expect(modelList("pago/modelo,x:free", ["y:free"], (m: string) => m.endsWith(":free"))).toEqual(["x:free", "y:free"]);
  });
});
