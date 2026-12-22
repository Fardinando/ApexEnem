-- Revisão final: tarefas de IA guardadas no servidor, contato, progresso sem
-- sobrescrita, salas, XP pelo servidor, 2FA exigido e idade obrigatória.
-- Pode rodar de novo sem efeito colateral.

CREATE SCHEMA IF NOT EXISTS private;
GRANT USAGE ON SCHEMA private TO authenticated, service_role;

-- 1) Resultado e motivo da falha de cada tarefa de IA ------------------------
ALTER TABLE public.ai_batch_jobs
  ADD COLUMN IF NOT EXISTS user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
  ADD COLUMN IF NOT EXISTS result jsonb,
  ADD COLUMN IF NOT EXISTS error text,
  ADD COLUMN IF NOT EXISTS attempts integer;
CREATE INDEX IF NOT EXISTS ai_batch_jobs_user_idx ON public.ai_batch_jobs (user_id, created_at);

-- 2) Mensagens do formulário de contato (só o servidor lê e grava) -----------
CREATE TABLE IF NOT EXISTS public.contact_messages (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL,
  email text NOT NULL,
  subject text NOT NULL DEFAULT '',
  message text NOT NULL,
  emailed boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.contact_messages ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.contact_messages FROM anon, authenticated;

-- 3) Progresso: cada tela grava a sua parte sem apagar a das outras ----------
CREATE OR REPLACE FUNCTION public.merge_progress() RETURNS trigger
LANGUAGE plpgsql SET search_path = public AS $$
BEGIN
  NEW.progress := COALESCE(OLD.progress, '{}'::jsonb) || COALESCE(NEW.progress, '{}'::jsonb);
  RETURN NEW;
END; $$;
REVOKE EXECUTE ON FUNCTION public.merge_progress() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS progress_merge ON public."ApexEnem_progress";
CREATE TRIGGER progress_merge BEFORE UPDATE ON public."ApexEnem_progress"
  FOR EACH ROW EXECUTE FUNCTION public.merge_progress();
DROP POLICY IF EXISTS progress_delete ON public."ApexEnem_progress";
CREATE POLICY progress_delete ON public."ApexEnem_progress" FOR DELETE TO authenticated
  USING (email = ((SELECT auth.jwt()) ->> 'email'));

