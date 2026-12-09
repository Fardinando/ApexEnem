-- Reorganização do banco (2026-12-09)
-- 1. Zera os dados de uso (pedido do Fernando, confirmado): mantém contas
--    (auth.users), perfis e carteiras (voltam a 15 moedas).
-- 2. Remove tabelas legadas sem uso e índices duplicados.
-- 3. Uma política RLS por ação em cada tabela (havia até 3 iguais), com
--    (select auth.uid()) para o Postgres avaliar uma vez por consulta.
-- 4. Banco de questões (gerado às 23h + reposição) e cache de repertórios.
-- Idempotente, exceto a limpeza de dados (seção 1), que só roda uma vez de propósito.

-- ─── 1. Limpeza de dados ─────────────────────────────────────────────────────
TRUNCATE public.activity_logs, public.essay_corrections, public.question_responses,
         public.simulado_history, public."ApexEnem_progress", public.sala_membros,
         public.salas, public.beta_requests, public.ai_tasks, public.ai_charges,
         public.wallet_rewards;

UPDATE public.wallets
   SET coins = 15, history = '[]'::jsonb, weekly_reset_at = NULL,
       refreshed_at = now(), updated_at = now();

-- Conta sem perfil (cadastro anterior ao gatilho): cria o perfil a partir da conta.
INSERT INTO public.profiles (id, name, region, state, city, birthdate, parent_email, consent_version)
SELECT u.id,
       COALESCE(u.raw_user_meta_data ->> 'name', 'Estudante'),
       u.raw_user_meta_data ->> 'region',
       u.raw_user_meta_data ->> 'state',
       u.raw_user_meta_data ->> 'city',
       CASE WHEN (u.raw_user_meta_data ->> 'birthdate') ~ '^\d{4}-\d{2}-\d{2}$'
            THEN (u.raw_user_meta_data ->> 'birthdate')::date END,
       NULLIF(lower(trim(u.raw_user_meta_data ->> 'parent_email')), ''),
       u.raw_user_meta_data ->> 'consent_version'
  FROM auth.users u
 WHERE NOT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = u.id);

-- ─── 2. Tabelas legadas e índices duplicados ─────────────────────────────────
DROP TABLE IF EXISTS public.apexenem_progress;   -- substituída por "ApexEnem_progress"
DROP TABLE IF EXISTS public.notamil_progress;    -- nome antigo do produto

DROP INDEX IF EXISTS public.idx_logs_user;              -- coberto por activity_logs_user_date_idx
DROP INDEX IF EXISTS public.idx_essay_user;             -- coberto por essay_corrections_user_date_idx
DROP INDEX IF EXISTS public.idx_profiles_email;         -- duplicava a chave primária
DROP INDEX IF EXISTS public.idx_profiles_id;            -- duplicava a chave primária
DROP INDEX IF EXISTS public.idx_qr_user;                -- coberto pelo índice novo abaixo
DROP INDEX IF EXISTS public.question_responses_user_idx;
DROP INDEX IF EXISTS public.idx_qr_user_subject;
DROP INDEX IF EXISTS public.idx_simulado_user;          -- coberto por simulado_history_user_date_idx
DROP INDEX IF EXISTS public.wallets_user_idx;           -- duplicava a chave primária

-- Aula personalizada: busca os erros do aluno por matéria, mais recentes primeiro.
CREATE INDEX IF NOT EXISTS question_responses_user_subject_idx
  ON public.question_responses (user_id, subject, is_correct, created_at DESC);

-- ─── 3. Políticas RLS: uma por ação ──────────────────────────────────────────
DO $$
DECLARE r record;
BEGIN
  FOR r IN SELECT tablename, policyname FROM pg_policies
            WHERE schemaname = 'public'
              AND tablename IN ('profiles','activity_logs','essay_corrections','simulado_history',
                                'question_responses','ApexEnem_progress','wallets')
  LOOP
    EXECUTE format('DROP POLICY IF EXISTS %I ON public.%I', r.policyname, r.tablename);
  END LOOP;
END $$;

-- profiles (chave = id)
CREATE POLICY profiles_select ON public.profiles FOR SELECT TO authenticated USING ((select auth.uid()) = id);
CREATE POLICY profiles_insert ON public.profiles FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = id);
CREATE POLICY profiles_update ON public.profiles FOR UPDATE TO authenticated USING ((select auth.uid()) = id) WITH CHECK ((select auth.uid()) = id);
CREATE POLICY profiles_delete ON public.profiles FOR DELETE TO authenticated USING ((select auth.uid()) = id);

-- tabelas do aluno (chave = user_id)
DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['activity_logs','essay_corrections','simulado_history'] LOOP
    EXECUTE format('CREATE POLICY %I ON public.%I FOR SELECT TO authenticated USING ((select auth.uid()) = user_id)', t || '_select', t);
    EXECUTE format('CREATE POLICY %I ON public.%I FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id)', t || '_insert', t);
    EXECUTE format('CREATE POLICY %I ON public.%I FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id)', t || '_update', t);
    EXECUTE format('CREATE POLICY %I ON public.%I FOR DELETE TO authenticated USING ((select auth.uid()) = user_id)', t || '_delete', t);
  END LOOP;
END $$;

