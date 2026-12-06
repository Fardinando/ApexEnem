import React, { useState, useMemo, useEffect } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { Sparkles, BookOpen, PenLine, BarChart3, Users, ArrowRight, ChevronDown, Brain, Shield, Zap, MapPin, ChevronRight, X } from 'lucide-react';
import { REGIONS, REGION_COLORS, STATES, getStatesByRegion, getCitiesByState, type RegionBR } from '../data/brazil-locations';
import Logo from './Logo';
import MarmitaCodeCredit from './MarmitaCodeCredit';
import { RepertoireSearch } from './RepertoiresView';
import { REGION_MAP_DATA, BRAZIL_VIEWBOX, getStateBBox } from '../data/brazil-map-paths';
import { CITY_COORDINATES } from '../data/brazil-city-coordinates';

function projectCityToSVG(lat: number, lon: number, stateCode: string): { x: number; y: number } | null {
  if (!isFinite(lat) || !isFinite(lon)) return null;
  const bbox = getStateBBox(stateCode);
  if (!bbox) return null;
  const pad = 4;
  const xMin = bbox.minX + pad;
  const xMax = bbox.maxX - pad;
  const yMin = bbox.minY + pad;
  const yMax = bbox.maxY - pad;
  const lonMin = -74.0, lonMax = -34.8;
  const latMin = -33.7, latMax = 5.3;
  const nx = (lon - lonMin) / (lonMax - lonMin);
  const yMercTop = Math.log(Math.tan((Math.PI / 2) + (latMax * Math.PI / 360)));
  const yMercBot = Math.log(Math.tan((Math.PI / 2) + (latMin * Math.PI / 360)));
  const yMercCur = Math.log(Math.tan((Math.PI / 2) + (lat * Math.PI / 360)));
  const ny = (yMercTop - yMercCur) / (yMercTop - yMercBot);
  const x = xMin + nx * (xMax - xMin);
  const y = yMin + ny * (yMax - yMin);
  if (!isFinite(x) || !isFinite(y)) return null;
  return { x, y };
}