-- 4) Salas: política sem recursão; criar, renomear e pontuar só pelo servidor
CREATE OR REPLACE FUNCTION private.is_sala_member(p_sala uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
  SELECT EXISTS (SELECT 1 FROM sala_membros WHERE sala_id = p_sala AND user_id = auth.uid());
$$;
REVOKE EXECUTE ON FUNCTION private.is_sala_member(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_sala_member(uuid) TO authenticated, service_role;

DROP POLICY IF EXISTS membros_select_same_sala ON public.sala_membros;
CREATE POLICY membros_select_same_sala ON public.sala_membros FOR SELECT TO authenticated
  USING (private.is_sala_member(sala_id));
DROP POLICY IF EXISTS salas_select_member ON public.salas;
CREATE POLICY salas_select_member ON public.salas FOR SELECT TO authenticated
  USING (owner_id = (SELECT auth.uid()) OR private.is_sala_member(id));
DROP POLICY IF EXISTS membros_update_self ON public.sala_membros;
DROP POLICY IF EXISTS salas_insert_owner ON public.salas;
DROP POLICY IF EXISTS salas_update_owner ON public.salas;

-- 5) Formulários públicos passam pela API (com limite de envios) -------------
DROP POLICY IF EXISTS denuncias_insert_any ON public.denuncias;
DROP POLICY IF EXISTS beta_requests_insert ON public.beta_requests;
DROP POLICY IF EXISTS ai_tasks_read_own ON public.ai_tasks;
CREATE POLICY ai_tasks_read_own ON public.ai_tasks FOR SELECT TO authenticated
  USING (user_id = (SELECT auth.uid()));

-- 6) Moedas: o banco de questões cobra só o que entregou ---------------------
CREATE OR REPLACE FUNCTION public.question_bank_take(p_user uuid, p_area text, p_limit integer, p_cost integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_coins integer; v_pending integer; v_rows jsonb; v_taken integer; v_remaining integer; v_charge integer;
BEGIN
  SELECT coins INTO v_coins FROM wallets WHERE user_id = p_user FOR UPDATE;
  IF v_coins IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'insufficient', true);
  END IF;
  SELECT COALESCE(sum(cost), 0) INTO v_pending FROM ai_charges
   WHERE user_id = p_user AND status = 'pending' AND created_at > now() - interval '15 minutes';
  IF v_coins - v_pending < p_cost THEN
    RETURN jsonb_build_object('ok', false, 'insufficient', true);
  END IF;

  WITH picked AS (
    SELECT q.id, q.statement, q.options, q.correct_answer, q.explanation, q.topic, q.area
      FROM question_bank q
     WHERE q.area = p_area
       AND NOT EXISTS (SELECT 1 FROM question_bank_seen s WHERE s.user_id = p_user AND s.question_id = q.id)
     ORDER BY q.created_at
     LIMIT p_limit
  ), marked AS (
    INSERT INTO question_bank_seen (user_id, question_id)
    SELECT p_user, id FROM picked
    ON CONFLICT DO NOTHING
    RETURNING question_id
  )
  SELECT COALESCE(jsonb_agg(jsonb_build_object(
           'id', p.id, 'statement', p.statement, 'options', p.options,
           'correctAnswer', p.correct_answer, 'explanation', p.explanation,
           'topic', p.topic, 'area', p.area)), '[]'::jsonb),
         count(*)
    INTO v_rows, v_taken
    FROM picked p;

  -- p_cost é o preço do pedido completo (p_limit questões).
  v_charge := ceil(p_cost::numeric * v_taken / GREATEST(p_limit, 1));
  IF v_charge > 0 THEN
    UPDATE wallets
       SET coins = coins - v_charge,
           history = wallet_history_push(history, -v_charge, 'Uso: aiQuestion'),
           updated_at = now()
     WHERE user_id = p_user;
  END IF;

  SELECT count(*) INTO v_remaining
    FROM question_bank q
   WHERE q.area = p_area
     AND NOT EXISTS (SELECT 1 FROM question_bank_seen s WHERE s.user_id = p_user AND s.question_id = q.id);

  RETURN jsonb_build_object('ok', true, 'questions', v_rows, 'remaining', v_remaining, 'charged', v_charge);
END; $$;

-- Quem entrega o resultado agora é o servidor (callback), então a cobrança não
-- depende mais de o aluno consultar em até 15 minutos.
CREATE OR REPLACE FUNCTION public.ai_settle(p_cura text)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_user uuid; v_cost integer; v_feature text; v_coins integer;
BEGIN
  UPDATE ai_charges SET status = 'charged', settled_at = now()
   WHERE cura = p_cura AND status = 'pending'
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

