-- Entrega de questões do banco (2026-12-09)
-- Numa única operação: confere o saldo, separa questões da área que o aluno
-- ainda não viu, marca como vistas, cobra (só se entregou alguma) e informa
-- quantas inéditas sobraram (para o backend disparar a reposição a tempo).
CREATE OR REPLACE FUNCTION public.question_bank_take(p_user uuid, p_area text, p_limit integer, p_cost integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_coins integer; v_pending integer; v_rows jsonb; v_taken integer; v_remaining integer;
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

  IF v_taken > 0 AND p_cost > 0 THEN
    UPDATE wallets
       SET coins = coins - p_cost,
           history = wallet_history_push(history, -p_cost, 'Uso: aiQuestion'),
           updated_at = now()
     WHERE user_id = p_user;
  END IF;

  SELECT count(*) INTO v_remaining
    FROM question_bank q
   WHERE q.area = p_area
     AND NOT EXISTS (SELECT 1 FROM question_bank_seen s WHERE s.user_id = p_user AND s.question_id = q.id);

  RETURN jsonb_build_object('ok', true, 'questions', v_rows, 'remaining', v_remaining);
END; $$;

REVOKE ALL ON FUNCTION public.question_bank_take(uuid, text, integer, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.question_bank_take(uuid, text, integer, integer) TO service_role;
