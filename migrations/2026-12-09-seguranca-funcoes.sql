-- Auditoria de segurança (2026-12-09), apontamentos do Supabase Advisor:
-- 1) funções sem search_path fixo (risco de sequestro de nomes por outro schema)
ALTER FUNCTION public.set_is_minor() SET search_path = public;
ALTER FUNCTION public.sala_week_start(timestamp with time zone) SET search_path = public;
ALTER FUNCTION public.reset_sala_week_if_needed() SET search_path = public;
ALTER FUNCTION public.wallet_history_push(jsonb, integer, text) SET search_path = public;

-- 2) funções de gatilho com SECURITY DEFINER que podiam ser chamadas pela API
--    (/rest/v1/rpc/...). Gatilhos continuam funcionando sem esse EXECUTE.
REVOKE EXECUTE ON FUNCTION public.handle_new_user() FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.protect_minor_fields() FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.wallet_history_push(jsonb, integer, text) FROM PUBLIC, anon, authenticated;
