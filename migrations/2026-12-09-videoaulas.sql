-- Videoaulas hospedadas no Cloudflare R2 (2026-12-09)
-- video_lessons: catálogo visível para alunos logados.
-- video_keys: chave AES-128 de cada vídeo. Só o backend lê (sem políticas).
CREATE TABLE IF NOT EXISTS public.video_lessons (
  id            text PRIMARY KEY,
  title         text NOT NULL,
  area          text NOT NULL,
  topic         text,
  duration_s    integer NOT NULL DEFAULT 0,
  hls_prefix    text NOT NULL,
  has_captions  boolean NOT NULL DEFAULT false,
  sort          integer NOT NULL DEFAULT 0,
  published     boolean NOT NULL DEFAULT true,
  source_path   text,
  created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS video_lessons_area_idx ON public.video_lessons (area, sort);
ALTER TABLE public.video_lessons ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS video_lessons_select ON public.video_lessons;
CREATE POLICY video_lessons_select ON public.video_lessons
  FOR SELECT TO authenticated USING (published);

CREATE TABLE IF NOT EXISTS public.video_keys (
  video_id  text PRIMARY KEY REFERENCES public.video_lessons(id) ON DELETE CASCADE,
  key_hex   text NOT NULL CHECK (key_hex ~ '^[0-9a-f]{32}$')
);
ALTER TABLE public.video_keys ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.video_keys FROM anon, authenticated;
