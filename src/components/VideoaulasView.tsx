import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import Hls from 'hls.js';
import { ArrowLeft, Captions, Maximize, Minimize, PlayCircle, Search } from 'lucide-react';
import { CardGridSkeleton, Skeleton } from './Skeleton';
import { getApiAuthToken } from '../lib/authFetch';
import { registrarEstudo } from '../lib/ofensiva';

interface VideoLesson {
  id: string;
  title: string;
  area: string;
  topic: string | null;
  duration_s: number;
  has_captions: boolean;
}

interface Props {
  studentName: string;
  studentId: string;
}

const formatDuration = (s: number) => {
  const m = Math.floor(s / 60);
  const r = Math.round(s % 60);
  return `${m}:${String(r).padStart(2, '0')}`;
};

/**
 * Marca d'água fixa com o nome completo e o ID do aluno, repetida na diagonal
 * pelo vídeo inteiro: não há canto livre para cortar numa gravação de tela.
 * Fica dentro do contêiner que vai para tela cheia, então aparece também nela.
 */
function Watermark({ name, id }: { name: string; id: string }) {
  const texto = `${name} · ID ${id}`;
  const linhas = Array.from({ length: 18 }, (_, i) => i);
  const porLinha = Array.from({ length: 8 }, (_, i) => i);
  return (
    <div aria-hidden="true" className="pointer-events-none absolute inset-0 select-none overflow-hidden">
      {/* camada maior que o vídeo e girada: as linhas cobrem até os cantos */}
      <div className="absolute left-1/2 top-1/2 flex w-[250%] -translate-x-1/2 -translate-y-1/2 -rotate-[30deg] flex-col gap-10 sm:gap-14">
        {linhas.map((l) => (
          <div
            key={l}
            className="flex gap-12 whitespace-nowrap text-[10px] font-semibold text-white/[0.17] sm:gap-16 sm:text-xs md:text-sm"
            style={{ marginLeft: l % 2 ? '-6rem' : '0', textShadow: '0 1px 1px rgba(0,0,0,0.22)' }}
          >
            {porLinha.map((k) => <span key={k}>{texto}</span>)}
          </div>
        ))}
      </div>
    </div>
  );
}

