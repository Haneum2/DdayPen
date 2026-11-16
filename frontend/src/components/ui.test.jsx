import { fireEvent, render, screen } from '@testing-library/react'
import { expect, test } from 'vitest'
import { formatDday } from './dday.js'
import { Checkbox, DdayStamp, SubjectTag, TextInput } from './ui.jsx'

test('formatDday', () => {
  expect(formatDday(3)).toBe('D-3')
  expect(formatDday(0)).toBe('D-Day')
  expect(formatDday(-2)).toBe('D+2')
})

test('DdayStamp는 스크린리더용 이름을 가진다', () => {
  render(<DdayStamp days={5} label="자료구조" />)
  expect(screen.getByRole('img', { name: '자료구조 D-5' })).toBeInTheDocument()
})

test('Checkbox는 라벨로 찾고 클릭으로 체크된다', () => {
  render(<Checkbox label="3장 정리" />)
  const box = screen.getByRole('checkbox', { name: '3장 정리' })
  fireEvent.click(box)
  expect(box).toBeChecked()
})

test('TextInput은 라벨과 연결되고 오류를 알린다', () => {
  render(<TextInput label="과목명" error="필수 항목" />)
  const input = screen.getByLabelText('과목명')
  expect(input).toHaveAttribute('aria-invalid', 'true')
  expect(input).toHaveAccessibleDescription('필수 항목')
})

test('SubjectTag는 색과 함께 과목명을 보여 준다', () => {
  render(<SubjectTag name="운영체제" color={2} />)
  expect(screen.getByText('운영체제').style.getPropertyValue('--tag-color')).toBe('var(--subject-2)')
})
