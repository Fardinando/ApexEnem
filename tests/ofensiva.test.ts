import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

// Perfil "no banco" e o que foi gravado, controlados por cada teste.
let perfil: { streak: number; longest_streak: number; last_login_date: string | null } | null = null;
let gravado: Record<string, unknown> | null = null;
let leituras = 0;

vi.mock('../src/lib/supabase', () => ({
  supabase: {
    auth: { getSession: async () => ({ data: { session: { user: { id: 'u1' } } } }) },
    from: () => ({
      select: () => ({ eq: () => ({ maybeSingle: async () => { leituras++; return { data: perfil, error: null }; } }) }),
      update: (v: Record<string, unknown>) => ({ eq: async () => { gravado = v; return { error: null }; } }),
    }),
  },
}));

// 14/12/2026 às 22h no horário local: em UTC já seria dia 15 (a virada tem que ser a local).
const AGORA = new Date(2026, 11, 14, 22, 0, 0);

async function carregar() {
  vi.resetModules(); // zera o "já contou hoje" guardado no módulo
  return import('../src/lib/ofensiva');
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(AGORA);
  perfil = null; gravado = null; leituras = 0;
  vi.stubGlobal('window', { dispatchEvent: vi.fn() });
  vi.stubGlobal('CustomEvent', class { constructor(public type: string, public init?: unknown) {} });
});
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe('ofensivaAtual', () => {
  it('usa a data local, não a UTC', async () => {
    const { diaLocal } = await carregar();
    expect(diaLocal()).toBe('2026-12-14');
  });
  it('vale se o último estudo foi hoje ou ontem', async () => {
    const { ofensivaAtual } = await carregar();
    expect(ofensivaAtual(5, '2026-12-14')).toBe(5);
    expect(ofensivaAtual(5, '2026-12-13')).toBe(5);
  });
  it('quebra (0) se passou mais de um dia sem estudo', async () => {
    const { ofensivaAtual } = await carregar();
    expect(ofensivaAtual(5, '2026-12-12')).toBe(0);
    expect(ofensivaAtual(5, null)).toBe(0);
  });
});

describe('registrarEstudo', () => {
  it('estudou ontem: soma 1 e atualiza o recorde', async () => {
    perfil = { streak: 4, longest_streak: 4, last_login_date: '2026-12-13' };
    const { registrarEstudo } = await carregar();
    await registrarEstudo();
    expect(gravado).toEqual({ streak: 5, longest_streak: 5, last_login_date: '2026-12-14' });
  });
  it('ficou mais de um dia sem estudar: recomeça em 1, mantém o recorde', async () => {
    perfil = { streak: 9, longest_streak: 12, last_login_date: '2026-12-10' };
    const { registrarEstudo } = await carregar();
    await registrarEstudo();
    expect(gravado).toEqual({ streak: 1, longest_streak: 12, last_login_date: '2026-12-14' });
  });
  it('já estudou hoje (ex.: no app Android): não grava nada', async () => {
    perfil = { streak: 3, longest_streak: 7, last_login_date: '2026-12-14' };
    const { registrarEstudo } = await carregar();
    await registrarEstudo();
    expect(gravado).toBeNull();
  });
  it('conta nova (último dia = hoje, ofensiva 0): primeiro estudo vale 1', async () => {
    perfil = { streak: 0, longest_streak: 0, last_login_date: '2026-12-14' };
    const { registrarEstudo } = await carregar();
    await registrarEstudo();
    expect(gravado).toEqual({ streak: 1, longest_streak: 1, last_login_date: '2026-12-14' });
  });
  it('conta nova mostra 0 antes de estudar', async () => {
    const { ofensivaAtual } = await carregar();
    expect(ofensivaAtual(0, '2026-12-14')).toBe(0);
  });
  it('conta uma vez por dia, mesmo com várias ações', async () => {
    perfil = { streak: 1, longest_streak: 1, last_login_date: '2026-12-13' };
    const { registrarEstudo } = await carregar();
    await registrarEstudo();
    await registrarEstudo();
    await registrarEstudo();
    expect(leituras).toBe(1);
  });
});
