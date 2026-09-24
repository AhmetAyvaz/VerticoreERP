import type { HelpFlow as HelpFlowSpec, HelpFlowStep } from './types'

function StepBox({ step }: { step: HelpFlowStep }) {
  return (
    <div className={`help-flow-box${step.tone ? ` help-flow-${step.tone}` : ''}`}>
      <strong>{step.label}</strong>
      {step.note && <span>{step.note}</span>}
    </div>
  )
}

/** Bağımlılıksız süreç akışı çizimi: kutular + oklar, `alt` ile dallanan sonuçlar. */
export function HelpFlow({ flow }: { flow: HelpFlowSpec }) {
  return (
    <div className="help-flow" role="img" aria-label={flow.title ?? 'Süreç akışı'}>
      {flow.steps.map((step, i) => (
        <div key={`${step.label}-${i}`} className="help-flow-item">
          {i > 0 && <span className="help-flow-arrow" aria-hidden="true">→</span>}
          <div className="help-flow-col">
            <StepBox step={step} />
            {step.alt && (
              <div className="help-flow-alt">
                {step.alt.map((a) => (
                  <StepBox key={a.label} step={a} />
                ))}
              </div>
            )}
          </div>
        </div>
      ))}
    </div>
  )
}