-- 7) XP, aulas e minutos de vídeo: soma atômica no servidor, com teto diário -
CREATE TABLE IF NOT EXISTS public.xp_events (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  kind text NOT NULL,
  amount integer NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS xp_events_user_idx ON public.xp_events (user_id, kind, created_at);
ALTER TABLE public.xp_events ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.xp_events FROM anon, authenticated;

CREATE OR REPLACE FUNCTION public.track_progress(p_user uuid, p_kind text, p_value integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_each integer; v_daily integer; v_today integer; v_add integer; v_total integer;
  v_week date := sala_week_start(now());
BEGIN
  SELECT t.e, t.d INTO v_each, v_daily
    FROM (VALUES ('xp', 200, 1500), ('lesson', 1, 20), ('video_minutes', 60, 600)) AS t(k, e, d)
   WHERE t.k = p_kind;
  IF v_each IS NULL THEN RAISE EXCEPTION 'tipo inválido: %', p_kind; END IF;

  SELECT total_xp INTO v_total FROM profiles WHERE id = p_user FOR UPDATE;
  IF NOT FOUND THEN RETURN jsonb_build_object('added', 0, 'total_xp', 0); END IF;
  SELECT COALESCE(sum(amount), 0) INTO v_today FROM xp_events
   WHERE user_id = p_user AND kind = p_kind
     AND created_at > date_trunc('day', now() AT TIME ZONE 'America/Sao_Paulo') AT TIME ZONE 'America/Sao_Paulo';
  v_add := GREATEST(0, LEAST(p_value, v_each, v_daily - v_today));
  IF v_add = 0 THEN RETURN jsonb_build_object('added', 0, 'total_xp', COALESCE(v_total, 0)); END IF;

  INSERT INTO xp_events (user_id, kind, amount) VALUES (p_user, p_kind, v_add);
  IF p_kind = 'xp' THEN
    UPDATE profiles SET total_xp = COALESCE(total_xp, 0) + v_add WHERE id = p_user RETURNING total_xp INTO v_total;
  END IF;
  UPDATE sala_membros SET
    xp_sala            = xp_sala + CASE WHEN p_kind = 'xp' THEN v_add ELSE 0 END,
    xp_week            = CASE WHEN week_start >= v_week THEN xp_week ELSE 0 END + CASE WHEN p_kind = 'xp' THEN v_add ELSE 0 END,
    lessons_week       = CASE WHEN week_start >= v_week THEN lessons_week ELSE 0 END + CASE WHEN p_kind = 'lesson' THEN v_add ELSE 0 END,
    video_minutes_week = CASE WHEN week_start >= v_week THEN video_minutes_week ELSE 0 END + CASE WHEN p_kind = 'video_minutes' THEN v_add ELSE 0 END,
    essay_max          = CASE WHEN week_start >= v_week THEN essay_max ELSE 0 END,
    week_start         = v_week
  WHERE user_id = p_user;
  RETURN jsonb_build_object('added', v_add, 'total_xp', COALESCE(v_total, 0));
END; $$;
REVOKE EXECUTE ON FUNCTION public.track_progress(uuid, text, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.track_progress(uuid, text, integer) TO service_role;

/* Maior nota da semana nas salas: vem da correção feita no servidor. */
CREATE OR REPLACE FUNCTION public.track_essay_score(p_user uuid, p_score integer)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path = public AS $$
  UPDATE sala_membros SET
    essay_max          = GREATEST(CASE WHEN week_start >= sala_week_start(now()) THEN essay_max ELSE 0 END, LEAST(1000, GREATEST(0, p_score))),
    xp_week            = CASE WHEN week_start >= sala_week_start(now()) THEN xp_week ELSE 0 END,
    lessons_week       = CASE WHEN week_start >= sala_week_start(now()) THEN lessons_week ELSE 0 END,
    video_minutes_week = CASE WHEN week_start >= sala_week_start(now()) THEN video_minutes_week ELSE 0 END,
    week_start         = sala_week_start(now())
  WHERE user_id = p_user;
$$;
REVOKE EXECUTE ON FUNCTION public.track_essay_score(uuid, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.track_essay_score(uuid, integer) TO service_role;

-- 8) Perfil: XP só muda pelo servidor; dados de menor continuam protegidos ---
CREATE OR REPLACE FUNCTION public.protect_minor_fields() RETURNS trigger
LANGUAGE plpgsql SET search_path = public AS $$
BEGIN
  IF COALESCE(auth.role(), '') = 'service_role' OR current_user IN ('postgres', 'supabase_admin') THEN
    RETURN NEW;
  END IF;
  IF TG_OP = 'INSERT' THEN
    NEW.total_xp := 0;
    -- upsert de perfil existente: quem confere é o UPDATE, com a linha completa.
    IF EXISTS (SELECT 1 FROM profiles WHERE id = NEW.id) THEN RETURN NEW; END IF;
  ELSE
    NEW.total_xp := OLD.total_xp;
    IF OLD.birthdate IS NOT NULL THEN NEW.birthdate := OLD.birthdate; END IF;
    IF OLD.parent_email IS NOT NULL THEN NEW.parent_email := OLD.parent_email; END IF;
    IF OLD.parent_consent_at IS NOT NULL THEN NEW.parent_consent_at := OLD.parent_consent_at; END IF;
    IF NEW.birthdate IS NOT DISTINCT FROM OLD.birthdate AND NEW.parent_email IS NOT DISTINCT FROM OLD.parent_email THEN
      RETURN NEW;
    END IF;
  END IF;
  IF NEW.birthdate IS NOT NULL AND (NEW.birthdate > current_date OR age(NEW.birthdate) > interval '120 years') THEN
    RAISE EXCEPTION 'Data de nascimento inválida.';
  END IF;
  IF NEW.birthdate IS NOT NULL AND age(NEW.birthdate) < interval '13 years' THEN
    RAISE EXCEPTION 'O ApexEnem é destinado a estudantes a partir dos 13 anos.';
  END IF;
  IF NEW.birthdate IS NOT NULL AND age(NEW.birthdate) < interval '18 years' THEN
    NEW.parent_email := NULLIF(lower(trim(NEW.parent_email)), '');
    IF NEW.parent_email IS NULL OR NEW.parent_email !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' THEN
      RAISE EXCEPTION 'Para menores de 18 anos é obrigatório informar o e-mail de um responsável legal.';
    END IF;
    IF NEW.parent_email = lower(COALESCE(auth.jwt() ->> 'email', '')) THEN
      RAISE EXCEPTION 'O e-mail do responsável deve ser diferente do seu.';
    END IF;
  END IF;
  RETURN NEW;
END; $$;
DROP TRIGGER IF EXISTS profiles_protect_minor_fields ON public.profiles;
CREATE TRIGGER profiles_protect_minor_fields BEFORE INSERT OR UPDATE ON public.profiles
  FOR EACH ROW EXECUTE FUNCTION public.protect_minor_fields();

-- 9) Cadastro de estudante exige data de nascimento, em qualquer aplicativo --
CREATE OR REPLACE FUNCTION public.handle_new_user() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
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

  -- Conta de responsável nasce sem data de nascimento (/api/parent/signup). Quem
  -- usar esse papel para pular a idade cai na tela "Complete seu cadastro".
  IF v_birth IS NULL AND COALESCE(m ->> 'role', '') <> 'parent' THEN
    RAISE EXCEPTION 'Informe a sua data de nascimento.';
  END IF;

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
      v_parent := NULL;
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
END; $$;

-- 10) 2FA de verdade: quem ativou só lê e grava depois do código (aal2) ------
CREATE OR REPLACE FUNCTION private.mfa_ok() RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT COALESCE(auth.jwt() ->> 'aal', 'aal1') = 'aal2'
      OR NOT EXISTS (SELECT 1 FROM auth.mfa_factors WHERE user_id = auth.uid() AND status = 'verified');
$$;
REVOKE EXECUTE ON FUNCTION private.mfa_ok() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.mfa_ok() TO authenticated, service_role;

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['profiles', 'essay_corrections', 'simulado_history', 'activity_logs', 'question_responses',
                           'ApexEnem_progress', 'wallets', 'video_progress', 'denuncias', 'salas', 'sala_membros', 'ai_tasks'] LOOP
    EXECUTE format('DROP POLICY IF EXISTS exige_2fa ON public.%I', t);
    EXECUTE format('CREATE POLICY exige_2fa ON public.%I AS RESTRICTIVE FOR ALL TO authenticated
                    USING ((SELECT private.mfa_ok())) WITH CHECK ((SELECT private.mfa_ok()))', t);
  END LOOP;
END $$;
