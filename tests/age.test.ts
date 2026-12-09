import { describe, it, expect } from 'vitest';
import { ageFromIsoDate } from '../src/lib/age';

describe('ageFromIsoDate', () => {
  const today = new Date(2026, 11, 9); // 9/12/2026, horário local

  it('faz aniversário hoje: conta o ano completo (antes dava um a menos)', () => {
    expect(ageFromIsoDate('2013-12-09', today)).toBe(13);
  });
  it('aniversário amanhã: ainda não completou', () => {
    expect(ageFromIsoDate('2013-12-10', today)).toBe(12);
  });
  it('maior de idade', () => {
    expect(ageFromIsoDate('2008-12-09', today)).toBe(18);
    expect(ageFromIsoDate('2008-12-10', today)).toBe(17);
  });
  it('entrada inválida', () => {
    expect(ageFromIsoDate('', today)).toBeNull();
    expect(ageFromIsoDate('09/12/2010', today)).toBeNull();
    expect(ageFromIsoDate('2010-13-01', today)).toBeNull();
  });
});