function CascataMap({ onRegionSelect }: { onRegionSelect?: (r: string, s: string, c: string) => void }) {
  const [hoveredElement, setHoveredElement] = useState<string | null>(null);
  const [selectedRegion, setSelectedRegion] = useState<string | null>(null);
  const [selectedState, setSelectedState] = useState<string | null>(null);
  const [selectedCity, setSelectedCity] = useState<string | null>(null);
  const [stats, setStats] = useState<{ totalUsers: number; regionCounts: Record<string, number>; stateCounts: Record<string, number>; cityCounts: Record<string, number> } | null>(null);

  useEffect(() => {
    fetch('/api/stats')
      .then(r => r.json())
      .then(setStats)
      .catch(() => {});
  }, []);

  const statesInRegion = useMemo(
    () => selectedRegion ? getStatesByRegion(selectedRegion) : [],
    [selectedRegion]
  );
  const selectedStateObj = useMemo(
    () => selectedState ? STATES.find(s => s.code === selectedState) : null,
    [selectedState]
  );
  const citiesInState = useMemo(
    () => selectedStateObj ? selectedStateObj.cities : [],
    [selectedStateObj]
  );

  const currentViewBox = useMemo(() => {
    if (selectedState && selectedRegion) {
      const bbox = getStateBBox(selectedState);
      if (bbox) {
        const pad = 12;
        const w = bbox.maxX - bbox.minX + pad * 2;
        const h = bbox.maxY - bbox.minY + pad * 2;
        return `${bbox.minX - pad} ${bbox.minY - pad} ${w} ${h}`;
      }
      const regionData = REGION_MAP_DATA[selectedRegion];
      const stateData = regionData?.states.find(s => s.code === selectedState);
      if (stateData && regionData) {
        const [x, y] = regionData.viewBox.split(' ').map(Number);
        const sx = stateData.labelX - 40;
        const sy = stateData.labelY - 35;
        return `${Math.max(x, sx)} ${Math.max(y, sy)} 85 75`;
      }
    }
    if (selectedRegion && REGION_MAP_DATA[selectedRegion]) {
      return REGION_MAP_DATA[selectedRegion].viewBox;
    }
    return BRAZIL_VIEWBOX;
  }, [selectedRegion, selectedState]);

  const handleRegionClick = (region: string) => {
    setSelectedRegion(region);
    setSelectedState(null);
    setSelectedCity(null);
  };

  const handleStateClick = (stateCode: string) => {
    setSelectedState(stateCode);
    setSelectedCity(null);
  };

  const handleCityClick = (city: string) => {
    setSelectedCity(city);
    onRegionSelect?.(selectedRegion!, selectedState!, city);
  };

  const handleBack = () => {
    if (selectedCity) { setSelectedCity(null); }
    else if (selectedState) { setSelectedState(null); }
    else if (selectedRegion) { setSelectedRegion(null); }
  };

  const regionColors: Record<string, string> = {
    Norte: '#22c55e',
    Nordeste: '#f59e0b',
    'Centro-Oeste': '#3b82f6',
    Sudeste: '#ef4444',
    Sul: '#8b5cf6',
  };

  return (
    <div className="bg-white dark:bg-[#1e293b] rounded-3xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm overflow-hidden">
      <div className="flex items-center justify-between mb-4">
        <div className="flex items-center gap-2">
          <MapPin className="h-4 w-4 text-blue-600" />
          <span className="text-sm font-bold text-slate-800 dark:text-slate-100">
            {!selectedRegion
              ? 'Explore o Brasil'
              : !selectedState
                ? `${selectedRegion} — Clique em um estado`
                : !selectedCity
                  ? `${selectedStateObj?.name} — Escolha uma cidade`
                  : `${selectedCity}, ${selectedStateObj?.name}`}
            {stats && stats.totalUsers > 0 && (
              <span className="ml-2 text-[10px] font-normal text-slate-400">({stats.totalUsers} {stats.totalUsers === 1 ? 'aluno' : 'alunos'})</span>
            )}
          </span>
        </div>
        {(selectedRegion || selectedState || selectedCity) && (
          <button onClick={handleBack} className="text-xs text-blue-600 hover:text-blue-700 font-bold flex items-center gap-1 cursor-pointer">
            <ChevronRight className="h-3 w-3 rotate-180" /> Voltar
          </button>
        )}
      </div>

      <div className="flex flex-col items-center gap-6">
        {/* SVG Map */}
        <div className="w-full flex justify-center">
          <svg
            viewBox={currentViewBox}
            className="w-full max-w-2xl transition-[viewBox] duration-700 ease-in-out"
            xmlns="http://www.w3.org/2000/svg"
            style={{ aspectRatio: '4/3' }}
          >
            <defs>
              <filter id="map-glow">
                <feGaussianBlur stdDeviation="2" result="blur" />
                <feMerge>
                  <feMergeNode in="blur" />
                  <feMergeNode in="SourceGraphic" />
                </feMerge>
              </filter>
            </defs>

            {!selectedRegion && REGIONS.map((region) => {
              const data = REGION_MAP_DATA[region];
              if (!data) return null;
              const isHovered = hoveredElement === region;
              return (
                <g
                  key={region}
                  onMouseEnter={() => setHoveredElement(region)}
                  onMouseLeave={() => setHoveredElement(null)}
                  onClick={() => handleRegionClick(region)}
                  className="cursor-pointer"
                  style={{ filter: isHovered ? 'url(#map-glow)' : 'none' }}
                >
                  {data.states.map((state) => (
                    <path
                      key={state.code}
                      d={state.path}
                      fill={data.color}
                      fillOpacity={isHovered ? 0.55 : 0.3}
                      stroke={data.color}
                      strokeWidth={isHovered ? 1.2 : 0.6}
                      strokeOpacity={0.7}
                      strokeLinejoin="round"
                      className="transition-all duration-300"
                    />
                  ))}
                  <text
                    x={data.states.reduce((a, s) => a + s.labelX, 0) / data.states.length}
                    y={data.states.reduce((a, s) => a + s.labelY, 0) / data.states.length - 5}
                    textAnchor="middle"
                    fill={isHovered ? data.color : '#64748b'}
                    fontSize={isHovered ? '12' : '9'}
                    fontWeight="700"
                    fontFamily="system-ui, sans-serif"
                    className="pointer-events-none select-none transition-all duration-300"
                  >
                    {region}
                  </text>
                  {stats && (
                    <text
                      x={data.states.reduce((a, s) => a + s.labelX, 0) / data.states.length}
                      y={data.states.reduce((a, s) => a + s.labelY, 0) / data.states.length + 8}
                      textAnchor="middle"
                      fill={isHovered ? data.color : '#94a3b8'}
                      fontSize="8"
                      fontWeight="700"
                      fontFamily="system-ui, sans-serif"
                      className="pointer-events-none select-none"
                    >
                      {stats.regionCounts?.[region] || 0} alunos
                    </text>
                  )}
                </g>
              );
            })}

            {selectedRegion && !selectedState && REGION_MAP_DATA[selectedRegion] && (
              <>
                {REGION_MAP_DATA[selectedRegion].states.map((state) => {
                  const isHovered = hoveredElement === state.code;
                  const regionColor = REGION_MAP_DATA[selectedRegion].color;
                  const bbox = getStateBBox(state.code);
                  const stateW = bbox ? bbox.maxX - bbox.minX : 80;
                  const scale = Math.min(1, stateW / 90);
                  const codeFs = Math.max(3, Math.round(5 + scale * 4));
                  const nameFs = Math.max(2, Math.round(2.5 + scale * 2));
                  const countFs = Math.max(2, Math.round(2.5 + scale * 2));
                  return (
                    <g
                      key={state.code}
                      onMouseEnter={() => setHoveredElement(state.code)}
                      onMouseLeave={() => setHoveredElement(null)}
                      onClick={() => handleStateClick(state.code)}
                      className="cursor-pointer"
                      style={{ filter: isHovered ? 'url(#map-glow)' : 'none' }}
                    >
                      <path
                        d={state.path}
                        fill={regionColor}
                        fillOpacity={isHovered ? 0.6 : 0.35}
                        stroke={regionColor}
                        strokeWidth={isHovered ? 2 : 1}
                        strokeOpacity={0.8}
                        strokeLinejoin="round"
                        className="transition-all duration-300"
                      />
                      <text
                        x={state.labelX}
                        y={state.labelY - 3}
                        textAnchor="middle"
                        fill={isHovered ? regionColor : '#334155'}
                        fontSize={isHovered ? codeFs + 2 : codeFs}
                        fontWeight="700"
                        fontFamily="system-ui, sans-serif"
                        className="pointer-events-none select-none transition-all duration-300"
                      >
                        {state.code}
                      </text>
                      <text
                        x={state.labelX}
                        y={state.labelY + 4}
                        textAnchor="middle"
                        fill={isHovered ? '#1e293b' : '#64748b'}
                        fontSize={nameFs}
                        fontFamily="system-ui, sans-serif"
                        className="pointer-events-none select-none transition-all duration-300"
                      >
                        {state.name}
                      </text>
                      {stats && (
                        <text
                          x={state.labelX}
                          y={state.labelY + 4 + nameFs + 1}
                          textAnchor="middle"
                          fill={regionColor}
                          fontSize={countFs}
                          fontWeight="700"
                          fontFamily="system-ui, sans-serif"
                          className="pointer-events-none select-none"
                        >
                          {stats.stateCounts?.[state.code] || 0} alunos
                        </text>
                      )}
                    </g>
                  );
                })}
              </>
            )}

            {selectedRegion && selectedState && selectedStateObj && (
              <>
                {(() => {
                  const regionColor = REGION_MAP_DATA[selectedRegion]?.color || '#3b82f6';
                  const statePathData = REGION_MAP_DATA[selectedRegion]?.states.find(s => s.code === selectedState);
                  if (statePathData) {
                    return (
                      <path
                        d={statePathData.path}
                        fill={regionColor}
                        fillOpacity={0.25}
                        stroke={regionColor}
                        strokeWidth={2}
                        strokeLinejoin="round"
                      />
                    );
                  }
                  return null;
                })()}
                {citiesInState.map((city) => {
                  const stateCode = selectedState!;
                  const coordKey = `${stateCode}:${city}`;
                  const cityCoord = CITY_COORDINATES[coordKey];
                  if (!cityCoord) return null;
                  const projected = projectCityToSVG(cityCoord.lat, cityCoord.lon, stateCode);
                  if (!projected) return null;
                  const px = projected.x;
                  const py = projected.y;
                  const isSelected = selectedCity === city;
                  const isHov = hoveredElement === city;
                  const hasUsers = stats && (stats.cityCounts?.[city] ?? 0) > 0;
                  const userCount = stats?.cityCounts?.[city] ?? 0;
                  return (
                    <g
                      key={city}
                      onMouseEnter={() => setHoveredElement(city)}
                      onMouseLeave={() => setHoveredElement(null)}
                      onClick={() => handleCityClick(city)}
                      className="cursor-pointer"
                    >
                      <circle
                        cx={px}
                        cy={py}
                        r={isSelected ? 2.8 : isHov ? 2.2 : hasUsers ? 1.6 : 1}
                        fill={isSelected ? REGION_MAP_DATA[selectedRegion]?.color : isHov ? '#3b82f6' : hasUsers ? '#3b82f6' : '#94a3b8'}
                        fillOpacity={hasUsers ? 1 : 0.4}
                        className="transition-all duration-200"
                      />
                      {(isSelected || isHov) && (
                        <text
                          x={px}
                          y={py - 4}
                          textAnchor="middle"
                          fill={isSelected ? REGION_MAP_DATA[selectedRegion]?.color : '#1e293b'}
                          fontSize="3.5"
                          fontWeight="700"
                          fontFamily="system-ui, sans-serif"
                          className="pointer-events-none select-none"
                        >
                          {city}{userCount > 0 ? ` (${userCount})` : ''}
                        </text>
                      )}
                    </g>
                  );
                })}
              </>
            )}
          </svg>
        </div>

        {/* City list below map when in city view */}
        {selectedRegion && selectedState && selectedStateObj && (
          <div className="w-full max-w-md">
            <div className="flex items-center gap-2 mb-3">
              <div className="w-2.5 h-2.5 rounded-full" style={{ backgroundColor: regionColors[selectedRegion] || '#3b82f6' }} />
              <span className="text-xs font-bold text-slate-800 dark:text-slate-100">{selectedStateObj.name}</span>
              <span className="text-[10px] text-slate-400">— {citiesInState.length} cidades</span>
            </div>
            <div className="grid grid-cols-2 gap-2 max-h-[200px] overflow-y-auto pr-1">
              {citiesInState.map((city) => (
                <motion.button
                  key={city}
                  whileHover={{ scale: 1.02 }}
                  whileTap={{ scale: 0.98 }}
                  onClick={() => handleCityClick(city)}
                  className={`p-2.5 rounded-xl border text-left transition-all cursor-pointer ${
                    selectedCity === city
                      ? 'border-blue-500 bg-blue-50 dark:bg-blue-950/30 ring-2 ring-blue-500/20'
                      : 'border-slate-200 dark:border-slate-700 hover:border-blue-400 dark:hover:border-blue-600 hover:bg-blue-50/50 dark:hover:bg-blue-950/20'
                  }`}
                >
                  <span className="text-[11px] font-bold text-slate-800 dark:text-slate-100">{city}</span>
                  {stats && stats.cityCounts?.[city] != null && stats.cityCounts[city] > 0 && (
                    <span className="text-[9px] text-blue-500 font-mono ml-1">{stats.cityCounts[city]}</span>
                  )}
                </motion.button>
              ))}
            </div>
          </div>
        )}

        {/* Region list when no region selected */}
        {!selectedRegion && (
          <div className="grid grid-cols-5 gap-2 w-full max-w-lg">
            {REGIONS.map((region) => {
              const isHov = hoveredElement === region;
              return (
                <button
                  key={region}
                  onMouseEnter={() => setHoveredElement(region)}
                  onMouseLeave={() => setHoveredElement(null)}
                  onClick={() => handleRegionClick(region)}
                  className={`p-2 rounded-xl text-center transition-all cursor-pointer border ${
                    isHov ? 'shadow-md scale-105' : ''
                  }`}
                  style={{
                    borderColor: isHov ? regionColors[region] : 'transparent',
                    backgroundColor: isHov ? `${regionColors[region]}15` : `${regionColors[region]}08`,
                  }}
                >
                  <div className="w-3 h-3 rounded-full mx-auto mb-1" style={{ backgroundColor: regionColors[region] }} />
                  <span className="text-[10px] font-bold text-slate-700 dark:text-slate-200 block leading-tight">{region}</span>
                </button>
              );
            })}
          </div>
        )}

        {selectedCity && selectedStateObj && (
          <motion.div
            initial={{ opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            className="w-full max-w-md p-4 bg-gradient-to-r from-blue-50 to-purple-50 dark:from-blue-950/30 dark:to-purple-950/30 rounded-2xl border border-blue-200/50 dark:border-blue-800/30 text-center"
          >
            <p className="text-sm font-bold text-blue-700 dark:text-blue-300">
              {selectedCity}, {selectedStateObj.name} · {selectedRegion}
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">Cadastre-se e comece a estudar!</p>
          </motion.div>
        )}
      </div>
    </div>
  );
}

export default function LandingPage({ onStart, onSignup }: { onStart: () => void; onSignup?: () => void }) {
  const [stats, setStats] = useState<{ totalUsers: number } | null>(null);

  useEffect(() => {
    fetch('/api/stats')
      .then(r => r.json())
      .then(setStats)
      .catch(() => {});
  }, []);

  const scrollTo = (id: string) => {
    document.getElementById(id)?.scrollIntoView({ behavior: 'smooth' });
  };

  const goTo = (path: string) => {
    window.history.pushState({}, '', path);
    window.dispatchEvent(new Event('popstate'));
    window.scrollTo({ top: 0, behavior: 'auto' });
  };

  const goToAbout = () => goTo('/sobre');

  const features = [
    { icon: Zap, title: 'Correção de Redação', desc: 'Envie sua redação e receba correção detalhada seguindo as 5 competências do ENEM, com nota de 0 a 1000.', color: 'from-blue-500 to-blue-600' },
    { icon: Brain, title: 'Questões Mágicas', desc: 'A IA gera questões inéditas e personalizadas no estilo ENEM, focadas nas áreas onde você precisa treinar mais.', color: 'from-purple-500 to-purple-600' },
    { icon: BarChart3, title: 'Simulados Reais', desc: 'Resolva questões autênticas do ENEM dos anos anteriores, com correção automática e análise detalhada.', color: 'from-emerald-500 to-emerald-600' },
    { icon: BookOpen, title: 'Plano Adaptativo', desc: 'Com base nos seus erros, a plataforma cria um plano de estudos personalizado, priorizando seus pontos fracos.', color: 'from-amber-500 to-amber-600' },
    { icon: Users, title: 'Acompanhamento', desc: 'Veja sua evolução ao longo do tempo com gráficos e estatísticas para monitorar seu progresso.', color: 'from-rose-500 to-rose-600' },
    { icon: Shield, title: 'Erro? A IA Corrige', desc: 'Encontrou um erro em uma questão? Reporte e nossa IA investiga, corrige e faz o deploy automaticamente.', color: 'from-cyan-500 to-cyan-600' },
  ];

  return (
    <div className="min-h-screen bg-white dark:bg-[#0a0814] text-slate-800 dark:text-slate-100">
      <header className="fixed top-0 left-0 right-0 z-50 bg-white/80 dark:bg-[#0a0814]/80 backdrop-blur-xl border-b border-slate-100 dark:border-slate-800">
        <div className="max-w-6xl mx-auto px-4 h-16 flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <Logo variant="favicon-a" className="h-7 w-auto" />
          </div>
          <nav className="hidden md:flex items-center gap-8 text-sm font-medium text-slate-500 dark:text-slate-400">
            <button type="button" onClick={() => scrollTo('features')} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Recursos</button>
            <button type="button" onClick={() => scrollTo('como-funciona')} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Como funciona</button>
            <button type="button" onClick={() => goTo('/repertorios')} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Repertórios</button>
            <button type="button" onClick={() => scrollTo('faq')} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">FAQ</button>
            <button type="button" onClick={() => goTo('/planos')} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Planos</button>
            <button type="button" onClick={goToAbout} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Sobre</button>
            <button type="button" onClick={() => goTo('/contato')} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Contato</button>
          </nav>
          <div className="flex items-center gap-3">
            <button type="button" onClick={onStart} className="px-4 py-2 text-sm font-semibold text-slate-600 dark:text-slate-300 hover:text-blue-600 transition cursor-pointer">Entrar</button>
            <button type="button" onClick={onSignup} className="px-5 py-2 bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold rounded-xl transition cursor-pointer">Cadastrar</button>
          </div>
        </div>
      </header>

      <section className="relative pt-32 pb-20 md:pt-40 md:pb-28 overflow-hidden">
        <div className="absolute inset-0 bg-gradient-to-br from-blue-50 via-white to-purple-50 dark:from-[#0a0814] dark:via-[#0f0a1e] dark:to-[#0a0814]" />
        <div className="absolute top-1/4 -left-32 w-80 h-80 bg-blue-400/20 rounded-full blur-[100px]" />
        <div className="absolute bottom-1/4 -right-32 w-96 h-96 bg-purple-400/20 rounded-full blur-[120px]" />
        <div className="relative max-w-6xl mx-auto px-4 text-center">
          <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.5 }}>
            <div className="inline-flex items-center gap-2 px-4 py-1.5 bg-blue-50 dark:bg-blue-950/30 border border-blue-200 dark:border-blue-900/40 rounded-full text-xs font-semibold text-blue-700 dark:text-blue-400 mb-8">
              <Sparkles className="h-3.5 w-3.5" />
              Plataforma Inteligente para o ENEM
            </div>
          </motion.div>

          <motion.h1 initial={{ opacity: 0, y: 30 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6, delay: 0.1 }} className="text-4xl md:text-6xl lg:text-7xl font-extrabold tracking-tight leading-tight mb-6">
            Suba sua nota no ENEM estudando só{' '}
            <span className="bg-gradient-to-r from-blue-600 to-purple-600 bg-clip-text text-transparent">o que você erra</span>
            {' '}— grátis.
          </motion.h1>

          <motion.p initial={{ opacity: 0, y: 30 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6, delay: 0.2 }} className="text-lg md:text-xl text-slate-500 dark:text-slate-400 max-w-2xl mx-auto mb-10 leading-relaxed">
            Correção de redação por 10 IAs, simulados com cálculo TRI oficial e um plano que corrige sua rota a cada questão. <strong className="text-slate-700 dark:text-slate-200">Sem mensalidade, sem cartão.</strong>
          </motion.p>

          <motion.div initial={{ opacity: 0, y: 30 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6, delay: 0.3 }} className="flex flex-col items-center justify-center gap-3">
            <button type="button" onClick={onSignup} className="px-10 py-4 bg-blue-600 hover:bg-blue-700 text-white font-bold text-base rounded-xl transition shadow-lg shadow-blue-200/50 dark:shadow-none flex items-center gap-2 cursor-pointer">
              Corrigir minha primeira redação grátis <ArrowRight className="h-5 w-5" />
            </button>
            <p className="text-xs text-slate-400 dark:text-slate-500">
              Sem cartão. Sem período de teste. Grátis de verdade. · <button type="button" onClick={onStart} className="underline hover:text-blue-600 dark:hover:text-blue-400 cursor-pointer">Já tenho conta</button>
            </p>

            {/* Price anchor — comparação visual em vez de texto riscado */}
            <div className="mt-8 grid grid-cols-3 gap-2 md:gap-3 max-w-xl mx-auto text-left">
              <div className="p-3 md:p-4 rounded-2xl bg-slate-100/80 dark:bg-slate-900/40 border border-slate-200 dark:border-slate-800">
                <p className="text-[10px] md:text-xs font-mono uppercase tracking-wider text-slate-400 mb-1">Cursinho</p>
                <p className="text-sm md:text-lg font-extrabold text-slate-400 dark:text-slate-500 line-through decoration-2">R$ 200–800</p>
                <p className="text-[10px] md:text-xs text-slate-400">por mês</p>
              </div>
              <div className="p-3 md:p-4 rounded-2xl bg-slate-100/80 dark:bg-slate-900/40 border border-slate-200 dark:border-slate-800">
                <p className="text-[10px] md:text-xs font-mono uppercase tracking-wider text-slate-400 mb-1">Professor</p>
                <p className="text-sm md:text-lg font-extrabold text-slate-400 dark:text-slate-500 line-through decoration-2">R$ 40–80</p>
                <p className="text-[10px] md:text-xs text-slate-400">por redação</p>
              </div>
              <div className="p-3 md:p-4 rounded-2xl bg-gradient-to-br from-blue-600 to-purple-600 text-white border border-blue-500 shadow-lg shadow-blue-500/20">
                <p className="text-[10px] md:text-xs font-mono uppercase tracking-wider text-white/80 mb-1">ApexEnem</p>
                <p className="text-sm md:text-lg font-extrabold">R$ 0</p>
                <p className="text-[10px] md:text-xs text-white/80">ilimitado</p>
              </div>
            </div>
          </motion.div>

          <motion.div initial={{ opacity: 0, y: 40 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.7, delay: 0.5 }} className="mt-16 grid grid-cols-2 md:grid-cols-4 gap-6 max-w-3xl mx-auto">
            {[
              { icon: Brain, label: '10 IAs na Correção', desc: 'Redações analisadas por múltiplos modelos' },
              { icon: PenLine, label: 'Questões Inéditas', desc: 'Geradas no estilo ENEM por IA' },
              { icon: BarChart3, label: 'Simulados Reais', desc: 'Questões do ENEM autênticas' },
              { icon: Shield, label: '100% Gratuito', desc: 'Sem taxa, sem assinatura, sem limites' },
            ].map((item, i) => (
              <motion.div key={i} initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.4, delay: 0.6 + i * 0.1 }} className="p-4 rounded-2xl bg-slate-50 dark:bg-[#1e293b]/50 border border-slate-100 dark:border-slate-800 text-center">
                <div className="mx-auto mb-3 p-2 w-fit bg-blue-100 dark:bg-blue-950/40 text-blue-600 dark:text-blue-400 rounded-xl">
                  <item.icon className="h-5 w-5" />
                </div>
                <h3 className="text-sm font-bold mb-1">{item.label}</h3>
                <p className="text-[10px] text-slate-500 dark:text-slate-400">{item.desc}</p>
              </motion.div>
            ))}
          </motion.div>
        </div>
      </section>

      {/* Agitação curta + mecanismo único logo depois do hero */}
      <section className="py-14 md:py-16 border-y border-slate-100 dark:border-slate-800/50 bg-slate-50/60 dark:bg-[#0f0a1e]/40">
        <div className="max-w-4xl mx-auto px-4 text-center">
          <p className="text-base md:text-lg text-slate-600 dark:text-slate-300 max-w-2xl mx-auto mb-10 leading-relaxed">
            Você estuda horas por dia e a nota não sobe. Refaz as mesmas provas antigas. Sua redação volta sem feedback útil. E o ENEM está cada vez mais perto.
          </p>
          <div className="inline-flex items-center gap-2 px-3 py-1.5 bg-blue-50 dark:bg-blue-950/30 border border-blue-200 dark:border-blue-900/40 rounded-full text-[11px] font-semibold text-blue-700 dark:text-blue-400 mb-5">
            <Sparkles className="h-3 w-3" /> O mecanismo
          </div>
          <h2 className="text-2xl md:text-3xl font-extrabold tracking-tight mb-4 leading-tight">
            Diferente de cursinho que serve a mesma aula pra todo mundo, o ApexEnem usa <span className="text-blue-600 dark:text-blue-400">TRI + IA</span> pra te dar só o que falta — nunca o que você já domina.
          </h2>
          <p className="text-sm md:text-base text-slate-500 dark:text-slate-400 max-w-2xl mx-auto leading-relaxed">
            Cada questão respondida, redação corrigida e simulado concluído alimenta o seu perfil TRI pessoal. A plataforma prioriza os três tópicos onde você mais perde pontos, pratica com feedback imediato (<em>deliberate practice</em>) e te reapresenta o conteúdo em intervalos crescentes (<em>spaced repetition</em>).
          </p>
          <button type="button" onClick={() => scrollTo('metodologia')} className="mt-5 text-xs font-semibold text-blue-600 dark:text-blue-400 hover:underline cursor-pointer">
            Ver a metodologia completa ↓
          </button>
        </div>
      </section>

      {/* Prova social por volume só volta quando passar de 100 alunos.
          Até lá: autoridade + demo + transparência vencem contador baixo. */}
      {stats && stats.totalUsers >= 100 && (
        <section className="py-12 border-y border-slate-100 dark:border-slate-800/50 bg-white dark:bg-[#0a0814]">
          <div className="max-w-4xl mx-auto px-4 flex flex-col items-center gap-3">
            <div className="flex items-center gap-3">
              <div className="p-2 bg-blue-100 dark:bg-blue-950/40 rounded-xl">
                <Users className="h-6 w-6 text-blue-600 dark:text-blue-400" />
              </div>
              <div className="text-center">
                <p className="text-4xl md:text-5xl font-extrabold tracking-tight bg-gradient-to-r from-blue-600 to-purple-600 bg-clip-text text-transparent">
                  +{stats.totalUsers.toLocaleString('pt-BR')}
                </p>
                <p className="text-sm text-slate-500 dark:text-slate-400 font-medium mt-1">
                  estudantes já usam o ApexEnem
                </p>
              </div>
            </div>
          </div>
        </section>
      )}

      <section id="demo" className="py-20 md:py-28">
        <div className="max-w-6xl mx-auto px-4">
          <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="text-center mb-10">
            <div className="inline-flex items-center gap-2 px-3 py-1.5 bg-emerald-50 dark:bg-emerald-950/30 border border-emerald-200 dark:border-emerald-900/40 rounded-full text-xs font-semibold text-emerald-700 dark:text-emerald-400 mb-5">
              <Sparkles className="h-3.5 w-3.5" /> Demo ao vivo — sem cadastro
            </div>
            <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Experimente o ApexEnem agora</h2>
            <p className="text-slate-500 dark:text-slate-400 max-w-xl mx-auto">
              Teste, em tempo real, a pesquisa de repertórios com IA da plataforma. Digite um tema e veja sugestões de filmes,
              livros, dados e leis para enriquecer sua redação — sem criar conta.
            </p>
          </motion.div>
          <motion.div initial={{ opacity: 0, y: 30 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.6 }} className="rounded-3xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-[#1e293b]/40 p-6 md:p-8 shadow-sm">
            <RepertoireSearch embedded />
          </motion.div>
        </div>
      </section>

      <section id="features" className="py-20 md:py-28 bg-slate-50/50 dark:bg-[#0f0a1e]/50">
        <div className="max-w-6xl mx-auto px-4">
          <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="text-center mb-16">
            <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Tudo que você precisa para gabaritar</h2>
            <p className="text-slate-500 dark:text-slate-400 max-w-xl mx-auto">Ferramentas completas de preparação para o ENEM, combinadas com inteligência artificial de ponta.</p>
          </motion.div>
          <div className="grid md:grid-cols-6 gap-5 md:gap-6">
            {/* Feature destaque — bento maior */}
            {(() => {
              const f = features[0];
              return (
                <motion.div
                  initial={{ opacity: 0, y: 30 }}
                  whileInView={{ opacity: 1, y: 0 }}
                  viewport={{ once: true }}
                  transition={{ duration: 0.5 }}
                  whileHover={{ y: -4 }}
                  className="md:col-span-4 md:row-span-2 relative overflow-hidden p-7 md:p-9 rounded-3xl bg-gradient-to-br from-blue-600 via-blue-600 to-purple-700 text-white border border-blue-500/30 shadow-xl shadow-blue-500/10 group"
                >
                  <div className="absolute -top-12 -right-12 w-48 h-48 bg-white/10 rounded-full blur-2xl" aria-hidden="true" />
                  <div className="relative">
                    <div className="inline-flex items-center gap-2 px-3 py-1 bg-white/15 backdrop-blur rounded-full text-[10px] font-mono uppercase tracking-wider mb-5">
                      <Sparkles className="h-3 w-3" /> Carro-chefe
                    </div>
                    <div className="p-3 w-fit rounded-2xl bg-white/15 backdrop-blur text-white mb-5 group-hover:scale-110 transition-transform">
                      <f.icon className="h-6 w-6" />
                    </div>
                    <h3 className="text-2xl md:text-3xl font-extrabold tracking-tight mb-3 leading-tight">{f.title}</h3>
                    <p className="text-sm md:text-base text-white/85 leading-relaxed max-w-md">{f.desc}</p>
                    <div className="mt-6 flex flex-wrap gap-2">
                      {['10 IAs independentes', '5 competências', '0 a 1000', 'Cartilha 2025'].map((t) => (
                        <span key={t} className="px-2.5 py-1 text-[10px] font-semibold bg-white/10 backdrop-blur rounded-full text-white/90">{t}</span>
                      ))}
                    </div>
                  </div>
                </motion.div>
              );
            })()}
            {features.slice(1).map((feature, i) => (
              <motion.div key={i} initial={{ opacity: 0, y: 30 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.4, delay: 0.1 + i * 0.08 }} whileHover={{ y: -4 }} className="md:col-span-2 p-5 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 hover:border-blue-300 dark:hover:border-blue-700 transition group">
                <div className={`p-2.5 w-fit rounded-xl bg-gradient-to-br ${feature.color} text-white mb-3 group-hover:scale-110 transition-transform`}>
                  <feature.icon className="h-4 w-4" />
                </div>
                <h3 className="text-sm font-bold mb-1.5">{feature.title}</h3>
                <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">{feature.desc}</p>
              </motion.div>
            ))}
          </div>
        </div>
      </section>

      {/* ─── Como funciona cada ferramenta (SEO + AdSense: conteúdo substancial original) ─ */}
      <section id="como-funciona" className="py-20 md:py-28">
        <div className="max-w-5xl mx-auto px-4">
          <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="text-center mb-14">
            <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Como funciona cada ferramenta do ApexEnem</h2>
            <p className="text-slate-500 dark:text-slate-400 max-w-2xl mx-auto leading-relaxed">
              Entenda em detalhes o que você encontra na plataforma e como cada recurso foi desenhado para encurtar o caminho até sua nota ideal no ENEM.
            </p>
          </motion.div>

          <div className="space-y-14">
            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-blue-500 to-blue-600 bg-clip-text text-transparent leading-none">01</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-blue-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Correção de redação por IA</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-blue-600 dark:text-blue-400">Nota de 0 a 1000 em segundos</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  A correção segue a <strong>Cartilha do Participante do ENEM 2025</strong>: as cinco competências são avaliadas de forma independente, com nota 0, 40, 80, 120, 160 ou 200 cada uma, exatamente como a banca oficial faz. O corretor virtual aponta onde cada competência cedeu pontos e devolve o cálculo somado.
                </p>
                <p>
                  Para cada competência você recebe um bloco de feedback explicando o que funcionou, o que precisa melhorar e exemplos concretos tirados do seu próprio texto. É possível enviar a redação digitada ou uma foto legível do manuscrito — o modelo transcreve e corrige na mesma passada.
                </p>
                <p>
                  A plataforma também identifica padrões ao longo das suas redações: se você costuma errar coesão (Competência 4) ou falhar no detalhamento da proposta de intervenção (Competência 5), isso vira recomendação de estudo personalizada no seu painel.
                </p>
              </div>
            </article>

            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-emerald-500 to-emerald-600 bg-clip-text text-transparent leading-none">02</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-emerald-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Simulados ENEM cronometrados</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-emerald-600 dark:text-emerald-400">Com cálculo TRI oficial</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  Monte simulados por área (Linguagens, Ciências Humanas, Ciências da Natureza e Matemática) ou faça o simulado completo. O cronômetro reproduz a divisão oficial do exame e, ao final, você recebe a nota pelo método <strong>Teoria de Resposta ao Item (TRI)</strong>, o mesmo cálculo usado pelo INEP, não apenas o percentual simples de acertos.
                </p>
                <p>
                  Isso faz diferença: no ENEM, errar questões fáceis desvia sua estimativa pra baixo mais do que acertar questões difíceis. A estimativa TRI do ApexEnem considera a dificuldade real de cada item (parâmetros extraídos de edições anteriores do exame) e devolve uma proficiência próxima da que você veria no boletim oficial.
                </p>
                <p>
                  Depois da prova, o relatório mostra tempo gasto por questão, taxa de acerto por tópico e um gráfico de evolução entre simulados. Erros entram automaticamente num banco pessoal de revisão.
                </p>
              </div>
            </article>

            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-purple-500 to-purple-600 bg-clip-text text-transparent leading-none">03</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-purple-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Questões ENEM inéditas por IA</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-purple-600 dark:text-purple-400">Com gabarito comentado</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  Gere questões no estilo ENEM sob demanda, com enunciado longo e contextualizado, cinco alternativas plausíveis e resposta correta não-óbvia. Você escolhe a área e o nível de dificuldade; a IA produz questões inéditas em segundos, cada uma acompanhada de uma explicação passo a passo do raciocínio.
                </p>
                <p>
                  Isso resolve um problema real da preparação: provas antigas se esgotam rápido e revisar as mesmas questões várias vezes vicia o estudo. Com questões novas no estilo ENEM, você treina interpretação e análise sem decorar enunciados.
                </p>
                <p>
                  A plataforma também disponibiliza o <strong>banco de questões reais</strong> de provas anteriores (via API aberta do INEP) para quem prefere praticar com itens que já apareceram no exame.
                </p>
              </div>
            </article>

            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-amber-500 to-amber-600 bg-clip-text text-transparent leading-none">04</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-amber-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Pesquisa de repertórios</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-amber-600 dark:text-amber-400">Ferramenta pública gratuita</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  Digite qualquer tema de redação do ENEM — por exemplo, <em>"Desafios para a valorização da saúde mental no Brasil"</em> — e receba uma lista curada de filmes, livros, séries, dados estatísticos, leis e conceitos filosóficos que podem enriquecer sua argumentação. A ferramenta prioriza obras populares cujo foco é efetivamente o tema pedido, não só menções superficiais.
                </p>
                <p>
                  Cada sugestão vem com sinopse curta, autor/diretor, ano e links de onde encontrar a obra. Os títulos passam por verificação na Wikipédia antes de serem exibidos, o que elimina a tendência da IA de inventar nomes de filmes ou livros que não existem.
                </p>
                <p>
                  É gratuito e não exige cadastro — basta acessar a página de repertórios diretamente.
                </p>
              </div>
            </article>

            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-rose-500 to-rose-600 bg-clip-text text-transparent leading-none">05</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-rose-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Aulas em texto e vídeo</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-rose-600 dark:text-rose-400">Conteúdo sob demanda</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  A aba de aulas tem duas trilhas: <strong>IA em texto</strong>, onde você escolhe uma área e recebe uma aula escrita completa com conceitos, exemplos práticos e três dicas aplicáveis ao ENEM; e <strong>videoaulas gravadas por professores</strong>, com produção em andamento.
                </p>
                <p>
                  As aulas em texto são regeneradas a cada pedido, então você nunca estuda o mesmo conteúdo repetido — a IA varia o foco entre tópicos de uma mesma área (ex.: dentro de Matemática, uma aula pode cair em Progressão Geométrica, outra em Função Exponencial).
                </p>
              </div>
            </article>

            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-indigo-500 to-indigo-600 bg-clip-text text-transparent leading-none">06</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-indigo-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Competição com amigos</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-indigo-600 dark:text-indigo-400">Salas privadas por código</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  Crie uma sala, compartilhe o código de seis letras com a sua turma e acompanhe o ranking em tempo real. Cada atividade — redação corrigida, simulado concluído, aula estudada, questão respondida — vale pontos de XP que sobem o seu lugar no quadro.
                </p>
                <p>
                  É um empurrão motivacional que funciona: estudar em grupo com meta visível reduz procrastinação. A sala suporta de 5 a 50 membros e o dono pode remover participantes a qualquer momento.
                </p>
              </div>
            </article>

            <article className="grid md:grid-cols-5 gap-6 items-start">
              <div className="md:col-span-2">
                <div className="flex items-center gap-3 mb-3">
                  <span className="text-5xl md:text-6xl font-black tracking-tighter bg-gradient-to-br from-cyan-500 to-cyan-600 bg-clip-text text-transparent leading-none">07</span>
                  <div className="h-px flex-1 bg-gradient-to-r from-cyan-500/40 to-transparent" />
                </div>
                <h3 className="text-xl font-extrabold tracking-tight mb-2">Gamificação e carteira de moedas</h3>
                <p className="text-xs font-mono uppercase tracking-wider text-cyan-600 dark:text-cyan-400">Reset semanal no plano Free</p>
              </div>
              <div className="md:col-span-3 space-y-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                <p>
                  A plataforma usa um sistema leve de níveis, ofensiva diária (streak) e meta ENEM pra manter o engajamento. Toda ação completada rende XP, e o seu nível aparece no sidebar e nas salas de competição.
                </p>
                <p>
                  As ações de IA (correção de redação, geração de aula, pesquisa de repertório) custam moedas da carteira. Quem está no plano Free recebe moedas semanalmente e pode ganhar extras assistindo a anúncios opcionais — o que mantém o acesso aos recursos de IA mesmo para quem não paga.
                </p>
              </div>
            </article>
          </div>
        </div>
      </section>

      {/* ─── Metodologia (texto autoritário) ─ */}
      <section id="metodologia" className="py-20 md:py-28 bg-slate-50/50 dark:bg-[#0f0a1e]/50">
        <div className="max-w-4xl mx-auto px-4">
          <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="mb-10">
            <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Metodologia: estudo guiado por dados</h2>
            <p className="text-slate-500 dark:text-slate-400 leading-relaxed">
              Nossa premissa é simples e tem evidência científica: o aluno aprende mais quando revisa exatamente aquilo em que erra, não quando repete o que já domina. O ApexEnem opera em cima dessa ideia.
            </p>
          </motion.div>

          <div className="relative">
            {/* Linha conectora vertical */}
            <div className="absolute left-5 md:left-6 top-6 bottom-6 w-px bg-gradient-to-b from-blue-500 via-purple-500 to-blue-500 opacity-30" aria-hidden="true" />

            <div className="space-y-8">
              {[
                { n: '01', title: 'Diagnóstico contínuo', color: 'from-blue-500 to-blue-600', body: <>Cada questão respondida, redação corrigida e simulado concluído gera dados: tempo gasto, taxa de acerto por tópico, padrões de erro recorrentes, nota por competência. Esses dados compõem o seu <strong>perfil TRI pessoal</strong>, que é o ponto de partida da próxima recomendação.</> },
                { n: '02', title: 'Priorização automática', color: 'from-purple-500 to-purple-600', body: <>A plataforma identifica os três tópicos onde você mais perde pontos e sugere, em ordem de impacto, o que estudar em seguida. A heurística considera tanto a frequência do tópico nas últimas edições do ENEM quanto a sua distância pessoal até dominá-lo — tempo de estudo bem alocado é tempo que vira nota.</> },
                { n: '03', title: 'Prática deliberada com feedback imediato', color: 'from-emerald-500 to-emerald-600', body: <>A pesquisa em educação chama isso de <em>deliberate practice</em>: você treina especificamente aquilo que precisa evoluir, com correção na hora. É a razão de a correção de redação devolver nota em segundos, a razão de as questões virem com explicação logo após a resposta e a razão de o relatório do simulado abrir um banco de revisão automático dos itens que você errou.</> },
                { n: '04', title: 'Repetição espaçada', color: 'from-amber-500 to-amber-600', body: <>Esquecer é natural. O ApexEnem reapresenta os conteúdos em intervalos crescentes (técnica conhecida como <em>spaced repetition</em>, popularizada por aplicativos como Anki) para fixar o aprendizado na memória de longo prazo em vez da memória de curto prazo que serve só pra prova da próxima semana.</> },
              ].map((step, i) => (
                <motion.div
                  key={step.n}
                  initial={{ opacity: 0, x: -20 }}
                  whileInView={{ opacity: 1, x: 0 }}
                  viewport={{ once: true, margin: '-80px' }}
                  transition={{ duration: 0.5, delay: i * 0.1 }}
                  className="relative flex gap-4 md:gap-6"
                >
                  <div className={`shrink-0 relative z-10 w-10 h-10 md:w-12 md:h-12 rounded-2xl bg-gradient-to-br ${step.color} text-white font-black text-xs md:text-sm flex items-center justify-center shadow-lg`}>
                    {step.n}
                  </div>
                  <div className="flex-1 pt-1.5 md:pt-2">
                    <h3 className="text-base md:text-lg font-extrabold mb-2 tracking-tight">{step.title}</h3>
                    <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed">{step.body}</p>
                  </div>
                </motion.div>
              ))}
            </div>
          </div>
        </div>
      </section>

      {/* ─── Guia prático: como estudar pra cada área ─ */}
      <section id="guia-areas" className="py-20 md:py-28">
        <div className="max-w-6xl mx-auto px-4">
          <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="text-center mb-14">
            <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Como estudar cada área do ENEM</h2>
            <p className="text-slate-500 dark:text-slate-400 max-w-2xl mx-auto leading-relaxed">
              Um guia direto, baseado nas edições recentes do exame, do que mais cai em cada uma das quatro áreas e como o ApexEnem ajuda você em cada uma.
            </p>
          </motion.div>

          <div className="grid md:grid-cols-2 gap-6">
            {[
              { tag: 'LC', color: 'from-amber-500 to-orange-600', ring: 'amber', title: 'Linguagens, Códigos e suas Tecnologias', body: 'A prova mistura interpretação de texto, gramática contextualizada, literatura brasileira (modernismo é o movimento mais cobrado), figuras de linguagem e uma língua estrangeira (inglês ou espanhol). O segredo é ler diariamente — qualquer gênero — e treinar interpretação em vez de decorar regras.', how: <>gere aulas de interpretação de gênero textual e figuras de linguagem; faça simulados de Linguagens cronometrados; corrija redações com foco em Competência 2 (compreensão do tema) e Competência 4 (coesão).</> },
              { tag: 'CH', color: 'from-rose-500 to-pink-600', ring: 'rose', title: 'Ciências Humanas e suas Tecnologias', body: 'História do Brasil (sobretudo República Velha, Era Vargas e Ditadura Militar), geografia (demografia, urbanização e geopolítica), filosofia clássica e moderna, sociologia (Marx, Weber e Durkheim). As questões cobram leitura de gráficos, mapas e trechos de documentos oficiais.', how: <>use a pesquisa de repertórios ao preparar temas de redação de cunho social; estude com aulas em texto por período histórico; faça questões IA focadas em interpretação de dados.</> },
              { tag: 'CN', color: 'from-emerald-500 to-teal-600', ring: 'emerald', title: 'Ciências da Natureza e suas Tecnologias', body: 'Biologia (ecologia, genética e fisiologia humana lideram), química (estequiometria, química orgânica e eletroquímica) e física (cinemática, dinâmica, termodinâmica e eletricidade). Boa parte das questões parte de uma situação-problema do cotidiano ou da indústria — nunca é só cálculo.', how: <>intercale aulas em texto das três sub-áreas; faça simulados de Natureza para treinar o cansaço de interpretar enunciados longos; use o banco de questões reais pra ganhar familiaridade com o estilo do ENEM.</> },
              { tag: 'MT', color: 'from-blue-500 to-indigo-600', ring: 'blue', title: 'Matemática e suas Tecnologias', body: 'A prova pesa interpretação de gráficos e tabelas, matemática financeira (porcentagem e juros), geometria plana e espacial, funções (afim, quadrática e exponencial), probabilidade, estatística básica e análise combinatória. Boa estratégia: dominar os 10 tópicos que caem todo ano.', how: <>treine aulas em texto por tópico; use o simulado de Matemática para controlar tempo (90 questões em 5h é apertado); gere questões inéditas para praticar interpretação sem decorar enunciados.</> },
            ].map((area, i) => (
              <motion.div
                key={area.tag}
                initial={{ opacity: 0, y: 20 }}
                whileInView={{ opacity: 1, y: 0 }}
                viewport={{ once: true, margin: '-60px' }}
                transition={{ duration: 0.4, delay: i * 0.08 }}
                className="relative p-6 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 hover:shadow-lg transition-shadow overflow-hidden"
              >
                <div className={`absolute top-0 left-0 w-1.5 h-full bg-gradient-to-b ${area.color}`} aria-hidden="true" />
                <div className="flex items-start gap-4 mb-3">
                  <div className={`shrink-0 w-12 h-12 rounded-xl bg-gradient-to-br ${area.color} text-white font-black text-sm flex items-center justify-center shadow-md`}>
                    {area.tag}
                  </div>
                  <h3 className="text-lg font-extrabold tracking-tight leading-snug pt-2">{area.title}</h3>
                </div>
                <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed mb-4">{area.body}</p>
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-900/40 border border-slate-100 dark:border-slate-800/50">
                  <p className="text-[11px] font-mono uppercase tracking-wider text-slate-400 mb-1">Como usar o ApexEnem</p>
                  <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">{area.how}</p>
                </div>
              </motion.div>
            ))}
          </div>
        </div>
      </section>

      {/* ─── FAQ (bom pra SEO estruturado e esclarecer dúvidas) ─ */}
      <section id="faq" className="py-20 md:py-28 bg-slate-50/50 dark:bg-[#0f0a1e]/50">
        <div className="max-w-3xl mx-auto px-4">
          <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="text-center mb-12">
            <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Perguntas frequentes</h2>
            <p className="text-slate-500 dark:text-slate-400 max-w-xl mx-auto">Dúvidas comuns sobre o ApexEnem, como funciona e como começar.</p>
          </motion.div>

          <div className="space-y-5">
            <details className="group p-5 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 cursor-pointer">
              <summary className="font-bold text-sm cursor-pointer flex items-center justify-between gap-3">Preciso instalar algum aplicativo?<span className="text-blue-600 group-open:rotate-45 transition-transform text-xl leading-none">+</span></summary>
              <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                Não. O ApexEnem roda inteiro no navegador — Chrome, Edge, Firefox, Safari — tanto no computador quanto no celular. A interface é responsiva, então você pode começar uma redação no notebook e revisar depois no celular sem perder nada: tudo fica salvo na sua conta.
              </p>
            </details>

            <details className="group p-5 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 cursor-pointer">
              <summary className="font-bold text-sm cursor-pointer flex items-center justify-between gap-3">Posso me cadastrar sendo menor de idade?<span className="text-blue-600 group-open:rotate-45 transition-transform text-xl leading-none">+</span></summary>
              <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                A partir dos 13 anos, sim. Entre 13 e 17 anos é obrigatório informar o e-mail de um responsável legal e declarar o consentimento dele no momento do cadastro — exigência da LGPD (Art. 14) e do Estatuto Digital da Criança e do Adolescente (Lei nº 15.211/2025). O responsável recebe um e-mail com acesso a um painel para acompanhar a atividade do estudante.
              </p>
            </details>

            <details className="group p-5 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 cursor-pointer">
              <summary className="font-bold text-sm cursor-pointer flex items-center justify-between gap-3">Posso usar o ApexEnem para outros vestibulares além do ENEM?<span className="text-blue-600 group-open:rotate-45 transition-transform text-xl leading-none">+</span></summary>
              <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                O conteúdo é construído com foco no ENEM — matriz de referência do INEP, estilo de questão contextualizada, cinco competências da redação — mas a maior parte do conhecimento se transfere para vestibulares como Fuvest, Unicamp, UERJ e PUC-Rio. A grande diferença fica em redação (bancas têm estilos próprios) e em questões discursivas, que o ENEM não cobra.
              </p>
            </details>

            <details className="group p-5 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 cursor-pointer">
              <summary className="font-bold text-sm cursor-pointer flex items-center justify-between gap-3">Meus dados estão seguros?<span className="text-blue-600 group-open:rotate-45 transition-transform text-xl leading-none">+</span></summary>
              <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                Tratamos todos os dados conforme a LGPD. Senhas são armazenadas com hash forte (jamais em texto plano), as sessões usam tokens de curta duração renovados automaticamente, e você pode ativar autenticação em duas etapas por aplicativo autenticador (Google Authenticator, Authy, 1Password). A qualquer momento você solicita a exclusão total da sua conta e dos dados associados pelas Configurações — direito ao esquecimento garantido pela lei.
              </p>
            </details>

            <details className="group p-5 rounded-2xl bg-white dark:bg-[#1e293b] border border-slate-200 dark:border-slate-800 cursor-pointer">
              <summary className="font-bold text-sm cursor-pointer flex items-center justify-between gap-3">O ApexEnem tem vínculo com o INEP ou com o MEC?<span className="text-blue-600 group-open:rotate-45 transition-transform text-xl leading-none">+</span></summary>
              <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                Não. O ApexEnem é um projeto independente, criado por uma pequena equipe de desenvolvedores e educadores. ENEM® é marca registrada do INEP e é usada aqui apenas em caráter descritivo, para indicar que a plataforma prepara para esse exame. Para informações oficiais, consulte sempre o site do INEP.
              </p>
            </details>
          </div>
        </div>
      </section>

      {/* Mapa só volta quando houver densidade suficiente pra não mostrar zeros. */}
      {stats && stats.totalUsers >= 100 && (
        <section id="map-section" className="py-20 md:py-28">
          <div className="max-w-6xl mx-auto px-4">
            <motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.5 }} className="text-center mb-12">
              <h2 className="text-3xl md:text-4xl font-extrabold tracking-tight mb-4">Estudantes de Todo o Brasil</h2>
              <p className="text-slate-500 dark:text-slate-400 max-w-xl mx-auto">Explore nossa comunidade por região, estado e cidade.</p>
            </motion.div>
            <motion.div initial={{ opacity: 0, y: 30 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.6 }}>
              <CascataMap />
            </motion.div>
          </div>
        </section>
      )}

      {/* Autoridade do criador — o rosto por trás do projeto */}
      <section className="py-14 md:py-16 border-y border-slate-100 dark:border-slate-800/50">
        <div className="max-w-3xl mx-auto px-4">
          <div className="flex flex-col md:flex-row items-start gap-6">
            <div className="w-16 h-16 md:w-20 md:h-20 rounded-2xl bg-gradient-to-br from-blue-500 to-purple-600 flex items-center justify-center text-white font-black text-2xl md:text-3xl shrink-0">
              F
            </div>
            <div className="flex-1">
              <p className="text-xs font-mono uppercase tracking-wider text-blue-600 dark:text-blue-400 mb-2">Quem construiu</p>
              <h3 className="text-xl md:text-2xl font-extrabold tracking-tight mb-3">Fernando Anderson Sousa</h3>
              <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                Desenvolvedor full-stack, criador do ApexEnem e da MarmitaCode. O projeto nasceu da frustração de ver estudantes bons travarem no ENEM por falta de feedback rápido na redação e por estudarem sempre as mesmas provas antigas — enquanto a tecnologia pra resolver isso já existe. Toda linha de código da plataforma foi escrita com um objetivo único: encurtar o caminho entre erro e correção, porque é aí que a nota realmente sobe.
              </p>
              <div className="flex flex-wrap items-center gap-x-5 gap-y-2 mt-4 text-xs text-slate-500 dark:text-slate-400">
                <span>Projeto independente</span>
                <span>•</span>
                <span>Em beta aberto desde 2026</span>
                <span>•</span>
                <button type="button" onClick={goToAbout} className="underline hover:text-blue-600 dark:hover:text-blue-400 cursor-pointer">Conheça a história →</button>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Três objeções críticas antes do CTA final (FAQ inline) */}
      <section className="py-16 md:py-20">
        <div className="max-w-3xl mx-auto px-4 space-y-4">
          <details className="group rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-[#1e293b]/40 p-5">
            <summary className="cursor-pointer font-bold text-sm md:text-base text-slate-800 dark:text-slate-100 list-none flex justify-between items-center">
              É gratuito mesmo? Qual a pegadinha? <ChevronDown className="h-4 w-4 transition-transform group-open:rotate-180" />
            </summary>
            <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
              É. Correção de redação, simulado, questões por IA e repertórios ficam gratuitos usando moedas que você ganha diariamente, respondendo questões ou vendo um anúncio opcional. Sem cartão no cadastro. Existe um plano pago com moedas ilimitadas, mas ele é opcional — e a maioria dos alunos nunca precisa dele.
            </p>
          </details>
          <details className="group rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-[#1e293b]/40 p-5">
            <summary className="cursor-pointer font-bold text-sm md:text-base text-slate-800 dark:text-slate-100 list-none flex justify-between items-center">
              A nota do simulado é parecida com a do ENEM real? <ChevronDown className="h-4 w-4 transition-transform group-open:rotate-180" />
            </summary>
            <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
              Sim. Calculamos pela Teoria de Resposta ao Item (TRI), o mesmo método do INEP, usando parâmetros de dificuldade das edições anteriores. Não é só % de acertos — errar questões fáceis desvia sua estimativa pra baixo, como no exame de verdade.
            </p>
          </details>
          <details className="group rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-[#1e293b]/40 p-5">
            <summary className="cursor-pointer font-bold text-sm md:text-base text-slate-800 dark:text-slate-100 list-none flex justify-between items-center">
              A correção por IA é confiável? <ChevronDown className="h-4 w-4 transition-transform group-open:rotate-180" />
            </summary>
            <p className="mt-3 text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
              Cada redação passa por 10 IAs independentes seguindo a Cartilha do Participante do ENEM 2025 — as cinco competências são avaliadas separadamente, com as mesmas regras de nulidade e os mesmos cortes (0, 40, 80, 120, 160, 200). Não substitui um professor humano experiente, mas devolve feedback em segundos, 24/7, e os padrões de erro ao longo das redações viram recomendação de estudo no seu painel.
            </p>
          </details>
        </div>
      </section>

      <section id="cta" className="relative py-20 md:py-28 bg-gradient-to-br from-blue-600 to-purple-700 text-white overflow-hidden">
        <div className="absolute top-0 -left-32 w-96 h-96 bg-white/5 rounded-full blur-3xl" aria-hidden="true" />
        <div className="absolute bottom-0 -right-32 w-96 h-96 bg-white/5 rounded-full blur-3xl" aria-hidden="true" />
        <div className="relative max-w-4xl mx-auto px-4 text-center">
          <motion.div initial={{ opacity: 0, y: 30 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.6 }}>
            <h2 className="text-3xl md:text-5xl font-extrabold tracking-tight mb-6">Pronto para alcançar seu ápice?</h2>
            <p className="text-lg text-white/85 max-w-xl mx-auto mb-10 leading-relaxed">
              Crie sua conta e envie sua primeira redação em menos de 2 minutos. Sem cartão. Sem período de teste.
            </p>

            {/* Checklist de garantias — contorna objeções antes do clique */}
            <div className="grid grid-cols-2 md:grid-cols-4 gap-3 max-w-2xl mx-auto mb-10 text-left">
              {[
                { t: 'Sem cartão', d: 'nenhum dado de pagamento' },
                { t: 'Sem limite', d: 'correção ilimitada' },
                { t: '2 cliques', d: 'apaga a conta quando quiser' },
                { t: 'LGPD', d: 'direito ao esquecimento' },
              ].map((item) => (
                <div key={item.t} className="p-3 rounded-xl bg-white/10 backdrop-blur border border-white/15">
                  <p className="text-sm font-extrabold">✓ {item.t}</p>
                  <p className="text-[11px] text-white/70 mt-0.5">{item.d}</p>
                </div>
              ))}
            </div>

            <div className="flex flex-col items-center justify-center gap-3">
              <motion.button whileHover={{ scale: 1.03 }} whileTap={{ scale: 0.97 }} type="button" onClick={onSignup} className="px-10 py-4 bg-white text-blue-700 font-bold text-base rounded-xl transition shadow-xl hover:shadow-2xl flex items-center gap-2 cursor-pointer">
                Corrigir minha primeira redação grátis <ArrowRight className="h-5 w-5" />
              </motion.button>
              <button type="button" onClick={onStart} className="text-sm text-white/80 underline hover:text-white transition cursor-pointer">
                Já tenho conta
              </button>
            </div>
          </motion.div>
        </div>
      </section>

      <footer className="py-12 border-t border-slate-200 dark:border-slate-800">
        <div className="max-w-6xl mx-auto px-4">
          <div className="flex flex-col md:flex-row items-center justify-between gap-6 mb-8">
            <div className="flex items-center gap-2 text-sm text-slate-500 dark:text-slate-400">
              <Logo variant="favicon-a" className="h-4 w-auto opacity-60" />
              ApexEnem © 2026 — Plataforma Educacional Adaptativa
            </div>
            <nav className="flex flex-wrap items-center justify-center gap-x-6 gap-y-2 text-xs text-slate-400">
              <a href="/repertorios" onClick={(e) => { e.preventDefault(); goTo('/repertorios'); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Repertórios</a>
              <a href="/autores" onClick={(e) => { e.preventDefault(); goTo('/autores'); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Autores</a>
              <a href="/contato" onClick={(e) => { e.preventDefault(); goTo('/contato'); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Contato</a>
              <a href="/termos" onClick={(e) => { e.preventDefault(); window.history.pushState({}, '', '/termos'); window.dispatchEvent(new Event('popstate')); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Termos de Uso</a>
              <a href="/privacidade" onClick={(e) => { e.preventDefault(); window.history.pushState({}, '', '/privacidade'); window.dispatchEvent(new Event('popstate')); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Política de Privacidade</a>
              <a href="/cookies" onClick={(e) => { e.preventDefault(); window.history.pushState({}, '', '/cookies'); window.dispatchEvent(new Event('popstate')); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Política de Cookies</a>
              <a href="/assinatura" onClick={(e) => { e.preventDefault(); window.history.pushState({}, '', '/assinatura'); window.dispatchEvent(new Event('popstate')); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Termos de Assinatura</a>
              <a href="/reembolso" onClick={(e) => { e.preventDefault(); window.history.pushState({}, '', '/reembolso'); window.dispatchEvent(new Event('popstate')); }} className="hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer">Política de Reembolso</a>
            </nav>
          </div>
          <div className="text-center text-xs text-slate-400 flex flex-col items-center gap-2">
            <span>Feito com 💙 para estudantes brasileiros</span>
            <MarmitaCodeCredit />
          </div>
        </div>
      </footer>

      {/* Sticky CTA mobile — some pra fora da dobra do hero */}
      <div className="md:hidden fixed bottom-0 inset-x-0 z-40 p-3 bg-white/95 dark:bg-[#0a0814]/95 backdrop-blur-lg border-t border-slate-200 dark:border-slate-800 shadow-[0_-4px_20px_rgba(0,0,0,0.08)]">
        <button
          type="button"
          onClick={onSignup}
          className="w-full px-6 py-3.5 bg-blue-600 hover:bg-blue-700 text-white font-bold text-sm rounded-xl transition flex items-center justify-center gap-2 cursor-pointer"
        >
          Corrigir minha redação grátis <ArrowRight className="h-4 w-4" />
        </button>
      </div>
    </div>
  );
}
