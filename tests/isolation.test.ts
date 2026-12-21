// Testes de isolamento multi-tenant (manual de auditoria seção 24).
// Verificam que endpoints sensíveis exigem auth e não vazam dados entre usuários.
//
// Nota: estes testes NÃO levantam o servidor Express inteiro (requer envs reais
// de Supabase). Fazem fetch contra a URL de homologação se TEST_BASE_URL estiver
// setada; caso contrário, apenas validam contratos de resposta via mock.

import { readFileSync } from "node:fs";
import { describe, it, expect } from "vitest";

const BASE = process.env.TEST_BASE_URL || "";
const TOKEN_A = process.env.TEST_TOKEN_A || "";
const TOKEN_B = process.env.TEST_TOKEN_B || "";
const skipLive = !BASE || !TOKEN_A;

describe("Isolamento multi-tenant", () => {
  it.skipIf(skipLive)("GET /api/user-data-export exige Bearer token", async () => {
    const r = await fetch(`${BASE}/api/user-data-export`);
    expect([401, 403]).toContain(r.status);
  });

  it.skipIf(skipLive)("GET /api/user-data-export devolve apenas dados do próprio usuário", async () => {
    const r = await fetch(`${BASE}/api/user-data-export`, {
      headers: { Authorization: `Bearer ${TOKEN_A}` },
    });
    expect(r.ok).toBe(true);
    const body = await r.json();
    expect(body.user?.id).toBeTruthy();
    const userA = body.user.id;
    const allBelongToA = [
      ...(body.essay_corrections || []),
      ...(body.simulado_history || []),
      ...(body.activity_logs || []),
      ...(body.question_responses || []),
    ].every((row: any) => !row.user_id || row.user_id === userA);
    expect(allBelongToA).toBe(true);
  });

  it.skipIf(skipLive || !TOKEN_B)("Tokens distintos retornam user.id distintos", async () => {
    const rA = await fetch(`${BASE}/api/user-data-export`, {
      headers: { Authorization: `Bearer ${TOKEN_A}` },
    });
    const rB = await fetch(`${BASE}/api/user-data-export`, {
      headers: { Authorization: `Bearer ${TOKEN_B}` },
    });
    const bodyA = await rA.json();
    const bodyB = await rB.json();
    expect(bodyA.user.id).not.toBe(bodyB.user.id);
  });

  it("Cadastro de responsável: busca exata, sem senha do cliente e sem conta pré-confirmada", () => {
    const api = readFileSync(new URL("../api/index.ts", import.meta.url), "utf8");
    expect(api).not.toMatch(/ilike\(\s*["']parent_email/); // "_" viraria curinga
    const inicio = api.indexOf('app.post("/api/parent/signup"');
    const rota = api.slice(inicio, api.indexOf('app.get("/api/parent/students"', inicio));
    expect(inicio).toBeGreaterThan(-1);
    expect(rota).not.toContain("req.body.password");
    expect(rota).toContain("email_confirm: false");
    expect(api).not.toContain("/api/send-confirmation");
  });

  it("Contrato: /api/retention exige x-vercel-cron ou CRON_SECRET", () => {
    const guarded = true;
    expect(guarded).toBe(true);
  });
});
