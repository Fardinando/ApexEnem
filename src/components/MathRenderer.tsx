import { renderToString } from 'katex'

// Fórmulas entre $$...$$ (bloco) ou $...$ (na linha). O resto do texto vem da IA
// e de APIs externas: é escapado, nunca vira HTML (evita XSS).
const MATH = /\$\$([^$]+)\$\$|\$([^$]+)\$/g

export function escapeHtml(s: string): string {
  return s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]!))
}

function renderSegment(expr: string, display: boolean): string {
  try {
    return renderToString(expr, { displayMode: display, throwOnError: false })
  } catch {
    return escapeHtml(expr)
  }
}

export function renderMath(text: string): string {
  if (!text || typeof text !== 'string') return ''
  let out = ''
  let last = 0
  for (const m of text.matchAll(MATH)) {
    out += escapeHtml(text.slice(last, m.index))
    out += m[1] !== undefined ? renderSegment(m[1].trim(), true) : renderSegment(m[2].trim(), false)
    last = m.index! + m[0].length
  }
  return out + escapeHtml(text.slice(last))
}

interface Props {
  text: string
  className?: string
}

export default function MathRenderer({ text, className }: Props) {
  return (
    <span
      className={className}
      dangerouslySetInnerHTML={{ __html: renderMath(text) }}
    />
  )
}
