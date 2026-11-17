// 날짜·시간 입력: 입력칸을 누르면 바텀시트가 올라오고 휠로 고른다. 앱의 날짜·시간 입력은 모두 이걸 쓴다.
import { useEffect, useId, useRef, useState } from 'react'
import {
  TIME_WHEEL_OPTIONS,
  clampDate,
  dateWheelOptions,
  formatDateLabel,
  formatTimeLabel,
  from12h,
  initialDate,
  initialTime,
  joinDate,
} from './datetime.js'
import { Button } from './ui.jsx'
import './components.css'

const ITEM_HEIGHT = 44 // 터치 최소 크기, CSS --wheel-item과 같아야 한다
const SETTLE_MS = 120 // 스크롤이 멈췄다고 볼 시간 (scrollend는 Safari 지원이 늦어 직접 감지)

/** 내장 <dialog>를 open 상태에 맞춰 열고 닫는다. 포커스 가두기·Esc 닫기는 브라우저가 해 준다. */
function useModal(open, onClose) {
  const ref = useRef(null)
  useEffect(() => {
    const dialog = ref.current
    if (open && !dialog.open) dialog.showModal()
    if (!open && dialog.open) dialog.close()
  }, [open])
  const handlers = {
    onCancel: (e) => {
      e.preventDefault() // Esc: 상태로만 닫는다
      onClose()
    },
    onClick: (e) => e.target === ref.current && onClose(), // 바깥(배경) 탭
  }
  return [ref, handlers]
}

/** 화면 가운데 팝업 (선택 팝업, 확인창). actions에 버튼들을 넘긴다. */
export function Dialog({ open, title, onClose, children, actions }) {
  const [ref, handlers] = useModal(open, onClose)
  const titleId = useId()
  return (
    <dialog ref={ref} className="dp-dialog" aria-labelledby={titleId} {...handlers}>
      <div className="dp-dialog__body">
        <h2 id={titleId} className="dp-sheet__title">
          {title}
        </h2>
        {children}
        <div className="dp-sheet__actions">{actions}</div>
      </div>
    </dialog>
  )
}

/** 아래에서 올라오는 시트 (날짜·시간 휠) */
export function BottomSheet({ open, title, onClose, onConfirm, children, extraAction }) {
  const [ref, handlers] = useModal(open, onClose)
  const titleId = useId()

  return (
    <dialog ref={ref} className="dp-sheet" aria-labelledby={titleId} {...handlers}>
      <div className="dp-sheet__body">
        <div className="dp-sheet__handle" aria-hidden="true" />
        <h2 id={titleId} className="dp-sheet__title">
          {title}
        </h2>
        {children}
        <div className="dp-sheet__actions">
          {extraAction}
          <Button variant="secondary" onClick={onClose}>
            취소
          </Button>
          <Button onClick={onConfirm}>확인</Button>
        </div>
      </div>
    </dialog>
  )
}

/** 한 열짜리 휠. 스크롤·탭·키보드(↑↓ Home End)로 고른다. */
export function WheelPicker({ label, options, value, onChange }) {
  const ref = useRef(null)
  const settleTimer = useRef(null)
  const idPrefix = useId()
  const index = Math.max(0, options.findIndex((o) => o.value === value))

  // 값이 바뀌면(처음 열 때, 다른 열 때문에 보정될 때) 그 칸을 가운데로
  useEffect(() => {
    const el = ref.current
    if (el && Math.round(el.scrollTop / ITEM_HEIGHT) !== index) el.scrollTop = index * ITEM_HEIGHT
  }, [index])

  useEffect(() => () => clearTimeout(settleTimer.current), [])

  const select = (i, smooth = true) => {
    const target = options[Math.min(options.length - 1, Math.max(0, i))]
    if (target.value !== value) onChange(target.value)
    const el = ref.current
    const top = options.indexOf(target) * ITEM_HEIGHT
    if (smooth && el.scrollTo) el.scrollTo({ top, behavior: 'smooth' })
    else el.scrollTop = top
  }

  const onScroll = () => {
    clearTimeout(settleTimer.current)
    settleTimer.current = setTimeout(() => {
      const i = Math.round(ref.current.scrollTop / ITEM_HEIGHT)
      if (options[i] && options[i].value !== value) onChange(options[i].value)
    }, SETTLE_MS)
  }

  const onKeyDown = (e) => {
    const moves = { ArrowUp: index - 1, ArrowDown: index + 1, Home: 0, End: options.length - 1 }
    if (!(e.key in moves)) return
    e.preventDefault()
    select(moves[e.key], false)
  }

  return (
    <div className="dp-wheel">
      <div
        ref={ref}
        className="dp-wheel__list"
        role="listbox"
        aria-label={label}
        aria-activedescendant={`${idPrefix}-${index}`}
        tabIndex={0}
        onScroll={onScroll}
        onKeyDown={onKeyDown}
      >
        {options.map((o, i) => (
          <div
            key={o.value}
            id={`${idPrefix}-${i}`}
            role="option"
            aria-selected={i === index}
            className="dp-wheel__item"
            onClick={() => select(i)}
          >
            {o.label}
          </div>
        ))}
      </div>
      <div className="dp-wheel__highlight" aria-hidden="true" />
    </div>
  )
}

