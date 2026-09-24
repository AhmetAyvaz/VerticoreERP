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

/** Yardım kaydını sıralı bölümler halinde gösterir; boş bölümler hiç çizilmez. */
export function HelpDrawerBody({ entry, onNavigate }: { entry: HelpEntry; onNavigate: () => void }) {
  return (
    <div className="help-body">
      <p className="help-summary">{entry.summary}</p>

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
          <table className="help-table">
            <tbody>
              {entry.buttons.map((b) => (
                <tr key={b.name}>
                  <th>{b.name}</th>
                  <td>{b.effect}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Section>
      )}

      {entry.fields && entry.fields.length > 0 && (
        <Section title="Alanlar ve sütunlar">
          <table className="help-table">
            <tbody>
              {entry.fields.map((f) => (
                <tr key={f.name}>
                  <th>{f.name}</th>
                  <td>{f.meaning}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Section>
      )}

      {entry.tables?.map((t, i) => (
        <Section key={`${t.title}-${i}`} title={t.title ?? 'Tablo'}>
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

      {entry.warnings && entry.warnings.length > 0 && (
        <Section title="Dikkat edilecekler">
          <ul className="help-warnings">{entry.warnings.map((t) => <li key={t}>{t}</li>)}</ul>
        </Section>
      )}

      {entry.related && entry.related.length > 0 && (
        <Section title="İlgili ekranlar">
          <ul className="help-related">
            {entry.related.map((r) => (
              <li key={r.to}>
                <Link to={r.to} onClick={onNavigate}>{r.label}</Link>
              </li>
            ))}
          </ul>
        </Section>
      )}
    </div>
  )
}