function Player({ video, studentName, studentId, onBack }: { video: VideoLesson; studentName: string; studentId: string; onBack: () => void }) {
  const wrapRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  // Ofensiva: conta depois de 1 minuto de vídeo tocando de verdade (não pulando).
  const assistido = useRef({ segundos: 0, ultimo: -1, contou: false });
  const aoTocar = () => {
    const v = videoRef.current;
    const a = assistido.current;
    if (!v || a.contou) return;
    const passo = v.currentTime - a.ultimo;
    if (a.ultimo >= 0 && passo > 0 && passo < 2) a.segundos += passo;
    a.ultimo = v.currentTime;
    if (a.segundos >= 60) { a.contou = true; registrarEstudo(); }
  };
  const [error, setError] = useState<string | null>(null);
  const [captionUrl, setCaptionUrl] = useState<string | null>(null);
  const [isFullscreen, setIsFullscreen] = useState(false);

  useEffect(() => {
    const el = videoRef.current;
    if (!el) return;
    setError(null);
    const src = `/api/videos/${video.id}/playlist.m3u8`;
    let hls: Hls | null = null;
    if (Hls.isSupported()) {
      hls = new Hls({
        // Playlist e chave vêm da nossa API e precisam do login; os pedaços vêm do R2 com link assinado.
        xhrSetup: (xhr, url) => {
          const token = getApiAuthToken();
          if (token && new URL(url, window.location.origin).origin === window.location.origin) {
            xhr.setRequestHeader('Authorization', `Bearer ${token}`);
          }
        },
      });
      hls.on(Hls.Events.ERROR, (_e, data) => {
        if (data.fatal) setError('Não foi possível carregar esta videoaula. Tente de novo em instantes.');
      });
      hls.loadSource(src);
      hls.attachMedia(el);
    } else {
      setError('Seu navegador não consegue tocar esta videoaula. Use o Chrome, o Edge ou o Firefox atualizados.');
    }
    return () => { hls?.destroy(); };
  }, [video.id]);

  // Legenda: baixada com o login e entregue ao <track> como arquivo local.
  useEffect(() => {
    if (!video.has_captions) return;
    let url: string | null = null;
    fetch(`/api/videos/${video.id}/captions.vtt`)
      .then((r) => (r.ok ? r.text() : null))
      .then((text) => {
        if (!text) return;
        url = URL.createObjectURL(new Blob([text], { type: 'text/vtt' }));
        setCaptionUrl(url);
      })
      .catch(() => null);
    return () => { if (url) URL.revokeObjectURL(url); setCaptionUrl(null); };
  }, [video.id, video.has_captions]);

  useEffect(() => {
    const onChange = () => setIsFullscreen(document.fullscreenElement === wrapRef.current);
    document.addEventListener('fullscreenchange', onChange);
    return () => document.removeEventListener('fullscreenchange', onChange);
  }, []);

  // Tela cheia do contêiner (vídeo + marca d'água), não só do vídeo.
  const toggleFullscreen = useCallback(() => {
    if (document.fullscreenElement) void document.exitFullscreen();
    else void wrapRef.current?.requestFullscreen();
  }, []);

  return (
    <section aria-labelledby="videoaula-titulo" className="space-y-4">
      <button
        type="button"
        onClick={onBack}
        className="inline-flex items-center gap-2 rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:text-slate-200 dark:hover:bg-slate-800"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" /> Voltar para a lista
      </button>
      <h2 id="videoaula-titulo" className="text-xl font-bold text-slate-900 dark:text-white">{video.title}</h2>

      <div ref={wrapRef} className="relative overflow-hidden rounded-2xl bg-black" onContextMenu={(e) => e.preventDefault()}>
        <video
          ref={videoRef}
          onTimeUpdate={aoTocar}
          controls
          playsInline
          crossOrigin="anonymous"
          controlsList="nodownload nofullscreen noremoteplayback"
          disablePictureInPicture
          className="aspect-video w-full"
          aria-label={`Videoaula: ${video.title}`}
        >
          {captionUrl && <track kind="captions" srcLang="pt" label="Português" src={captionUrl} default />}
        </video>
        <Watermark name={studentName} id={studentId} />
        <button
          type="button"
          onClick={toggleFullscreen}
          aria-label={isFullscreen ? 'Sair da tela cheia' : 'Tela cheia'}
          className="absolute right-3 top-3 rounded-lg bg-black/60 p-2 text-white hover:bg-black/80 focus-visible:outline focus-visible:outline-2 focus-visible:outline-white"
        >
          {isFullscreen ? <Minimize className="h-5 w-5" aria-hidden="true" /> : <Maximize className="h-5 w-5" aria-hidden="true" />}
        </button>
      </div>

      {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700 dark:bg-red-950/40 dark:text-red-300">{error}</p>}
      <p className="flex items-center gap-2 text-sm text-slate-600 dark:text-slate-400">
        <Captions className="h-4 w-4" aria-hidden="true" />
        {video.has_captions ? 'Legendas em português disponíveis no botão de legendas do player.' : 'Legendas desta aula em preparação.'}
      </p>
    </section>
  );
}

export default function VideoaulasView({ studentName, studentId }: Props) {
  const [videos, setVideos] = useState<VideoLesson[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<VideoLesson | null>(null);

  useEffect(() => {
    fetch('/api/videos')
      .then(async (r) => {
        if (!r.ok) throw new Error();
        const d = await r.json();
        setVideos(Array.isArray(d.videos) ? d.videos : []);
      })
      .catch(() => setError('Não foi possível carregar as videoaulas.'));
  }, []);

  const groups = useMemo(() => {
    const q = query.trim().toLowerCase();
    const map = new Map<string, VideoLesson[]>();
    for (const v of videos || []) {
      if (q && !`${v.title} ${v.topic || ''}`.toLowerCase().includes(q)) continue;
      const key = v.area;
      if (!map.has(key)) map.set(key, []);
      map.get(key)!.push(v);
    }
    return [...map.entries()];
  }, [videos, query]);

  if (selected) {
    return <div className="animate-view-in"><Player video={selected} studentName={studentName} studentId={studentId} onBack={() => setSelected(null)} /></div>;
  }

  return (
    <section aria-labelledby="videoaulas-titulo" className="animate-view-in space-y-6">
      <div>
        <h2 id="videoaulas-titulo" className="text-xl font-bold text-slate-900 dark:text-white">Videoaulas dos professores</h2>
        <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">Aulas gravadas por professores, com legendas em português</p>
      </div>

      <label className="relative block max-w-md">
        <span className="sr-only">Buscar videoaula</span>
        <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" aria-hidden="true" />
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Buscar por assunto (ex.: função, porcentagem)"
          className="w-full rounded-xl border border-slate-300 bg-white py-2 pl-9 pr-3 text-sm text-slate-900 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
        />
      </label>

      {error && <p role="alert" className="text-sm text-red-600 dark:text-red-400">{error}</p>}
      {!videos && !error && (
        <div className="space-y-3">
          <Skeleton className="h-6 w-32" />
          <CardGridSkeleton count={6} cardClass="h-[76px]" label="Carregando videoaulas" />
        </div>
      )}
      {videos && videos.length === 0 && (
        <p className="text-sm text-slate-600 dark:text-slate-400">As videoaulas estão sendo preparadas e aparecem aqui em breve.</p>
      )}

      {groups.map(([area, list]) => (
        <div key={area} className="space-y-3 animate-view-in">
          <h3 className="text-lg font-semibold text-slate-800 dark:text-slate-100">{area}</h3>
          <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {list.map((v) => (
              <li key={v.id}>
                <button
                  type="button"
                  onClick={() => setSelected(v)}
                  className="flex w-full items-start gap-3 rounded-xl border border-slate-200 bg-white p-4 text-left hover:border-blue-400 hover:shadow-sm focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:border-slate-700 dark:bg-slate-900"
                >
                  <PlayCircle className="mt-0.5 h-6 w-6 shrink-0 text-blue-600 dark:text-blue-400" aria-hidden="true" />
                  <span>
                    <span className="block font-medium text-slate-900 dark:text-white">{v.title}</span>
                    <span className="mt-1 block text-xs text-slate-600 dark:text-slate-400">
                      {formatDuration(v.duration_s)}{v.has_captions ? ' · com legendas' : ''}
                    </span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      ))}
    </section>
  );
}
