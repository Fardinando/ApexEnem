-- Beta hardening (2026-12-09)
--   1. Menores: o gatilho de cadastro passa a copiar nascimento, responsável e
--      consentimentos para public.profiles (antes ficavam só em auth.users e o
--      Painel do Responsável nunca encontrava o aluno). Idade mínima e e-mail do
--      responsável passam a ser exigidos NO BANCO, não só na tela.
--   2. Campos de menor não podem ser apagados/alterados pelo próprio aluno.
--   3. Carteira: aluno não escreve mais direto em public.wallets (só o backend).
--   4. Cobrança de IA por reserva + liquidação (ai_charges) e anúncio
--      recompensado com teto diário.
-- Idempotente: seguro rodar várias vezes.

-- ─── 1. Gatilho de cadastro ──────────────────────────────────────────────────
CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  m jsonb := COALESCE(NEW.raw_user_meta_data, '{}'::jsonb);
  v_birth date;
  v_parent text := NULLIF(lower(trim(m ->> 'parent_email')), '');
BEGIN
  BEGIN
    v_birth := NULLIF(m ->> 'birthdate', '')::date;
  EXCEPTION WHEN others THEN
    RAISE EXCEPTION 'Data de nascimento inválida.';
  END;

  IF v_birth IS NOT NULL THEN
    IF v_birth > current_date OR age(v_birth) > interval '120 years' THEN
      RAISE EXCEPTION 'Data de nascimento inválida.';
    END IF;
    IF age(v_birth) < interval '13 years' THEN
      RAISE EXCEPTION 'O ApexEnem é destinado a estudantes a partir dos 13 anos.';
    END IF;
    IF age(v_birth) < interval '18 years' THEN
      IF v_parent IS NULL OR v_parent !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' THEN
        RAISE EXCEPTION 'Para menores de 18 anos é obrigatório informar o e-mail de um responsável legal.';
      END IF;
      IF v_parent = lower(NEW.email) THEN
        RAISE EXCEPTION 'O e-mail do responsável deve ser diferente do seu.';
      END IF;
    ELSE
      v_parent := NULL; -- maior de idade não guarda e-mail de responsável
    END IF;
  END IF;

  INSERT INTO public.profiles (
    id, name, region, state, city,
    birthdate, parent_email, parent_consent_at, consent_version, marketing_consent_at
  )
  VALUES (
    NEW.id,
    COALESCE(m ->> 'name', 'Estudante'),
    m ->> 'region',
    m ->> 'state',
    m ->> 'city',
    v_birth,
    v_parent,
    CASE WHEN v_parent IS NOT NULL THEN NULLIF(m ->> 'parent_consent_at', '')::timestamptz END,
    m ->> 'consent_version',
    NULLIF(m ->> 'marketing_consent_at', '')::timestamptz
  )
  ON CONFLICT (id) DO NOTHING;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
  AFTER INSERT ON auth.users
  FOR EACH ROW EXECUTE FUNCTION public.handle_new_user();

-- Backfill: perfis criados antes desta correção recebem os dados da conta.
UPDATE public.profiles p
SET birthdate            = COALESCE(p.birthdate, NULLIF(u.raw_user_meta_data ->> 'birthdate', '')::date),
    parent_email         = COALESCE(p.parent_email, NULLIF(lower(trim(u.raw_user_meta_data ->> 'parent_email')), '')),
    parent_consent_at    = COALESCE(p.parent_consent_at, NULLIF(u.raw_user_meta_data ->> 'parent_consent_at', '')::timestamptz),
    consent_version      = COALESCE(p.consent_version, u.raw_user_meta_data ->> 'consent_version'),
    marketing_consent_at = COALESCE(p.marketing_consent_at, NULLIF(u.raw_user_meta_data ->> 'marketing_consent_at', '')::timestamptz)
FROM auth.users u
WHERE u.id = p.id
  AND u.raw_user_meta_data ? 'birthdate'
  AND (u.raw_user_meta_data ->> 'birthdate') ~ '^\d{4}-\d{2}-\d{2}$';

