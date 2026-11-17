// 핸드레터링 공통 컴포넌트 (PRD 섹션 7). 스타일은 components.css.
import { useId, useState } from 'react'
import { formatDday } from './dday.js'
import { EyeIcon, EyeOffIcon } from './icons.jsx'
import './components.css'

export function Button({ variant = 'primary', type = 'button', className = '', ...props }) {
  return <button type={type} className={`dp-btn dp-btn--${variant} ${className}`} {...props} />
}

// multiline이면 textarea로 그린다. type="password"면 오른쪽 끝에 보기/가리기 버튼(처음엔 가림).
export function TextInput({ label, hint, error, id, multiline = false, type, ...props }) {
  const [revealed, setRevealed] = useState(false)
  const isPassword = type === 'password'
  const autoId = useId()
  const inputId = id ?? autoId
  const hintId = `${inputId}-hint`
  const message = error ?? hint
  const Field = multiline ? 'textarea' : 'input'
  return (
    <div className="dp-field">
      <label className="dp-field__label" htmlFor={inputId}>
        {label}
      </label>
      <div className="dp-field__control">
        <Field
          id={inputId}
          className={`dp-field__input ${isPassword ? 'dp-field__input--with-toggle' : ''}`}
          type={isPassword && revealed ? 'text' : type}
          aria-invalid={error ? true : undefined}
          aria-describedby={message ? hintId : undefined}
          {...props}
        />
        {isPassword && (
          <button
            type="button"
            className="dp-field__toggle"
            aria-label="비밀번호 보기"
            aria-pressed={revealed}
            aria-controls={inputId}
            onClick={() => setRevealed(!revealed)}
          >
            {revealed ? <EyeIcon /> : <EyeOffIcon />}
          </button>
        )}
      </div>
      {message && (
        <span id={hintId} className={`dp-field__hint ${error ? 'dp-field__hint--error' : ''}`}>
          {message}
        </span>
      )}
    </div>
  )
}

// 라디오 선택지를 손글씨 칩으로. options: [{ value, label }]
export function ChoiceGroup({ legend, name, options, value, onChange, error, hint }) {
  const hintId = useId()
  const message = error ?? hint
  return (
    <fieldset className="dp-choice" aria-describedby={message ? hintId : undefined}>
      <legend className="dp-field__label">{legend}</legend>
      <div className="dp-choice__options">
        {options.map((o) => (
          <label key={o.value} className="dp-choice__option">
            <input
              type="radio"
              className="dp-choice__input"
              name={name}
              value={o.value}
              checked={value === o.value}
              onChange={() => onChange(o.value)}
            />
            <span className="dp-choice__label">{o.label}</span>
          </label>
        ))}
      </div>
      {message && (
        <span id={hintId} className={`dp-field__hint ${error ? 'dp-field__hint--error' : ''}`}>
          {message}
        </span>
      )}
    </fieldset>
  )
}

// 체크하면 손으로 그린 체크가 그려지고 라벨에 취소선이 그어진다.
export function Checkbox({ label, ...props }) {
  return (
    <label className="dp-check">
      <input type="checkbox" className="dp-check__input" {...props} />
      <span className="dp-check__box" aria-hidden="true">
        <svg viewBox="0 0 34 34">
          <path d="M5 18 L13 27 L31 3" />
        </svg>
      </span>
      <span className="dp-check__label">{label}</span>
    </label>
  )
}

// color: 1~6 (토큰 --subject-N). 색과 함께 과목명을 항상 표시한다.
export function SubjectTag({ name, color = 1 }) {
  return (
    <span className="dp-tag" style={{ '--tag-color': `var(--subject-${color})` }}>
      {name}
    </span>
  )
}

const MARK_PATHS = {
  underline: { viewBox: '0 0 100 8', d: 'M1 5 Q 25 1 50 5 T 99 4' },
  circle: {
    viewBox: '0 0 100 40',
    d: 'M60 3 C20 0 2 10 4 22 C6 36 60 40 90 32 C102 26 100 8 70 4 C55 2 40 4 30 7',
  },
}

// variant: highlight(형광펜) | underline(밑줄) | circle(동그라미)
export function Mark({ variant = 'highlight', color, children }) {
  const shape = MARK_PATHS[variant]
  return (
    <mark className={`dp-mark dp-mark--${variant}`} style={color ? { '--mark-color': color } : undefined}>
      {children}
      {shape && (
        <svg viewBox={shape.viewBox} preserveAspectRatio="none" aria-hidden="true">
          <path d={shape.d} />
        </svg>
      )}
    </mark>
  )
}

export function DdayStamp({ days, label, size = 'lg' }) {
  return (
    <div className={`dp-stamp dp-stamp--${size}`} role="img" aria-label={`${label ? `${label} ` : ''}${formatDday(days)}`}>
      <span className="dp-stamp__value">{formatDday(days)}</span>
      {label && <span className="dp-stamp__label">{label}</span>}
    </div>
  )
}
