/** Blocos de carregamento com brilho suave (o brilho some com "reduzir movimento"). */

export function Skeleton({ className = '' }: { className?: string }) {
  return <div aria-hidden="true" className={`skeleton rounded-xl ${className}`} />;
}

/** Grade de cartões no formato do conteúdo que vai chegar. */
export function CardGridSkeleton({
  count = 6,
  cardClass = 'h-24',
  gridClass = 'grid gap-3 sm:grid-cols-2 lg:grid-cols-3',
  label = 'Carregando',
}: {
  count?: number;
  cardClass?: string;
  gridClass?: string;
  label?: string;
}) {
  return (
    <div role="status" aria-label={label} className={gridClass}>
      {Array.from({ length: count }, (_, i) => (
        <div key={i} aria-hidden="true" className={`skeleton ${cardClass} rounded-2xl`} />
      ))}
    </div>
  );
}

/** Tela genérica: título, subtítulo e cartões. Usada enquanto um módulo carrega. */
export function ViewSkeleton({ label = 'Carregando' }: { label?: string }) {
  return (
    <div role="status" aria-label={label} className="space-y-6 py-2">
      <div className="space-y-3">
        <Skeleton className="h-8 w-56 max-w-[70%]" />
        <Skeleton className="h-4 w-80 max-w-[90%]" />
      </div>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <Skeleton className="h-32 rounded-2xl" />
        <Skeleton className="h-32 rounded-2xl" />
        <Skeleton className="h-32 rounded-2xl hidden lg:block" />
      </div>
      <Skeleton className="h-56 rounded-2xl" />
    </div>
  );
}