/** 입력칸 모양의 버튼. 누르면 시트가 열린다. */
function PickerTrigger({ label, display, placeholder, error, hint, onOpen }) {
  const labelId = useId()
  const buttonId = useId()
  const hintId = useId()
  const message = error ?? hint
  return (
    <div className="dp-field">
      <span id={labelId} className="dp-field__label">
        {label}
      </span>
      <button
        type="button"
        id={buttonId}
        className={`dp-field__input dp-picker-trigger ${display ? '' : 'dp-picker-trigger--empty'}`}
        aria-labelledby={`${labelId} ${buttonId}`}
        aria-describedby={message ? hintId : undefined}
        aria-haspopup="dialog"
        data-invalid={error ? true : undefined}
        onClick={onOpen}
      >
        {display || placeholder}
      </button>
      {message && (
        <span id={hintId} className={`dp-field__hint ${error ? 'dp-field__hint--error' : ''}`}>
          {message}
        </span>
      )}
    </div>
  )
}

/** value: "YYYY-MM-DD" 또는 "". min보다 이전 날짜는 휠에 나오지 않는다. */
export function DateField({ label, value, onChange, min, clearable = false, placeholder = '날짜 선택', error, hint }) {
  const [draft, setDraft] = useState(null) // null = 닫힘
  const open = () => setDraft(initialDate(value, { min }))
  const update = (key) => (v) => setDraft(clampDate({ ...draft, [key]: v }, { min }))
  const options = draft && dateWheelOptions(draft, { min })

  return (
    <>
      <PickerTrigger
        label={label}
        display={value ? formatDateLabel(value) : ''}
        placeholder={placeholder}
        error={error}
        hint={hint}
        onOpen={open}
      />
      <BottomSheet
        open={draft !== null}
        title={label}
        onClose={() => setDraft(null)}
        onConfirm={() => {
          onChange(joinDate(draft))
          setDraft(null)
        }}
        extraAction={
          clearable &&
          value && (
            <Button
              variant="secondary"
              className="dp-sheet__clear"
              onClick={() => {
                onChange('')
                setDraft(null)
              }}
            >
              지우기
            </Button>
          )
        }
      >
        {draft && (
          <div className="dp-wheels">
            <WheelPicker label="년" options={options.years} value={draft.year} onChange={update('year')} />
            <WheelPicker label="월" options={options.months} value={draft.month} onChange={update('month')} />
            <WheelPicker label="일" options={options.days} value={draft.day} onChange={update('day')} />
          </div>
        )}
      </BottomSheet>
    </>
  )
}

/** value: "HH:MM"(서버의 "HH:MM:SS"도 됨) 또는 "". 오전/오후 · 시 · 분(5분 단위) */
export function TimeField({ label, value, onChange, clearable = false, placeholder = '시간 선택', error, hint }) {
  const [draft, setDraft] = useState(null)
  const update = (key) => (v) => setDraft({ ...draft, [key]: v })

  return (
    <>
      <PickerTrigger
        label={label}
        display={value ? formatTimeLabel(value) : ''}
        placeholder={placeholder}
        error={error}
        hint={hint}
        onOpen={() => setDraft(initialTime(value))}
      />
      <BottomSheet
        open={draft !== null}
        title={label}
        onClose={() => setDraft(null)}
        onConfirm={() => {
          onChange(from12h(draft))
          setDraft(null)
        }}
        extraAction={
          clearable &&
          value && (
            <Button
              variant="secondary"
              className="dp-sheet__clear"
              onClick={() => {
                onChange('')
                setDraft(null)
              }}
            >
              지우기
            </Button>
          )
        }
      >
        {draft && (
          <div className="dp-wheels">
            <WheelPicker label="오전/오후" options={TIME_WHEEL_OPTIONS.periods} value={draft.period} onChange={update('period')} />
            <WheelPicker label="시" options={TIME_WHEEL_OPTIONS.hours} value={draft.hour} onChange={update('hour')} />
            <WheelPicker label="분" options={TIME_WHEEL_OPTIONS.minutes} value={draft.minute} onChange={update('minute')} />
          </div>
        )}
      </BottomSheet>
    </>
  )
}
