import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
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
    scopeItems: [],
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
        studyAmount: 2,
        exam: { date: todayString(inTenDays), time: '10:30:00', scope: '3~7장', weight: 'HIGH' },
      },
      { id: 8, name: '영어회화', color: 5, examFormat: 'OTHER', difficulty: 2, studyAmount: 4, exam: null },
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

test('범위 글을 항목으로 나누고 순서·중요도를 바꿔 저장한다', async () => {
  const exam = { date: '2099-12-01', time: null, scope: '3장, 4장\n5장', weight: 'HIGH', scopeItems: [{ id: 31, name: '3장', importance: 'HIGH', volume: 'NORMAL', source: 'AI' }] }
  const subject = { id: 7, name: '자료구조', color: 2, examFormat: 'WRITTEN', difficulty: 4, studyAmount: 2, exam }
  document.cookie = 'XSRF-TOKEN=t'
  const fetchMock = vi.fn(async (url) => {
    if (url === '/api/auth/me') return json(200, { id: 1, loginId: 'student1' })
    if (url === '/api/subjects/7') return json(200, subject)
    if (url === '/api/subjects' || url === '/api/tasks') return json(200, [])
    return json(401, {})
  })
  vi.stubGlobal('fetch', fetchMock)
  render(
    <MemoryRouter initialEntries={['/subjects/7/edit']}>
      <App />
    </MemoryRouter>,
  )

  expect(await screen.findByLabelText('항목 1 (AI 분석)')).toHaveValue('3장')
  fireEvent.click(screen.getByRole('button', { name: '범위 글에서 항목 만들기' })) // 이미 있는 3장은 다시 넣지 않는다
  expect(screen.getByLabelText('항목 2')).toHaveValue('4장')
  expect(screen.getByLabelText('항목 3')).toHaveValue('5장')

  fireEvent.click(screen.getByRole('button', { name: '5장 위로' }))
  const items = screen.getAllByRole('listitem').filter((li) => li.classList.contains('scope-item'))
  fireEvent.click(within(items[1]).getByLabelText('확실하지 않음'))
  fireEvent.click(within(items[2]).getByLabelText('많음'))
  fireEvent.click(screen.getByRole('button', { name: '4장 삭제' }))
  fireEvent.click(screen.getByRole('button', { name: '+ 항목 추가' }))
  fireEvent.change(screen.getByLabelText('항목 3'), { target: { value: '부록' } })

  fireEvent.click(screen.getByRole('button', { name: '저장' }))
  await waitFor(() => expect(fetchMock.mock.calls.some(([, i]) => i?.method === 'PUT')).toBe(true))
  const put = fetchMock.mock.calls.find(([, i]) => i?.method === 'PUT')
  expect(JSON.parse(put[1].body).exam.scopeItems).toEqual([
    { id: 31, name: '3장', importance: 'HIGH', volume: 'NORMAL', source: 'AI' },
    { name: '5장', importance: 'UNSURE', volume: 'NORMAL', source: 'MANUAL' },
    { name: '부록', importance: 'NORMAL', volume: 'NORMAL', source: 'MANUAL' },
  ])
})

test('범위 항목 이름이 비어 있으면 저장하지 않는다', () => {
  const f = { ...emptyForm(), name: 'a', examDate: '2099-12-01', scopeItems: [{ key: 'k', name: ' ', importance: 'NORMAL', volume: 'NORMAL' }] }
  expect(validate(f, { today: '2026-11-18' }).scopeItems).toBe('이름이 빈 범위 항목이 있어요.')
  expect(validate({ ...f, examDate: '' }, { today: '2026-11-18' }).examDate).toBe('시험 날짜를 입력해 주세요.')
})

test('과목 삭제: 팝업에서 확인해야 지우고, 취소하면 그대로, 실패하면 팝업에 알린다', async () => {
  let deleteStatus = 500
  const fetchMock = vi.fn(async (url, options) => {
    if (options?.method === 'DELETE')
      return deleteStatus === 204 ? new Response(null, { status: 204 }) : json(500, { message: '삭제하지 못했어요.' })
    if (url === '/api/auth/me') return json(200, { id: 1, loginId: 'student1' })
    if (url === '/api/subjects/7')
      return json(200, { id: 7, name: '자료구조', color: 2, examFormat: 'WRITTEN', difficulty: 4, studyAmount: 2, exam: null })
    return json(200, [])
  })
  vi.stubGlobal('fetch', fetchMock)
  const deletes = () => fetchMock.mock.calls.filter(([, o]) => o?.method === 'DELETE')
  render(
    <MemoryRouter initialEntries={['/subjects/7/edit']}>
      <App />
    </MemoryRouter>,
  )

  const open = await screen.findByRole('button', { name: '과목 삭제' })
  fireEvent.click(open)
  const dialog = screen.getByRole('dialog', { name: '과목을 삭제할까요?' })
  expect(within(dialog).getByText('자료구조')).toBeInTheDocument()
  expect(deletes()).toHaveLength(0)

  fireEvent.click(within(dialog).getByRole('button', { name: '취소' }))
  await waitFor(() => expect(dialog).not.toHaveAttribute('open'))
  expect(deletes()).toHaveLength(0)

  fireEvent.click(open)
  fireEvent.click(within(dialog).getByRole('button', { name: '삭제' }))
  expect(await within(dialog).findByRole('alert')).toHaveTextContent('삭제하지 못했어요.')

  deleteStatus = 204
  await waitFor(() => expect(within(dialog).getByRole('button', { name: '삭제' })).toBeEnabled())
  fireEvent.click(within(dialog).getByRole('button', { name: '삭제' }))
  expect(await screen.findByRole('link', { name: '+ 과목 추가' })).toBeInTheDocument()
  expect(deletes()).toHaveLength(2)
  expect(deletes()[1][0]).toBe('/api/subjects/7')
})
