import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import Hls from 'hls.js';
import {
  ArrowLeft, Captions, CheckCircle2, ChevronDown, ChevronLeft, ChevronRight, Clock,
  Maximize, Minimize, PlayCircle, RotateCcw, Search,
} from 'lucide-react';
import { CardGridSkeleton, Skeleton } from './Skeleton';
import { getApiAuthToken } from '../lib/authFetch';
import { registrarEstudo } from '../lib/ofensiva';
import { supabase } from '../lib/supabase';
import { nomeDaAula } from '../lib/videoaulas';

interface VideoLesson {
  id: string;
  title: string;
  area: string;
  topic: string | null;
  teacher?: string | null;
  duration_s: number;
  has_captions: boolean;
}

interface Progresso {
  position_s: number;
  completed_at: string | null;
  updated_at: string;
}

type MapaProgresso = Record<string, Progresso>;

interface Props {
  studentName: string;
  studentId: string;
}

/** A partir daqui a aula conta como assistida até o fim (créditos e despedida costumam ficar nos últimos segundos). */
const FIM = 0.95;
const PROFESSOR_PADRAO = 'Anderson Gleryston';

const formatDuration = (s: number) => {
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = Math.round(s % 60);
  return h ? `${h}h${String(m).padStart(2, '0')}` : `${m}:${String(r).padStart(2, '0')}`;
};

const formatTotal = (s: number) => {
  const h = Math.floor(s / 3600);
  const m = Math.round((s % 3600) / 60);
  return h ? `${h}h ${m}min` : `${m}min`;
};

const assuntoDe = (v: VideoLesson) => v.topic || 'Outros assuntos';
const professorDe = (v: VideoLesson) => v.teacher || PROFESSOR_PADRAO;
const iniciais = (nome: string) => nome.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0]).join('').toUpperCase();
const concluida = (p?: Progresso) => Boolean(p?.completed_at);
const fracaoAssistida = (v: VideoLesson, p?: Progresso) =>
  concluida(p) ? 1 : v.duration_s > 0 ? Math.min(1, (p?.position_s || 0) / v.duration_s) : 0;

function Avatar({ nome, tamanho = 'h-10 w-10 text-sm' }: { nome: string; tamanho?: string }) {
  return (
    <span aria-hidden="true" className={`${tamanho} inline-flex shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-blue-600 to-indigo-600 font-bold text-white shadow-sm`}>
      {iniciais(nome)}
    </span>
  );
}

function BarraProgresso({ valor, rotulo }: { valor: number; rotulo: string }) {
  const pct = Math.round(valor * 100);
  return (
    <div role="progressbar" aria-label={rotulo} aria-valuemin={0} aria-valuemax={100} aria-valuenow={pct} className="h-1.5 w-full overflow-hidden rounded-full bg-slate-200 dark:bg-slate-700">
      <div className="h-full rounded-full bg-emerald-500 transition-[width] duration-500" style={{ width: `${pct}%` }} />
    </div>
  );
}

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

interface PlayerProps {
  video: VideoLesson;
  doAssunto: VideoLesson[];
  progresso: MapaProgresso;
  studentName: string;
  studentId: string;
  onBack: () => void;
  onSelect: (v: VideoLesson) => void;
  onProgresso: (v: VideoLesson, position_s: number, terminou: boolean) => void;
}

