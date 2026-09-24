import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { HelpFlow } from './HelpFlow'
import type { HelpEntry } from './types'

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="help-section">
      <h4>{title}</h4>
      {children}
    </section>
  )
}

function Rows({ rows }: { rows: { name: string; text: string }[] }) {
  return (
    <table className="help-table">
      <tbody>
        {rows.map((r) => (
          <tr key={r.name}>
            <th>{r.name}</th>
            <td>{r.text}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

/** Yardım kaydını sıralı bölümler halinde gösterir; boş bölümler hiç çizilmez. */
export function HelpDrawerBody({ entry, onNavigate }: { entry: HelpEntry; onNavigate: () => void }) {
  const ref = useRef<HTMLDivElement>(null)
  const [titles, setTitles] = useState<string[]>([])
  useEffect(() => {
    setTitles([...(ref.current?.querySelectorAll('.help-section h4') ?? [])].map((h) => h.textContent ?? ''))
  }, [entry])
  const jump = (i: number) => ref.current?.querySelectorAll('.help-section h4')[i]?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  const summary = Array.isArray(entry.summary) ? entry.summary : [entry.summary]
  return (
    <div className="help-body" ref={ref}>
      {summary.map((p, i) => (
        <p key={i} className={i === 0 ? 'help-summary' : 'help-para'}>{p}</p>
      ))}

      {titles.length > 2 && (
        <nav className="help-toc" aria-label="Bu sayfadaki bölümler">
          {titles.map((t, i) => (
            <button key={t} type="button" onClick={() => jump(i)}>{t}</button>
          ))}
        </nav>
      )}

      {entry.whenToUse && entry.whenToUse.length > 0 && (
        <Section title="Ne zaman kullanılır?">
          <ul>{entry.whenToUse.map((t) => <li key={t}>{t}</li>)}</ul>
        </Section>
      )}

      {entry.steps && entry.steps.length > 0 && (
        <Section title="Adım adım nasıl kullanılır?">
          <ol>{entry.steps.map((t) => <li key={t}>{t}</li>)}</ol>
        </Section>
      )}

      {entry.flow && (
        <Section title={entry.flow.title ?? 'Süreç akışı'}>
          <HelpFlow flow={entry.flow} />
        </Section>
      )}

      {entry.buttons && entry.buttons.length > 0 && (
        <Section title="Butonlar ne yapar?">
          <Rows rows={entry.buttons.map((b) => ({ name: b.name, text: b.effect }))} />
        </Section>
      )}

      {entry.fields && entry.fields.length > 0 && (
        <Section title="Alanlar ve sütunlar">
          <Rows rows={entry.fields.map((f) => ({ name: f.name, text: f.meaning }))} />
        </Section>
      )}

      {entry.tables?.map((t, i) => (
        <Section key={`${t.title}-${i}`} title={t.title ?? 'Tablo'}>
          {t.intro && <p className="help-para">{t.intro}</p>}
          <table className="help-table help-table-grid">
            <thead>
              <tr>{t.headers.map((h) => <th key={h}>{h}</th>)}</tr>
            </thead>
            <tbody>
              {t.rows.map((r, ri) => (
                <tr key={ri}>{r.map((c, ci) => <td key={ci}>{c}</td>)}</tr>
              ))}
            </tbody>
          </table>
        </Section>
      ))}

      {entry.example && (
        <Section title={entry.example.title}>
          <ol className="help-example">{entry.example.steps.map((t) => <li key={t}>{t}</li>)}</ol>
        </Section>
      )}

      {entry.settings && entry.settings.length > 0 && (
        <Section title="Bu ekranın davranışını değiştiren ayarlar">
          <Rows rows={entry.settings.map((s) => ({ name: `${s.name} (${s.where})`, text: s.effect }))} />
        </Section>
      )}

      {entry.links?.map((g) => (
        <Section key={g.title} title={g.title}>
          <ul className="help-links">
            {g.items.map((it) => (
              <li key={it.label}>
                {it.to ? <Link to={it.to} onClick={onNavigate}>{it.label}</Link> : <strong>{it.label}</strong>}
                <span> — {it.note}</span>
              </li>
            ))}
          </ul>
        </Section>
      ))}

      {entry.glossary && entry.glossary.length > 0 && (
        <Section title="Bu ekranda geçen terimler">
          <Rows rows={entry.glossary.map((g) => ({ name: g.term, text: g.meaning }))} />
        </Section>
      )}

      {entry.warnings && entry.warnings.length > 0 && (
        <Section title="Dikkat edilecekler">
          <ul className="help-warnings">{entry.warnings.map((t) => <li key={t}>{t}</li>)}</ul>
        </Section>
      )}
    </div>
  )
}