-- respostas de questões: o aluno registra e lê, não edita (histórico de erros da aula)
CREATE POLICY question_responses_select ON public.question_responses FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY question_responses_insert ON public.question_responses FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY question_responses_delete ON public.question_responses FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);

-- progresso (chave = e-mail do token)
CREATE POLICY progress_select ON public."ApexEnem_progress" FOR SELECT TO authenticated USING (email = ((select auth.jwt()) ->> 'email'));
CREATE POLICY progress_insert ON public."ApexEnem_progress" FOR INSERT TO authenticated WITH CHECK (email = ((select auth.jwt()) ->> 'email'));
CREATE POLICY progress_update ON public."ApexEnem_progress" FOR UPDATE TO authenticated USING (email = ((select auth.jwt()) ->> 'email')) WITH CHECK (email = ((select auth.jwt()) ->> 'email'));

-- carteira: só leitura (quem altera é o backend)
CREATE POLICY wallets_select ON public.wallets FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);

-- ─── 4a. Banco de questões ───────────────────────────────────────────────────
-- Gerado pela IA às 23h (horário de Brasília) e reposto sob demanda quando um
-- aluno está perto de ver todas as questões de uma área.
CREATE TABLE IF NOT EXISTS public.question_bank (
  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  area            text NOT NULL,           -- Matemática | Natureza | Humanas | Linguagens
  statement       text NOT NULL,
  options         jsonb NOT NULL,          -- [{letter, text}] A–E
  correct_answer  text NOT NULL CHECK (correct_answer IN ('A','B','C','D','E')),
  explanation     text,
  topic           text,
  origin          text NOT NULL DEFAULT 'noturno', -- noturno | reposicao
  created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS question_bank_area_idx ON public.question_bank (area, created_at DESC);
ALTER TABLE public.question_bank ENABLE ROW LEVEL SECURITY; -- só o backend lê e grava

-- Questões que cada aluno já recebeu (para não repetir).
CREATE TABLE IF NOT EXISTS public.question_bank_seen (
  user_id      uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  question_id  uuid NOT NULL REFERENCES public.question_bank(id) ON DELETE CASCADE,
  seen_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, question_id)
);
CREATE INDEX IF NOT EXISTS question_bank_seen_question_idx ON public.question_bank_seen (question_id);
ALTER TABLE public.question_bank_seen ENABLE ROW LEVEL SECURITY;

-- Tarefas de geração enviadas à IA (o serviço de IA devolve o resultado por callback).
CREATE TABLE IF NOT EXISTS public.ai_batch_jobs (
  cura         text PRIMARY KEY,
  kind         text NOT NULL,              -- question | repertoire
  payload      jsonb NOT NULL DEFAULT '{}'::jsonb, -- area / tema
  status       text NOT NULL DEFAULT 'pending',     -- pending | done | error
  created_at   timestamptz NOT NULL DEFAULT now(),
  finished_at  timestamptz
);
CREATE INDEX IF NOT EXISTS ai_batch_jobs_pending_idx ON public.ai_batch_jobs (kind, status, created_at);
ALTER TABLE public.ai_batch_jobs ENABLE ROW LEVEL SECURITY;

-- ─── 4b. Cache de repertórios ────────────────────────────────────────────────
-- Cada tema guarda até 3 versões; a exibição alterna entre elas e, de tempos em
-- tempos, uma versão nova é pesquisada em segundo plano.
CREATE TABLE IF NOT EXISTS public.repertoire_cache (
  id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  theme_key     text NOT NULL,             -- tema normalizado (minúsculo, sem acento)
  theme         text NOT NULL,             -- tema como o aluno digitou na 1ª vez
  categories    jsonb NOT NULL,
  served_count  integer NOT NULL DEFAULT 0,
  created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS repertoire_cache_theme_idx ON public.repertoire_cache (theme_key, created_at DESC);
ALTER TABLE public.repertoire_cache ENABLE ROW LEVEL SECURITY;

-- ─── 4c. Débito direto de moedas ─────────────────────────────────────────────
-- Conteúdo servido do banco (sem chamar a IA na hora) mantém o mesmo preço,
-- mas é cobrado na entrega. Falso se o saldo (menos reservas abertas) não cobre.
CREATE OR REPLACE FUNCTION public.wallet_spend(p_user uuid, p_cost integer, p_reason text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE v_coins integer; v_pending integer;
BEGIN
  SELECT coins INTO v_coins FROM wallets WHERE user_id = p_user FOR UPDATE;
  IF v_coins IS NULL THEN RETURN false; END IF;
  SELECT COALESCE(sum(cost), 0) INTO v_pending FROM ai_charges
   WHERE user_id = p_user AND status = 'pending' AND created_at > now() - interval '15 minutes';
  IF v_coins - v_pending < p_cost THEN RETURN false; END IF;
  UPDATE wallets
     SET coins = coins - p_cost,
         history = wallet_history_push(history, -p_cost, p_reason),
         updated_at = now()
   WHERE user_id = p_user;
  RETURN true;
END; $$;
REVOKE ALL ON FUNCTION public.wallet_spend(uuid, integer, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.wallet_spend(uuid, integer, text) TO service_role;

-- Correção: wallet_history_push usa now(), então não pode ser IMMUTABLE.
ALTER FUNCTION public.wallet_history_push(jsonb, integer, text) VOLATILE;
