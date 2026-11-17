import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'
import { daysUntil, todayString } from '../../components/dday.js'
import { emptyForm, toRequest, validate } from './subjectForm.js'

const json = (status, data) =>
  new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
})

test('daysUntil: 기기 시간대의 날짜 기준으로 센다', () => {
  const today = new Date(2026, 10, 17, 23, 59) // 11월 17일 밤
  expect(daysUntil('2026-11-17', today)).toBe(0)
  expect(daysUntil('2026-11-18', today)).toBe(1)
  expect(daysUntil('2026-12-01', today)).toBe(14)
  expect(daysUntil('2026-11-15', today)).toBe(-2)
  expect(todayString(today)).toBe('2026-11-17')
})

test('과목 폼 검증: 과거 시험 날짜·빈 과목명·날짜 없는 범위', () => {
  const today = '2026-11-17'
  const base = { ...emptyForm(), name: '자료구조' }

  expect(validate(base, { today })).toEqual({})
  expect(validate({ ...base, name: '  ' }, { today }).name).toBeTruthy()
  expect(validate({ ...base, examDate: '2026-11-16' }, { today }).examDate).toBe('시험 날짜는 오늘이나 그 이후여야 해요.')
  expect(validate({ ...base, examDate: '2026-11-17' }, { today })).toEqual({})
  expect(validate({ ...base, scope: '3장' }, { today }).examDate).toBe('시험 날짜를 입력해 주세요.')
  // 이미 지난 시험이어도 날짜를 안 바꿨으면 통과 (서버와 같은 규칙)
  expect(validate({ ...base, examDate: '2026-11-10' }, { today, originalDate: '2026-11-10' })).toEqual({})
})

test('시험 날짜가 비어 있으면 exam 없이 보낸다', () => {
  expect(toRequest({ ...emptyForm(), name: ' 자료구조 ' })).toMatchObject({ name: '자료구조', exam: null })
  expect(toRequest({ ...emptyForm(), name: 'a', examDate: '2026-12-01', scope: ' ' }).exam).toEqual({
    date: '2026-12-01',
    time: null,
    scope: null,
    weight: 'NORMAL',
  })
})

function stubApi(routes) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url) => {
      const key = Object.keys(routes).find((k) => url === `/api${k}`)
      return key ? json(200, routes[key]) : json(401, {})
    }),
  )
}

test('로그인하지 않았으면 로그인 화면으로 보낸다 (온보딩을 본 기기)', async () => {
  localStorage.setItem('ddaypen.onboarded', '1')
  stubApi({})
  render(
    <MemoryRouter initialEntries={['/subjects']}>
      <App />
    </MemoryRouter>,
  )
  expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
})

test('과목 탭: 하단 탭 4개와 과목별 D-day를 보여 준다', async () => {
  const inTenDays = new Date()
  inTenDays.setDate(inTenDays.getDate() + 10)
  stubApi({
    '/auth/me': { id: 1, loginId: 'student1' },
    '/subjects': [
      {
        id: 7,
        name: '자료구조',
        color: 2,
        examFormat: 'WRITTEN',
        difficulty: 4,
        confidence: 2,
        exam: { date: todayString(inTenDays), time: '10:30:00', scope: '3~7장', weight: 'HIGH' },
      },
      { id: 8, name: '영어회화', color: 5, examFormat: 'OTHER', difficulty: 2, confidence: 4, exam: null },
    ],
  })
  render(
    <MemoryRouter initialEntries={['/subjects']}>
      <App />
    </MemoryRouter>,
  )

  const card = (await screen.findByRole('link', { name: '자료구조 수정' })).closest('li')
  expect(within(card).getByRole('img', { name: 'D-10' })).toBeInTheDocument()
  expect(within(card).getByText('3~7장')).toBeInTheDocument()
  expect(screen.getByText('시험 정보를 아직 안 넣었어요.')).toBeInTheDocument()

  const tabs = within(screen.getByRole('navigation', { name: '주요 화면' })).getAllByRole('link')
  expect(tabs.map((t) => t.textContent)).toEqual(['홈', '플래너', '캘린더', '과목', '메모'])
  expect(tabs[3]).toHaveClass('active')
})