function Player({ video, doAssunto, progresso, studentName, studentId, onBack, onSelect, onProgresso }: PlayerProps) {
  const wrapRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const listaRef = useRef<HTMLOListElement>(null);
  const [error, setError] = useState<string | null>(null);
  const [captionUrl, setCaptionUrl] = useState<string | null>(null);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [fimDaAula, setFimDaAula] = useState(false);

  const p = progresso[video.id];
  const feita = concluida(p);
  const idx = doAssunto.findIndex((v) => v.id === video.id);
  const anterior = idx > 0 ? doAssunto[idx - 1] : null;
  const proxima = idx >= 0 && idx < doAssunto.length - 1 ? doAssunto[idx + 1] : null;
  const professor = professorDe(video);
  const feitasNoAssunto = doAssunto.filter((v) => concluida(progresso[v.id])).length;

  // Ofensiva: conta depois de 1 minuto de vídeo tocando de verdade (não pulando).
  const assistido = useRef({ segundos: 0, ultimo: -1, contou: false, salvoEm: 0, terminou: false });
  // Posição inicial lida uma vez por aula (o progresso muda enquanto o vídeo toca).
  const retomarDe = useRef(0);

  useEffect(() => {
    assistido.current = { segundos: 0, ultimo: -1, contou: false, salvoEm: 0, terminou: false };
    const pos = progresso[video.id]?.position_s || 0;
    retomarDe.current = !concluida(progresso[video.id]) && pos > 10 && pos < video.duration_s * FIM ? pos : 0;
    setFimDaAula(false);
    window.scrollTo({ top: 0, behavior: 'smooth' });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [video.id]);

  const salvar = useCallback((terminou: boolean) => {
    // Ao sair da aula o <video> já saiu da tela: usa o último tempo visto.
    const agora = videoRef.current?.currentTime ?? assistido.current.ultimo;
    if (agora < 0) return;
    onProgresso(video, Math.floor(agora), terminou);
  }, [onProgresso, video]);

  const aoTocar = () => {
    const v = videoRef.current;
    const a = assistido.current;
    if (!v) return;
    const passo = v.currentTime - a.ultimo;
    if (a.ultimo >= 0 && passo > 0 && passo < 2) a.segundos += passo;
    a.ultimo = v.currentTime;
    if (!a.contou && a.segundos >= 60) { a.contou = true; registrarEstudo(); }
    const dur = v.duration || video.duration_s;
    if (!a.terminou && dur > 0 && v.currentTime >= dur * FIM) {
      a.terminou = true;
      registrarEstudo();
      salvar(true);
      return;
    }
    // Guarda onde parou a cada 15 s de vídeo.
    if (Math.abs(v.currentTime - a.salvoEm) >= 15) { a.salvoEm = v.currentTime; salvar(false); }
  };

  const aoTerminar = () => {
    if (!assistido.current.terminou) { assistido.current.terminou = true; registrarEstudo(); }
    salvar(true);
    setFimDaAula(true);
  };

  // Salva a posição ao sair da aula ou fechar a aba.
  useEffect(() => {
    const sair = () => salvar(assistido.current.terminou);
    window.addEventListener('pagehide', sair);
    return () => { window.removeEventListener('pagehide', sair); sair(); };
  }, [salvar]);

  useEffect(() => {
    const el = videoRef.current;
    if (!el) return;
    setError(null);
    const src = `/api/videos/${video.id}/playlist.m3u8`;
    let hls: Hls | null = null;
    const retomar = () => { if (retomarDe.current) el.currentTime = retomarDe.current; };
    el.addEventListener('loadedmetadata', retomar, { once: true });
    if (Hls.isSupported()) {
      hls = new Hls({
        // Playlist e chave vêm da nossa API e precisam do login; os pedaços vêm do armazenamento com link assinado.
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
    return () => { el.removeEventListener('loadedmetadata', retomar); hls?.destroy(); };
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

  // Deixa a aula atual visível na lista lateral.
  useEffect(() => {
    listaRef.current?.querySelector('[aria-current="true"]')?.scrollIntoView({ block: 'nearest' });
  }, [video.id]);

  // Tela cheia do contêiner (vídeo + marca d'água), não só do vídeo.
  const toggleFullscreen = useCallback(() => {
    if (document.fullscreenElement) void document.exitFullscreen();
    else void wrapRef.current?.requestFullscreen();
  }, []);

  const rever = () => {
    const v = videoRef.current;
    setFimDaAula(false);
    if (v) { v.currentTime = 0; void v.play(); }
  };

  return (
    <section aria-labelledby="videoaula-titulo" className="space-y-4">
      <nav aria-label="Caminho" className="flex flex-wrap items-center gap-1 text-sm">
        <button
          type="button"
          onClick={onBack}
          className="inline-flex items-center gap-1.5 rounded-lg px-2 py-1.5 font-medium text-blue-700 hover:bg-blue-50 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:text-blue-300 dark:hover:bg-slate-800"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" /> Videoaulas
        </button>
        <ChevronRight className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <span className="text-slate-600 dark:text-slate-400">{video.area}</span>
        <ChevronRight className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <span className="font-medium text-slate-800 dark:text-slate-200">{assuntoDe(video)}</span>
      </nav>

      <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_320px]">
        <div className="min-w-0 space-y-4">
          <div ref={wrapRef} className="relative overflow-hidden rounded-2xl bg-black shadow-lg ring-1 ring-black/5" onContextMenu={(e) => e.preventDefault()}>
            <video
              ref={videoRef}
              onTimeUpdate={aoTocar}
              onPause={() => salvar(assistido.current.terminou)}
              onEnded={aoTerminar}
              onPlay={() => setFimDaAula(false)}
              controls
              playsInline
              crossOrigin="anonymous"
              controlsList="nodownload nofullscreen noremoteplayback"
              disablePictureInPicture
              className="aspect-video w-full"
              aria-label={`Videoaula: ${nomeDaAula(video)}`}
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

            {fimDaAula && (
              <div role="status" className="animate-fade-in absolute inset-0 flex flex-col items-center justify-center gap-4 bg-slate-950/85 p-6 text-center text-white">
                <CheckCircle2 className="h-12 w-12 text-emerald-400" aria-hidden="true" />
                <div>
                  <p className="text-lg font-bold">Aula concluída</p>
                  {proxima && <p className="mt-1 text-sm text-slate-300">Próxima: {nomeDaAula(proxima)}</p>}
                </div>
                <div className="flex flex-wrap justify-center gap-2">
                  <button type="button" onClick={rever} className="inline-flex items-center gap-2 rounded-xl bg-white/10 px-4 py-2 text-sm font-semibold hover:bg-white/20 focus-visible:outline focus-visible:outline-2 focus-visible:outline-white">
                    <RotateCcw className="h-4 w-4" aria-hidden="true" /> Rever
                  </button>
                  {proxima ? (
                    <button type="button" onClick={() => onSelect(proxima)} className="inline-flex items-center gap-2 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold hover:bg-blue-500 focus-visible:outline focus-visible:outline-2 focus-visible:outline-white">
                      Próxima aula <ChevronRight className="h-4 w-4" aria-hidden="true" />
                    </button>
                  ) : (
                    <button type="button" onClick={onBack} className="inline-flex items-center gap-2 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold hover:bg-blue-500 focus-visible:outline focus-visible:outline-2 focus-visible:outline-white">
                      Ver outras aulas
                    </button>
                  )}
                </div>
              </div>
            )}
          </div>

          {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700 dark:bg-red-950/40 dark:text-red-300">{error}</p>}

          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-slate-800 dark:bg-slate-900">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="min-w-0">
                <p className="text-xs font-semibold uppercase tracking-wide text-blue-700 dark:text-blue-300">{video.area} · {assuntoDe(video)}</p>
                <h2 id="videoaula-titulo" className="mt-1 text-xl font-bold text-slate-900 dark:text-white sm:text-2xl">{nomeDaAula(video)}</h2>
              </div>
              {feita ? (
                <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-3 py-1 text-sm font-semibold text-emerald-700 dark:bg-emerald-950/50 dark:text-emerald-300">
                  <CheckCircle2 className="h-4 w-4" aria-hidden="true" /> Concluída
                </span>
              ) : (
                <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100 px-3 py-1 text-sm font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300">
                  Assista até o fim para concluir
                </span>
              )}
            </div>

            <div className="mt-4 flex items-center gap-3 border-t border-slate-100 pt-4 dark:border-slate-800">
              <Avatar nome={professor} />
              <div>
                <p className="text-xs text-slate-500 dark:text-slate-400">Professor</p>
                <p className="font-semibold text-slate-900 dark:text-white">{professor}</p>
              </div>
            </div>

            <ul className="mt-4 flex flex-wrap gap-2 text-sm text-slate-600 dark:text-slate-300">
              <li className="inline-flex items-center gap-1.5 rounded-lg bg-slate-50 px-2.5 py-1 dark:bg-slate-800">
                <Clock className="h-4 w-4" aria-hidden="true" /> {formatDuration(video.duration_s)}
              </li>
              <li className="inline-flex items-center gap-1.5 rounded-lg bg-slate-50 px-2.5 py-1 dark:bg-slate-800">
                <Captions className="h-4 w-4" aria-hidden="true" /> {video.has_captions ? 'Legendas em português' : 'Legendas em preparação'}
              </li>
              {idx >= 0 && (
                <li className="inline-flex items-center gap-1.5 rounded-lg bg-slate-50 px-2.5 py-1 dark:bg-slate-800">
                  Aula {idx + 1} de {doAssunto.length} do assunto
                </li>
              )}
            </ul>

            <div className="mt-5 flex flex-wrap justify-between gap-2">
              <button
                type="button"
                disabled={!anterior}
                onClick={() => anterior && onSelect(anterior)}
                className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                <ChevronLeft className="h-4 w-4" aria-hidden="true" /> Anterior
              </button>
              <button
                type="button"
                disabled={!proxima}
                onClick={() => proxima && onSelect(proxima)}
                className="inline-flex items-center gap-1.5 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500"
              >
                Próxima aula <ChevronRight className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>

        <aside aria-labelledby="lista-assunto" className="rounded-2xl border border-slate-200 bg-white shadow-sm dark:border-slate-800 dark:bg-slate-900 lg:sticky lg:top-4 lg:self-start">
          <div className="space-y-2 border-b border-slate-100 p-4 dark:border-slate-800">
            <h3 id="lista-assunto" className="font-bold text-slate-900 dark:text-white">{assuntoDe(video)}</h3>
            <p className="text-xs text-slate-500 dark:text-slate-400">{feitasNoAssunto} de {doAssunto.length} aulas concluídas</p>
            <BarraProgresso valor={doAssunto.length ? feitasNoAssunto / doAssunto.length : 0} rotulo={`Progresso em ${assuntoDe(video)}`} />
          </div>
          <ol ref={listaRef} className="max-h-[28rem] overflow-y-auto p-2 lg:max-h-[calc(100vh-12rem)]">
            {doAssunto.map((v, i) => {
              const atual = v.id === video.id;
              const pv = progresso[v.id];
              return (
                <li key={v.id}>
                  <button
                    type="button"
                    aria-current={atual ? 'true' : undefined}
                    onClick={() => onSelect(v)}
                    className={`flex w-full items-center gap-3 rounded-xl p-2.5 text-left text-sm transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 ${atual ? 'bg-blue-50 dark:bg-blue-950/40' : 'hover:bg-slate-50 dark:hover:bg-slate-800'}`}
                  >
                    {concluida(pv) ? (
                      <CheckCircle2 className="h-5 w-5 shrink-0 text-emerald-500" aria-label="Concluída" />
                    ) : (
                      <span className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-full text-[10px] font-bold ${atual ? 'bg-blue-600 text-white' : 'bg-slate-100 text-slate-500 dark:bg-slate-800 dark:text-slate-400'}`}>{i + 1}</span>
                    )}
                    <span className="min-w-0 flex-1">
                      <span className={`block truncate ${atual ? 'font-semibold text-blue-800 dark:text-blue-200' : 'text-slate-800 dark:text-slate-200'}`}>{nomeDaAula(v)}</span>
                      <span className="text-xs text-slate-500 dark:text-slate-400">{formatDuration(v.duration_s)}</span>
                    </span>
                  </button>
                </li>
              );
            })}
          </ol>
        </aside>
      </div>
    </section>
  );
}

function CartaoAula({ v, p, numero, onSelect }: { v: VideoLesson; p?: Progresso; numero: number; onSelect: (v: VideoLesson) => void }) {
  const feita = concluida(p);
  const fracao = fracaoAssistida(v, p);
  return (
    <li>
      <button
        type="button"
        onClick={() => onSelect(v)}
        className="group flex h-full w-full items-start gap-3 rounded-xl border border-slate-200 bg-white p-3.5 text-left transition-all hover:-translate-y-0.5 hover:border-blue-400 hover:shadow-md focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:border-slate-700 dark:bg-slate-900 dark:hover:border-blue-500"
      >
        {feita ? (
          <CheckCircle2 className="mt-0.5 h-6 w-6 shrink-0 text-emerald-500" aria-hidden="true" />
        ) : (
          <PlayCircle className="mt-0.5 h-6 w-6 shrink-0 text-blue-600 transition-transform group-hover:scale-110 dark:text-blue-400" aria-hidden="true" />
        )}
        <span className="min-w-0 flex-1">
          <span className="block font-medium text-slate-900 dark:text-white">
            <span className="sr-only">Aula {numero}: </span>{nomeDaAula(v)}
          </span>
          <span className="mt-1 flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
            <span>{formatDuration(v.duration_s)}</span>
            {feita && <span className="font-semibold text-emerald-600 dark:text-emerald-400">Concluída</span>}
            {!feita && fracao > 0 && <span className="font-semibold text-blue-600 dark:text-blue-400">Em andamento</span>}
          </span>
          {!feita && fracao > 0 && <span className="mt-2 block"><BarraProgresso valor={fracao} rotulo={`Quanto você assistiu de ${nomeDaAula(v)}`} /></span>}
        </span>
      </button>
    </li>
  );
}

export default function VideoaulasView({ studentName, studentId }: Props) {
  const [videos, setVideos] = useState<VideoLesson[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [area, setArea] = useState<string | null>(null);
  const [selected, setSelected] = useState<VideoLesson | null>(null);
  const [progresso, setProgresso] = useState<MapaProgresso>({});
  const [abertos, setAbertos] = useState<Set<string>>(new Set());
  const userId = useRef<string | null>(null);
  const progressoRef = useRef<MapaProgresso>({});

  useEffect(() => {
    fetch('/api/videos')
      .then(async (r) => {
        if (!r.ok) throw new Error();
        const d = await r.json();
        setVideos(Array.isArray(d.videos) ? d.videos : []);
      })
      .catch(() => setError('Não foi possível carregar as videoaulas.'));

    // Progresso do aluno (o que já terminou e onde parou).
    (async () => {
      const { data: { session } } = await supabase.auth.getSession();
      userId.current = session?.user?.id || null;
      if (!userId.current) return;
      const { data } = await supabase.from('video_progress').select('video_id, position_s, completed_at, updated_at');
      const mapa: MapaProgresso = {};
      for (const r of data || []) mapa[r.video_id] = { position_s: r.position_s, completed_at: r.completed_at, updated_at: r.updated_at };
      progressoRef.current = { ...mapa, ...progressoRef.current };
      setProgresso(progressoRef.current);
    })().catch(() => null);
  }, []);

  const salvarProgresso = useCallback((v: VideoLesson, position_s: number, terminou: boolean) => {
    const uid = userId.current;
    if (!uid) return;
    const antes = progressoRef.current[v.id];
    // Quem já concluiu continua concluído, mesmo revendo a aula.
    const completed_at = antes?.completed_at || (terminou ? new Date().toISOString() : null);
    const pos = terminou ? 0 : Math.max(0, position_s);
    if (antes && antes.position_s === pos && antes.completed_at === completed_at) return;
    const novo = { position_s: pos, completed_at, updated_at: new Date().toISOString() };
    progressoRef.current = { ...progressoRef.current, [v.id]: novo };
    setProgresso(progressoRef.current);
    void supabase.from('video_progress').upsert(
      { user_id: uid, video_id: v.id, ...novo },
      { onConflict: 'user_id,video_id' },
    ).then(() => null);
  }, []);

  const areas = useMemo<string[]>(() => [...new Set<string>((videos || []).map((v) => v.area))], [videos]);
  const areaAtiva = area && areas.includes(area) ? area : areas[0] || null;

  // Assuntos da área, na ordem do catálogo, cada um com suas aulas.
  const assuntos = useMemo(() => {
    const map = new Map<string, VideoLesson[]>();
    for (const v of videos || []) {
      if (v.area !== areaAtiva) continue;
      const k = assuntoDe(v);
      if (!map.has(k)) map.set(k, []);
      map.get(k)!.push(v);
    }
    return [...map.entries()].sort((a, b) => (a[0] === 'Outros assuntos' ? 1 : b[0] === 'Outros assuntos' ? -1 : a[0].localeCompare(b[0], 'pt-BR')));
  }, [videos, areaAtiva]);

  const busca = query.trim().toLowerCase();
  const filtrados = useMemo(() => {
    if (!busca) return assuntos;
    return assuntos
      .map(([k, list]) => [k, k.toLowerCase().includes(busca) ? list : list.filter((v) => `${v.title} ${v.topic || ''}`.toLowerCase().includes(busca))] as [string, VideoLesson[]])
      .filter(([, list]) => list.length);
  }, [assuntos, busca]);

  const continuar = useMemo(() => {
    const emAndamento = (videos || [])
      .filter((v) => { const p = progresso[v.id]; return p && !p.completed_at && p.position_s > 10; })
      .sort((a, b) => progresso[b.id].updated_at.localeCompare(progresso[a.id].updated_at));
    return emAndamento[0] || null;
  }, [videos, progresso]);

  const daArea = useMemo(() => (videos || []).filter((v) => v.area === areaAtiva), [videos, areaAtiva]);
  const feitasArea = daArea.filter((v) => concluida(progresso[v.id])).length;
  const totalArea = daArea.reduce((s, v) => s + v.duration_s, 0);
  const professores: string[] = [...new Set<string>(daArea.map((v) => professorDe(v)))];

  const abrir = (v: VideoLesson) => setSelected(v);
  const alternar = (k: string) => setAbertos((prev) => {
    const n = new Set(prev);
    if (n.has(k)) n.delete(k); else n.add(k);
    return n;
  });

  if (selected) {
    const doAssunto = (videos || []).filter((v) => v.area === selected.area && assuntoDe(v) === assuntoDe(selected));
    return (
      <div className="animate-view-in" key={selected.id}>
        <Player
          video={selected}
          doAssunto={doAssunto}
          progresso={progresso}
          studentName={studentName}
          studentId={studentId}
          onBack={() => setSelected(null)}
          onSelect={abrir}
          onProgresso={salvarProgresso}
        />
      </div>
    );
  }

  return (
    <section aria-labelledby="videoaulas-titulo" className="animate-view-in space-y-6">
      <div>
        <h2 id="videoaulas-titulo" className="text-xl font-bold text-slate-900 dark:text-white">Videoaulas dos professores</h2>
        <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">Aulas gravadas, com legendas em português. Assista até o fim para marcar como concluída</p>
      </div>

      {error && <p role="alert" className="text-sm text-red-600 dark:text-red-400">{error}</p>}
      {!videos && !error && (
        <div className="space-y-3">
          <Skeleton className="h-28 w-full rounded-2xl" />
          <CardGridSkeleton count={6} cardClass="h-[76px]" label="Carregando videoaulas" />
        </div>
      )}
      {videos && videos.length === 0 && (
        <p className="text-sm text-slate-600 dark:text-slate-400">As videoaulas estão sendo preparadas e aparecem aqui em breve.</p>
      )}

      {videos && videos.length > 0 && (
        <>
          {areas.length > 1 && (
            <div role="tablist" aria-label="Área" className="flex flex-wrap gap-2">
              {areas.map((a) => (
                <button
                  key={a}
                  type="button"
                  role="tab"
                  aria-selected={a === areaAtiva}
                  onClick={() => { setArea(a); setAbertos(new Set()); }}
                  className={`rounded-full px-4 py-1.5 text-sm font-semibold transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 ${a === areaAtiva ? 'bg-blue-600 text-white shadow-sm' : 'bg-slate-100 text-slate-700 hover:bg-slate-200 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700'}`}
                >
                  {a}
                </button>
              ))}
            </div>
          )}

          <div className="grid gap-4 md:grid-cols-2">
            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm dark:border-slate-800 dark:bg-slate-900">
              <div className="flex items-center gap-3">
                <Avatar nome={professores[0] || PROFESSOR_PADRAO} tamanho="h-12 w-12 text-base" />
                <div className="min-w-0">
                  <p className="text-xs text-slate-500 dark:text-slate-400">{professores.length > 1 ? 'Professores' : 'Professor'} de {areaAtiva}</p>
                  <p className="truncate font-bold text-slate-900 dark:text-white">{professores.join(', ')}</p>
                  <p className="text-xs text-slate-500 dark:text-slate-400">{daArea.length} aulas · {assuntos.length} assuntos · {formatTotal(totalArea)} de conteúdo</p>
                </div>
              </div>
              <div className="mt-4 space-y-1.5">
                <div className="flex justify-between text-xs">
                  <span className="font-medium text-slate-700 dark:text-slate-300">Seu progresso</span>
                  <span className="text-slate-500 dark:text-slate-400">{feitasArea} de {daArea.length} concluídas</span>
                </div>
                <BarraProgresso valor={daArea.length ? feitasArea / daArea.length : 0} rotulo={`Progresso em ${areaAtiva}`} />
              </div>
            </div>

            {continuar ? (
              <button
                type="button"
                onClick={() => abrir(continuar)}
                className="group flex items-center gap-4 rounded-2xl bg-gradient-to-br from-blue-600 to-indigo-700 p-5 text-left text-white shadow-sm transition-transform hover:-translate-y-0.5 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500"
              >
                <PlayCircle className="h-12 w-12 shrink-0 transition-transform group-hover:scale-110" aria-hidden="true" />
                <span className="min-w-0 flex-1">
                  <span className="block text-xs font-semibold uppercase tracking-wide text-blue-100">Continuar de onde parou</span>
                  <span className="mt-0.5 block truncate text-lg font-bold">{nomeDaAula(continuar)}</span>
                  <span className="block text-sm text-blue-100">{assuntoDe(continuar)} · parou em {formatDuration(progresso[continuar.id].position_s)}</span>
                </span>
              </button>
            ) : (
              <div className="flex items-center gap-4 rounded-2xl border border-dashed border-slate-300 p-5 text-sm text-slate-600 dark:border-slate-700 dark:text-slate-400">
                <PlayCircle className="h-10 w-10 shrink-0 text-blue-500" aria-hidden="true" />
                Escolha um assunto abaixo para começar. O ApexEnem guarda onde você parou em cada aula
              </div>
            )}
          </div>

          <label className="relative block max-w-md">
            <span className="sr-only">Buscar videoaula</span>
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" aria-hidden="true" />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Buscar por assunto ou aula (ex.: porcentagem)"
              className="w-full rounded-xl border border-slate-300 bg-white py-2 pl-9 pr-3 text-sm text-slate-900 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-500 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
            />
          </label>

          {busca && filtrados.length === 0 && (
            <p className="text-sm text-slate-600 dark:text-slate-400">Nenhuma aula encontrada para "{query.trim()}".</p>
          )}

          <div className="space-y-3">
            {filtrados.map(([assunto, list]) => {
              const aberto = Boolean(busca) || abertos.has(assunto);
              const feitas = list.filter((v) => concluida(progresso[v.id])).length;
              const painel = `assunto-${assunto.replace(/\W+/g, '-')}`;
              return (
                <div key={assunto} className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm dark:border-slate-800 dark:bg-slate-900">
                  <h3>
                    <button
                      type="button"
                      aria-expanded={aberto}
                      aria-controls={painel}
                      onClick={() => alternar(assunto)}
                      className="flex w-full items-center gap-4 p-4 text-left hover:bg-slate-50 focus-visible:outline focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-blue-500 dark:hover:bg-slate-800/60"
                    >
                      <span className="min-w-0 flex-1">
                        <span className="flex items-center gap-2 font-semibold text-slate-900 dark:text-white">
                          {assunto}
                          {feitas === list.length && <CheckCircle2 className="h-4 w-4 text-emerald-500" aria-label="Assunto concluído" />}
                        </span>
                        <span className="mt-1 block text-xs text-slate-500 dark:text-slate-400">
                          {list.length} {list.length === 1 ? 'aula' : 'aulas'} · {formatTotal(list.reduce((s, v) => s + v.duration_s, 0))} · {feitas} concluída{feitas === 1 ? '' : 's'}
                        </span>
                        <span className="mt-2 block max-w-xs"><BarraProgresso valor={list.length ? feitas / list.length : 0} rotulo={`Progresso em ${assunto}`} /></span>
                      </span>
                      <ChevronDown className={`h-5 w-5 shrink-0 text-slate-400 transition-transform duration-200 ${aberto ? 'rotate-180' : ''}`} aria-hidden="true" />
                    </button>
                  </h3>
                  {aberto && (
                    <ul id={painel} className="animate-view-in grid gap-3 border-t border-slate-100 p-4 sm:grid-cols-2 lg:grid-cols-3 dark:border-slate-800">
                      {list.map((v, i) => <React.Fragment key={v.id}><CartaoAula v={v} p={progresso[v.id]} numero={i + 1} onSelect={abrir} /></React.Fragment>)}
                    </ul>
                  )}
                </div>
              );
            })}
          </div>
        </>
      )}
    </section>
  );
}