-- ─── 2. Campos de menor protegidos ───────────────────────────────────────────
-- O aluno pode PREENCHER nascimento/responsável se estiverem vazios (contas
-- antigas), mas não pode trocar nem apagar depois. O backend (service_role)
-- continua podendo corrigir.
CREATE OR REPLACE FUNCTION public.protect_minor_fields()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
BEGIN
  IF COALESCE(auth.role(), '') = 'service_role' OR current_user IN ('postgres', 'supabase_admin') THEN
    RETURN NEW;
  END IF;
  IF OLD.birthdate IS NOT NULL THEN NEW.birthdate := OLD.birthdate; END IF;
  IF OLD.parent_email IS NOT NULL THEN NEW.parent_email := OLD.parent_email; END IF;
  IF OLD.parent_consent_at IS NOT NULL THEN NEW.parent_consent_at := OLD.parent_consent_at; END IF;
  IF NEW.birthdate IS NOT NULL AND age(NEW.birthdate) < interval '13 years' THEN
    RAISE EXCEPTION 'O ApexEnem é destinado a estudantes a partir dos 13 anos.';
  END IF;
  IF NEW.birthdate IS NOT NULL AND age(NEW.birthdate) < interval '18 years' AND NEW.parent_email IS NULL THEN
    RAISE EXCEPTION 'Para menores de 18 anos é obrigatório informar o e-mail de um responsável legal.';
  END IF;
  RETURN NEW;
END; $$;

DROP TRIGGER IF EXISTS profiles_protect_minor_fields ON public.profiles;
CREATE TRIGGER profiles_protect_minor_fields
  BEFORE UPDATE ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION public.protect_minor_fields();

-- is_minor também é recalculado em qualquer UPDATE (quem fez 18 deixa de ser menor
-- na próxima atualização do perfil). O gatilho de 2026-10-26 só olhava o INSERT
-- e a troca de birthdate.
DROP TRIGGER IF EXISTS profiles_set_is_minor ON public.profiles;
CREATE TRIGGER profiles_set_is_minor
  BEFORE INSERT OR UPDATE ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION public.set_is_minor();

-- ─── 3. Carteira: só leitura para o aluno ────────────────────────────────────
DROP POLICY IF EXISTS "insert" ON public.wallets;
DROP POLICY IF EXISTS "update" ON public.wallets;
-- (a política "read" — o aluno lê a própria carteira — continua)

-- ─── 4. Cobrança de IA ───────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS public.ai_charges (
  cura        text PRIMARY KEY,
  user_id     uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  feature     text NOT NULL,
  cost        integer NOT NULL CHECK (cost >= 0),
  status      text NOT NULL DEFAULT 'pending', -- pending | charged | cancelled
  created_at  timestamptz NOT NULL DEFAULT now(),
  settled_at  timestamptz
);
CREATE INDEX IF NOT EXISTS ai_charges_user_pending_idx ON public.ai_charges (user_id, status, created_at);
ALTER TABLE public.ai_charges ENABLE ROW LEVEL SECURITY; -- sem políticas: só o backend

