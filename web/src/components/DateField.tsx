import { forwardRef, useEffect, useImperativeHandle, useRef, useState } from 'react'

/**
 * bkz. test.md WARNING-4 - Türkçe uygulamada native `<input type="date">` gösterim biçimi
 * tarayıcının/işletim sisteminin bölgesel ayarına bağlıdır (`lang="tr-TR"` yeterli DEĞİL) ve
 * en-US makinede `mm/dd/yyyy` görünür. Bu bileşen HER ZAMAN `gg.aa.yyyy` gösterir; değeri
 * yine ISO `yyyy-MM-dd` olarak tutar/emit eder.
 *
 * <p>API native input ile UYUMLU tutuldu ki toplu değişim kolay olsun:
 * <pre>&lt;input type="date" value={x} onChange={(e) =&gt; setX(e.target.value)} /&gt;</pre>
 * →
 * <pre>&lt;DateField value={x} onChange={(e) =&gt; setX(e.target.value)} /&gt;</pre>
 *
 * <p>Sağ taraftaki 📅 düğmesi gizli bir native date input'u açar (takvim seçimi); yazarak da
 * girilebilir. Boş/eksik girişte `onChange` `''` emit eder.
 */
export interface DateFieldProps {
  value?: string | null
  onChange?: (e: { target: { value: string } }) => void
  required?: boolean
  disabled?: boolean
  readOnly?: boolean
  min?: string
  max?: string
  name?: string
  id?: string
  placeholder?: string
  className?: string
  style?: React.CSSProperties
  title?: string
  'aria-label'?: string
}

function isoToDisplay(iso: string | null | undefined): string {
  if (!iso) return ''
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso)
  if (!m) return ''
  return `${m[3]}.${m[2]}.${m[1]}`
}

function displayToIso(text: string): string | null {
  const t = text.trim()
  // gg.aa.yyyy  |  gg/aa/yyyy  |  gg-aa-yyyy
  const m = /^(\d{1,2})[./-](\d{1,2})[./-](\d{4})$/.exec(t)
  if (!m) return null
  const d = Number(m[1])
  const mo = Number(m[2])
  const y = Number(m[3])
  if (mo < 1 || mo > 12 || d < 1 || d > 31) return null
  const dt = new Date(y, mo - 1, d)
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) return null
  return `${String(y).padStart(4, '0')}-${String(mo).padStart(2, '0')}-${String(d).padStart(2, '0')}`
}

export const DateField = forwardRef<HTMLInputElement, DateFieldProps>(function DateField(props, ref) {
  const { value, onChange, required, disabled, readOnly, min, max, name, id, className, style, title } = props
  const locked = disabled || readOnly
  const [text, setText] = useState<string>(isoToDisplay(value))
  const nativeRef = useRef<HTMLInputElement>(null)
  const textRef = useRef<HTMLInputElement>(null)
  useImperativeHandle(ref, () => textRef.current as HTMLInputElement, [])

  // dış value değişince metni senkronla (kullanıcı yazarken değil).
  useEffect(() => {
    setText(isoToDisplay(value))
  }, [value])

  const emit = (iso: string) => onChange?.({ target: { value: iso } })

  const commit = (raw: string) => {
    if (raw.trim() === '') {
      emit('')
      setText('')
      return
    }
    const iso = displayToIso(raw)
    if (iso) {
      emit(iso)
      setText(isoToDisplay(iso))
    } else {
      // geçersiz - eski değere geri dön
      setText(isoToDisplay(value))
    }
  }

  return (
    <span style={{ position: 'relative', display: 'inline-flex', alignItems: 'center', ...style }} className={className}>
      <input
        ref={textRef}
        type="text"
        inputMode="numeric"
        name={name}
        id={id}
        value={text}
        disabled={disabled}
        readOnly={readOnly}
        required={required}
        title={title}
        aria-label={props['aria-label']}
        placeholder={props.placeholder ?? 'gg.aa.yyyy'}
        onChange={(e) => setText(e.target.value)}
        onBlur={(e) => { if (!locked) commit(e.target.value) }}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && !locked) commit((e.target as HTMLInputElement).value)
        }}
        style={{ flex: 1, minWidth: 0, ...style, paddingRight: locked ? (style?.paddingRight ?? undefined) : '1.7rem', width: '100%' }}
      />
      {!locked && (
        <button
          type="button"
          tabIndex={-1}
          aria-label="Takvimden seç"
          onClick={() => {
            const el = nativeRef.current
            if (!el) return
            const picker = el as HTMLInputElement & { showPicker?: () => void }
            if (typeof picker.showPicker === 'function') picker.showPicker()
            else el.focus()
          }}
          style={{
            position: 'absolute', right: '0.15rem', border: 'none', background: 'transparent',
            cursor: 'pointer', fontSize: '0.95rem', lineHeight: 1, padding: '0.1rem',
          }}
        >
          📅
        </button>
      )}
      <input
        ref={nativeRef}
        type="date"
        tabIndex={-1}
        aria-hidden="true"
        value={value ?? ''}
        min={min}
        max={max}
        disabled={disabled}
        onChange={(e) => {
          emit(e.target.value)
          setText(isoToDisplay(e.target.value))
        }}
        style={{ position: 'absolute', width: 1, height: 1, opacity: 0, pointerEvents: 'none', right: 0 }}
      />
    </span>
  )
})
