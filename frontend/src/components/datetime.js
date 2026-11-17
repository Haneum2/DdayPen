// DateField · TimeField(바텀시트 + 휠)에서 쓰는 날짜·시간 계산. 값 형식은 서버와 같은 "YYYY-MM-DD", "HH:MM".
import { todayString } from './dday.js'

/** 년 휠: 올해부터 몇 년 뒤까지. 실행하는 해 기준이라 해가 바뀌어도 범위가 함께 밀린다. */
export const YEARS_AHEAD = 10
export const MINUTE_STEP = 5

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']
const pad = (n) => String(n).padStart(2, '0')

export const daysInMonth = (year, month) => new Date(year, month, 0).getDate() // month: 1~12
export const weekdayOf = (year, month, day) => WEEKDAYS[new Date(year, month - 1, day).getDay()]

export function splitDate(value) {
  const [year, month, day] = value.split('-').map(Number)
  return { year, month, day }
}

export const joinDate = ({ year, month, day }) => `${year}-${pad(month)}-${pad(day)}`

/** "2026-11-27" → "2026년 11월 27일 (금)" (올해면 년 생략) */
export function formatDateLabel(value, today = new Date()) {
  const { year, month, day } = splitDate(value)
  const prefix = year === today.getFullYear() ? '' : `${year}년 `
  return `${prefix}${month}월 ${day}일 (${weekdayOf(year, month, day)})`
}

/**
 * 휠에 보여 줄 선택지. min("YYYY-MM-DD")보다 이전 날짜는 아예 빼서 고를 수 없게 한다.
 * draft는 clampDate를 거친 값이어야 한다.
 */
export function dateWheelOptions(draft, { min, today = new Date() } = {}) {
  const m = min ? splitDate(min) : null
  const range = (from, to) => Array.from({ length: to - from + 1 }, (_, i) => from + i)

  const years = range(m ? m.year : today.getFullYear(), today.getFullYear() + YEARS_AHEAD)
  const months = range(m && draft.year === m.year ? m.month : 1, 12)
  const days = range(m && draft.year === m.year && draft.month === m.month ? m.day : 1, daysInMonth(draft.year, draft.month))

  return {
    years: years.map((y) => ({ value: y, label: `${y}년` })),
    months: months.map((mo) => ({ value: mo, label: `${mo}월` })),
    days: days.map((d) => ({ value: d, label: `${d}일 (${weekdayOf(draft.year, draft.month, d)})` })),
  }
}

/** 날수(2월·윤년)와 min, 년 범위에 맞게 보정한다. */
export function clampDate(draft, { min, today = new Date() } = {}) {
  const lastYear = today.getFullYear() + YEARS_AHEAD
  let { year, month, day } = draft
  year = Math.min(year, lastYear)
  day = Math.min(day, daysInMonth(year, month))
  if (min && joinDate({ year, month, day }) < min) return splitDate(min) // 같은 형식이라 문자열 비교 = 날짜 비교
  return { year, month, day }
}

/** 시트를 열 때 휠의 시작 위치: 기존 값 → min → 오늘 */
export function initialDate(value, { min, today = new Date() } = {}) {
  return clampDate(splitDate(value || min || todayString(today)), { min, today })
}

// ---------- 시간 ----------

/** "14:35" → { period: 'PM', hour: 2, minute: 35 } */
export function to12h(value) {
  const [h, minute] = value.split(':').map(Number)
  return { period: h < 12 ? 'AM' : 'PM', hour: h % 12 === 0 ? 12 : h % 12, minute }
}

/** { period: 'PM', hour: 12, minute: 0 } → "12:00", { AM, 12, 5 } → "00:05" */
export function from12h({ period, hour, minute }) {
  const h = (hour % 12) + (period === 'PM' ? 12 : 0)
  return `${pad(h)}:${pad(minute)}`
}

/** "10:30" 또는 서버 형식 "10:30:00" → "오전 10:30" */
export function formatTimeLabel(value) {
  const { period, hour, minute } = to12h(value)
  return `${period === 'AM' ? '오전' : '오후'} ${hour}:${pad(minute)}`
}

/** 시트를 열 때 휠의 시작 위치. 분은 MINUTE_STEP에 맞춰 내림(예전에 1분 단위로 넣은 값 대비). */
export function initialTime(value) {
  const t = to12h(value || '09:00')
  return { ...t, minute: t.minute - (t.minute % MINUTE_STEP) }
}

export const TIME_WHEEL_OPTIONS = {
  periods: [
    { value: 'AM', label: '오전' },
    { value: 'PM', label: '오후' },
  ],
  hours: Array.from({ length: 12 }, (_, i) => ({ value: i + 1, label: `${i + 1}시` })),
  minutes: Array.from({ length: 60 / MINUTE_STEP }, (_, i) => ({ value: i * MINUTE_STEP, label: `${pad(i * MINUTE_STEP)}분` })),
}


/** "YYYY-MM-DD"에 n일을 더한다(기기 시간대 기준). */
export function addDays(value, n) {
  const { year, month, day } = splitDate(value)
  const d = new Date(year, month - 1, day + n)
  return joinDate({ year: d.getFullYear(), month: d.getMonth() + 1, day: d.getDate() })
}

/** 그 날짜가 속한 주의 월요일 */
export function mondayOf(value) {
  const { year, month, day } = splitDate(value)
  return addDays(value, -((new Date(year, month - 1, day).getDay() + 6) % 7))
}
