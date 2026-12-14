import { describe, expect, it } from 'vitest';
import { nomeDaAula } from '../src/lib/videoaulas';

const n = (title: string, topic: string | null) => nomeDaAula({ title, topic });

describe('nomeDaAula', () => {
  it('tira a pasta do assunto e o "Questoes ENEM"', () => {
    expect(n('Questão 003 - Questoes ENEM - Matematica Geral', 'Matemática Geral')).toBe('Questão 003');
    expect(n('Aula 01 - Funcao de Primeiro Grau', 'Função do 1º Grau')).toBe('Aula 01');
  });
  it('mantém o que diferencia a aula', () => {
    expect(n('Questão 136 - Prova Amarela - Questoes ENEM - Matematica Geral', 'Matemática Geral')).toBe('Questão 136 · Prova Amarela');
    expect(n('Dúvida 24 - Análise Combinatória - Lista Extra - Analise Combinatoria', 'Análise Combinatória')).toBe('Dúvida 24 · Lista Extra');
  });
  it('limpa número solto e nome de arquivo do WhatsApp', () => {
    expect(n('01 - Conjuntos - Aula 01 - Conjuntos', 'Conjuntos')).toBe('Aula 01');
    expect(n('VID-20200419-WA0012 - Radiciacao e Potenciacao', 'Radiciação e Potenciação')).toBe('Aula gravada em 19/04/2020');
  });
  it('põe a primeira letra maiúscula e funciona sem assunto', () => {
    expect(n('bota e tira parte 01 - Conjuntos', 'Conjuntos')).toBe('Bota e tira parte 01');
    expect(n('xvertice', null)).toBe('Xvertice');
  });
});
