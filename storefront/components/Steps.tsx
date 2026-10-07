const STEPS = ['Sepet', 'Ödeme', 'Onay']

/** Alışveriş adımı göstergesi: tamamlananlar yeşil, geçerli adım vurgulu. */
export function Steps({ current }: { current: 1 | 2 | 3 }) {
  return (
    <ol className="steps" aria-label="Alışveriş adımları">
      {STEPS.map((label, i) => (
        <li key={label} className={i + 1 < current ? 'done' : i + 1 === current ? 'on' : ''} aria-current={i + 1 === current ? 'step' : undefined}>
          <span className="n">{i + 1 < current ? '✓' : i + 1}</span>{label}
        </li>
      ))}
    </ol>
  )
}
