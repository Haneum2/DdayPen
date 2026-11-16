import { fireEvent, render, screen, within } from '@testing-library/react'
import { useState } from 'react'
import { expect, test } from 'vitest'
import {
  YEARS_AHEAD,
  clampDate,
  dateWheelOptions,
  daysInMonth,
  formatDateLabel,
  formatTimeLabel,
  from12h,
  initialTime,
  to12h,
} from './datetime.js'
import { DateField, TimeField } from './pickers.jsx'

const TODAY = new Date(2026, 10, 17) // 2026-11-17 (화)

test('달마다 날수: 2월·윤년', () => {
  expect(daysInMonth(2026, 2)).toBe(28)
  expect(daysInMonth(2028, 2)).toBe(29)
  expect(daysInMonth(2026, 11)).toBe(30)
  expect(clampDate({ year: 2026, month: 2, day: 31 })).toEqual({ year: 2026, month: 2, day: 28 })
})

test('min 이전 날짜는 휠에 나오지 않고, 년은 올해부터 YEARS_AHEAD년 뒤까지', () => {
  const opts = dateWheelOptions({ year: 2026, month: 11, day: 20 }, { min: '2026-11-17', today: TODAY })
  expect(opts.years[0].value).toBe(2026)
  expect(opts.years.at(-1).value).toBe(2026 + YEARS_AHEAD)
  expect(opts.months.map((o) => o.value)).toEqual([11, 12])
  expect(opts.days[0]).toEqual({ value: 17, label: '17일 (화)' })
  expect(opts.days.at(-1).value).toBe(30)

  // 다음 해를 고르면 1월부터 다 나온다
  expect(dateWheelOptions({ year: 2027, month: 1, day: 1 }, { min: '2026-11-17', today: TODAY }).months).toHaveLength(12)
  // 이전 날짜로 보정되면 min으로
  expect(clampDate({ year: 2026, month: 11, day: 3 }, { min: '2026-11-17', today: TODAY })).toEqual({
    year: 2026,
    month: 11,
    day: 17,
  })
})

test('년 범위는 실행하는 해를 기준으로 함께 밀린다', () => {
  const later = new Date(2031, 0, 5)
  const years = dateWheelOptions({ year: 2031, month: 1, day: 5 }, { min: '2031-01-05', today: later }).years
  expect(years[0].value).toBe(2031)
  expect(years.at(-1).value).toBe(2031 + YEARS_AHEAD)
})

test('오전/오후 변환과 표시', () => {
  expect(to12h('00:05')).toEqual({ period: 'AM', hour: 12, minute: 5 })
  expect(to12h('12:00')).toEqual({ period: 'PM', hour: 12, minute: 0 })
  expect(to12h('14:35')).toEqual({ period: 'PM', hour: 2, minute: 35 })
  expect(from12h({ period: 'AM', hour: 12, minute: 5 })).toBe('00:05')
  expect(from12h({ period: 'PM', hour: 12, minute: 0 })).toBe('12:00')
  expect(from12h({ period: 'PM', hour: 2, minute: 35 })).toBe('14:35')
  expect(formatTimeLabel('10:30:00')).toBe('오전 10:30')
  expect(formatTimeLabel('13:05')).toBe('오후 1:05')
  expect(initialTime('10:33').minute).toBe(30) // 5분 단위로 맞춘다
  expect(formatDateLabel('2026-11-27', TODAY)).toBe('11월 27일 (금)')
  expect(formatDateLabel('2027-01-04', TODAY)).toBe('2027년 1월 4일 (월)')
})

function Harness({ Field, initial = '', ...props }) {
  const [value, setValue] = useState(initial)
  return (
    <>
      <Field label="시험" value={value} onChange={setValue} clearable {...props} />
      <output data-testid="value">{value}</output>
    </>
  )
}

const valueText = () => screen.getByTestId('value').textContent

test('날짜: 입력칸을 누르면 시트가 열리고, 휠에서 고르고 확인하면 반영된다', () => {
  render(<Harness Field={DateField} initial="2030-03-10" />)

  fireEvent.click(screen.getByRole('button', { name: /시험/ }))
  const sheet = screen.getByRole('dialog', { name: '시험' })
  expect(sheet).toHaveAttribute('open')

  fireEvent.click(within(sheet).getByRole('option', { name: '4월' }))
  fireEvent.keyDown(within(sheet).getByRole('listbox', { name: '일' }), { key: 'ArrowDown' }) // 10일 → 11일
  fireEvent.click(within(sheet).getByRole('button', { name: '확인' }))

  expect(valueText()).toBe('2030-04-11')
  expect(sheet).not.toHaveAttribute('open')
})

test('날짜: 취소하면 바뀌지 않고, 지우기를 누르면 비워진다', () => {
  render(<Harness Field={DateField} initial="2030-03-10" />)

  fireEvent.click(screen.getByRole('button', { name: /시험/ }))
  fireEvent.click(screen.getByRole('option', { name: '5월' }))
  fireEvent.click(screen.getByRole('button', { name: '취소' }))
  expect(valueText()).toBe('2030-03-10')

  fireEvent.click(screen.getByRole('button', { name: /시험/ }))
  fireEvent.click(screen.getByRole('button', { name: '지우기' }))
  expect(valueText()).toBe('')
})

test('날짜: 31일을 고른 뒤 30일까지인 달로 바꾸면 30일로 맞춰진다', () => {
  render(<Harness Field={DateField} initial="2030-01-31" />)
  fireEvent.click(screen.getByRole('button', { name: /시험/ }))
  fireEvent.click(screen.getByRole('option', { name: '4월' }))
  fireEvent.click(screen.getByRole('button', { name: '확인' }))
  expect(valueText()).toBe('2030-04-30')
})

test('시간: 오후 2시 35분을 고르면 "14:35"로 저장된다', () => {
  render(<Harness Field={TimeField} />)

  fireEvent.click(screen.getByRole('button', { name: /시험/ }))
  fireEvent.click(screen.getByRole('option', { name: '오후' }))
  fireEvent.click(screen.getByRole('option', { name: '2시' }))
  fireEvent.click(screen.getByRole('option', { name: '35분' }))
  fireEvent.click(screen.getByRole('button', { name: '확인' }))

  expect(valueText()).toBe('14:35')
  expect(screen.getByRole('button', { name: /시험/ })).toHaveTextContent('오후 2:35')
})
