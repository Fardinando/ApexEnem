-- 2026-12-14: ofensiva começa em 0; videoaulas com professor, progresso e sem os vídeos de divulgação.
-- Idempotente: pode rodar de novo sem efeito.

-- 1) Ofensiva: conta nova começa em 0 dias (antes o padrão era 1).
alter table public.profiles alter column streak set default 0;

-- Quem não estudou hoje nem ontem (horário de Brasília) fica com 0.
update public.profiles p
   set streak = 0
 where coalesce(p.streak, 0) <> 0
   and not exists (
     select 1 from public.activity_logs a
      where a.user_id = p.id
        and (a.created_at at time zone 'America/Sao_Paulo')::date
            >= (now() at time zone 'America/Sao_Paulo')::date - 1
   );

-- 2) Professor de cada videoaula (hoje todas são do mesmo professor).
alter table public.video_lessons add column if not exists teacher text not null default 'Anderson Gleryston';

-- 3) Vídeos de divulgação do curso do professor saem da lista (não são apagados do armazenamento).
update public.video_lessons
   set published = false
 where published
   and (title ilike '%apresentacao do curso%' or source_path ilike '%apresentacao do curso%');

-- 4) Progresso do aluno em cada videoaula: onde parou e se terminou.
create table if not exists public.video_progress (
  user_id       uuid not null references auth.users(id) on delete cascade,
  video_id      text not null references public.video_lessons(id) on delete cascade,
  position_s    integer not null default 0 check (position_s >= 0),
  completed_at  timestamptz,
  updated_at    timestamptz not null default now(),
  primary key (user_id, video_id)
);
alter table public.video_progress enable row level security;

drop policy if exists video_progress_select on public.video_progress;
create policy video_progress_select on public.video_progress
  for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists video_progress_insert on public.video_progress;
create policy video_progress_insert on public.video_progress
  for insert to authenticated with check (user_id = (select auth.uid()));
drop policy if exists video_progress_update on public.video_progress;
create policy video_progress_update on public.video_progress
  for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
drop policy if exists video_progress_delete on public.video_progress;
create policy video_progress_delete on public.video_progress
  for delete to authenticated using (user_id = (select auth.uid()));

-- 5) Assunto de cada videoaula com acento (vinha do nome da pasta, sem acento).
with m(pasta, assunto) as (values
 ('Analise Combinatoria','Análise Combinatória'),('Conjuntos','Conjuntos'),('Estatistica','Estatística'),
 ('Funcao de Primeiro Grau','Função do 1º Grau'),('Funcao de Segundo Grau','Função do 2º Grau'),
 ('Funcao Exponencial','Função Exponencial'),('Geometria Analitica','Geometria Analítica'),
 ('Geometria Espacial','Geometria Espacial'),('Geometria Plana','Geometria Plana'),
 ('Grandezas Proporcionais','Grandezas Proporcionais'),('Logaritmo','Logaritmo'),
 ('Matematica Financeira','Matemática Financeira'),('Matematica Geral','Matemática Geral'),
 ('MMC e MDC','MMC e MDC'),('MMC e Trabalho em Grupo','MMC e MDC'),('Porcentagem','Porcentagem'),
 ('Probabilidade','Probabilidade'),('Problemas de Trabalho e Tempo','Problemas de Trabalho e Tempo'),
 ('Progressao Aritmetica','Progressão Aritmética'),('Radiciacao e Potenciacao','Radiciação e Potenciação'),
 ('Razao e Proporcao','Razão e Proporção'),('Ondulatoria e Som','Ondulatória e Som'),('Reproducao','Reprodução'))
update public.video_lessons v set topic = m.assunto
  from m where v.topic is null and regexp_replace(v.title, '^.* - ', '') = m.pasta;
