import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'

interface PostingRuleLine {
  accountCode: string
  side: string
  amountBasis: string
  lineOrder: number
}

interface PostingRule {
  id: number
  eventType: string
  conditionJson?: string
  priority: number
  isActive: boolean
  lines: PostingRuleLine[]
}

/**
 * bkz. serp-spec.md SS5.3 (Otomatik Yevmiye Entegrasyon Kurallari). Faz 1'de
 * salt-okunur goruntuleme - kurallar migration ile seed edilir (bkz. SS9.3),
 * dinamik JSON kosul editoru bu iskeletin kapsami disidir.
 */
export function PostingRulesPage() {
  const [rules, setRules] = useState<PostingRule[]>([])

  useEffect(() => {
    apiClient.get<PostingRule[]>('/api/accounting/posting-rules').then((res) => setRules(res.data))
  }, [])

  return (
    <div>
      <h2>Otomatik Yevmiye Entegrasyon Kurallari</h2>
      <p className="form-error" style={{ color: '#666' }}>
        Bu ekran Faz 1'de salt-okunurdur; kurallar sistem tarafindan onceden tanimlanmistir.
      </p>
      {rules.map((rule) => (
        <div key={rule.id} style={{ background: 'white', border: '1px solid var(--color-border)', borderRadius: 8, padding: '1rem', marginBottom: '1rem' }}>
          <h3>
            {rule.eventType} (oncelik: {rule.priority}, {rule.isActive ? 'aktif' : 'pasif'})
          </h3>
          {rule.conditionJson && (
            <p>
              <code>{rule.conditionJson}</code>
            </p>
          )}
          <table>
            <thead>
              <tr>
                <th>Hesap Kodu</th>
                <th>Yon</th>
                <th>Tutar Bazi</th>
              </tr>
            </thead>
            <tbody>
              {rule.lines.map((line, i) => (
                <tr key={i}>
                  <td>{line.accountCode}</td>
                  <td>{line.side}</td>
                  <td>{line.amountBasis}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ))}
    </div>
  )
}