CREATE TABLE IF NOT EXISTS public.wallet_rewards (
  id          bigserial PRIMARY KEY,
  user_id     uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  amount      integer NOT NULL,
  created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS wallet_rewards_user_idx ON public.wallet_rewards (user_id, created_at);
ALTER TABLE public.wallet_rewards ENABLE ROW LEVEL SECURITY;

-- Insere um item no topo do histórico e mantém só os 100 mais recentes.
CREATE OR REPLACE FUNCTION public.wallet_history_push(h jsonb, delta integer, reason text)
RETURNS jsonb LANGUAGE sql IMMUTABLE AS $$
  SELECT COALESCE(jsonb_agg(e ORDER BY i), '[]'::jsonb)
  FROM (
    SELECT e, i FROM jsonb_array_elements(
      jsonb_build_array(jsonb_build_object(
        'ts', floor(extract(epoch FROM now()) * 1000)::bigint,
        'delta', delta,
        'reason', reason)) || COALESCE(h, '[]'::jsonb)
    ) WITH ORDINALITY AS t(e, i)
    ORDER BY i
    LIMIT 100
  ) s;
$$;

-- Reserva moedas para N tarefas. Falso se o saldo (menos reservas abertas) não cobre.
CREATE OR REPLACE FUNCTION public.ai_reserve(p_user uuid, p_curas text[], p_feature text, p_cost_each integer)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_coins integer;
  v_pending integer;
  v_need integer := p_cost_each * COALESCE(array_length(p_curas, 1), 0);
BEGIN
  SELECT coins INTO v_coins FROM wallets WHERE user_id = p_user FOR UPDATE;
  IF v_coins IS NULL THEN RETURN false; END IF;
  SELECT COALESCE(sum(cost), 0) INTO v_pending
    FROM ai_charges
   WHERE user_id = p_user AND status = 'pending' AND created_at > now() - interval '15 minutes';
  IF v_coins - v_pending < v_need THEN RETURN false; END IF;
  INSERT INTO ai_charges (cura, user_id, feature, cost)
  SELECT c, p_user, p_feature, p_cost_each FROM unnest(p_curas) AS c
  ON CONFLICT (cura) DO NOTHING;
  RETURN true;
END; $$;

-- Cobra quando o resultado foi entregue. Reservas com mais de 15 min expiram
-- (o aluno desistiu de esperar) e não são cobradas.
CREATE OR REPLACE FUNCTION public.ai_settle(p_cura text)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_user uuid; v_cost integer; v_feature text; v_coins integer;
BEGIN
  UPDATE ai_charges SET status = 'charged', settled_at = now()
   WHERE cura = p_cura AND status = 'pending' AND created_at > now() - interval '15 minutes'
  RETURNING user_id, cost, feature INTO v_user, v_cost, v_feature;
  IF v_user IS NULL THEN RETURN NULL; END IF;
  UPDATE wallets
     SET coins = GREATEST(0, coins - v_cost),
         history = wallet_history_push(history, -v_cost, 'Uso: ' || v_feature),
         updated_at = now()
   WHERE user_id = v_user
  RETURNING coins INTO v_coins;
  RETURN v_coins;
END; $$;

CREATE OR REPLACE FUNCTION public.ai_cancel(p_cura text)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path = public AS $$
  UPDATE ai_charges SET status = 'cancelled', settled_at = now()
   WHERE cura = p_cura AND status = 'pending';
$$;

-- Anúncio recompensado: credita p_amount (múltiplo de 5) até p_daily_cap por dia.
-- Devolve o novo saldo ou NULL se o teto do dia foi atingido.
CREATE OR REPLACE FUNCTION public.wallet_reward(p_user uuid, p_amount integer, p_daily_cap integer)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE v_today integer; v_coins integer;
BEGIN
  PERFORM 1 FROM wallets WHERE user_id = p_user FOR UPDATE;
  SELECT count(*) INTO v_today FROM wallet_rewards
   WHERE user_id = p_user AND created_at > date_trunc('day', now() AT TIME ZONE 'America/Sao_Paulo') AT TIME ZONE 'America/Sao_Paulo';
  IF v_today >= p_daily_cap THEN RETURN NULL; END IF;
  INSERT INTO wallet_rewards (user_id, amount) VALUES (p_user, p_amount);
  UPDATE wallets
     SET coins = coins + p_amount,
         history = wallet_history_push(history, p_amount, 'Anúncio recompensado'),
         updated_at = now()
   WHERE user_id = p_user
  RETURNING coins INTO v_coins;
  RETURN v_coins;
END; $$;

REVOKE ALL ON FUNCTION public.ai_reserve(uuid, text[], text, integer) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.ai_settle(text) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.ai_cancel(text) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.wallet_reward(uuid, integer, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.ai_reserve(uuid, text[], text, integer) TO service_role;
GRANT EXECUTE ON FUNCTION public.ai_settle(text) TO service_role;
GRANT EXECUTE ON FUNCTION public.ai_cancel(text) TO service_role;
GRANT EXECUTE ON FUNCTION public.wallet_reward(uuid, integer, integer) TO service_role;

-- Retenção: cobranças com mais de 90 dias podem ser apagadas pelo cron /api/retention.
