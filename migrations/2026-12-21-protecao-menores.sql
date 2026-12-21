-- Correção de segurança (2026-12-21): proteção dos dados de menores.
-- protect_minor_fields era SECURITY DEFINER: dentro dela current_user é sempre
-- o dono (postgres), então a exceção para administradores valia para TODOS e o
-- aluno conseguia trocar a própria data de nascimento e o e-mail do responsável.
-- Como SECURITY INVOKER, current_user passa a ser quem realmente fez o UPDATE.
ALTER FUNCTION public.protect_minor_fields() SECURITY INVOKER;

-- Apagar e recriar o próprio perfil contornaria o gatilho (que é de UPDATE).
-- Nem o site nem o app apagam perfis direto: a exclusão de conta é no servidor.
DROP POLICY IF EXISTS profiles_delete ON public.profiles;
