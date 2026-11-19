import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'
import { addDays, formatDateLabel } from '../../components/datetime.js'
import { todayString } from '../../components/dday.js'
import { formatMinutes, progress } from './tasks.js'

const json = (status, data) =>
  new Response(data === undefined ? null : JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })

const TODAY = todayString()
const SUBJECTS = [
  { id: 1, name: '자료구조', color: 2, examFormat: 'WRITTEN', difficulty: 4, studyAmount: 2, exam: { date: addDays(TODAY, 9), time: null, scope: null, weight: 'HIGH', scopeItems: [] } },
  { id: 2, name: '운영체제', color: 5, examFormat: 'MIXED', difficulty: 3, studyAmount: 4, exam: null },
]
const task = (id, over) => ({
  id,
  subjectId: 1,
  scopeItemId: 11,
  date: TODAY,
  kind: 'LEARN',
  title: '3장 학습 (1/2)',
  minutes: 80,
  reasonCode: 'PACE',
  reasonText: 'D-9 · 중요도 높음 · 학습량 적음',
  done: false,
  locked: false,
  ...over,
})

let calls
/** routes: { 'GET /tasks': data | (body) => data } — 없는 경로는 401 */
function stubApi(routes) {
  calls = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url, init = {}) => {
      const method = init.method ?? 'GET'
      const path = url.replace(/^\/api/, '').replace(/\?.*$/, '')
      const body = init.body ? JSON.parse(init.body) : undefined
      calls.push({ method, path, body })
      if (path === '/auth/csrf') return json(200, {})
      const route = routes[`${method} ${path}`] ?? Object.entries(routes).find(([k]) => new RegExp(`^${k}$`).test(`${method} ${path}`))?.[1]
      if (route === undefined) return json(401, {})
      const data = typeof route === 'function' ? route(body, path) : route
      return data instanceof Response ? data : json(200, data)
    }),
  )
}

const signedIn = { 'GET /auth/me': { id: 1, loginId: 'student1', nickname: null }, 'GET /subjects': SUBJECTS }

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=t'
})
afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
})

const renderAt = (path) =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )

test('formatMinutes와 진도율(분 기준)', () => {
  expect(formatMinutes(40)).toBe('40분')
  expect(formatMinutes(90)).toBe('1시간 30분')
  expect(formatMinutes(120)).toBe('2시간')
  expect(progress([task(1, { done: true, minutes: 30 }), task(2, { minutes: 90 })])).toEqual({ done: 30, total: 120, percent: 25 })
  expect(progress([]).percent).toBe(0)
})

test('플래너 오늘: 체크하면 저장하고, 고정 버튼으로 고정한다', async () => {
  stubApi({
    ...signedIn,
    'GET /tasks': [task(1), task(2, { date: addDays(TODAY, 1), title: '3장 학습 (2/2)' }), task(3, { date: null, title: '5장 복습', kind: 'REVIEW', minutes: 90 })],
    'PATCH /tasks/\\d+': (body, path) => task(Number(path.split('/')[2]), body),
  })
  renderAt('/planner')

  const check = await screen.findByRole('checkbox', { name: '3장 학습 (1/2) · 1시간 20분' })
  expect(screen.queryByRole('checkbox', { name: /3장 학습 \(2\/2\)/ })).not.toBeInTheDocument() // 내일 항목은 오늘 보기에 없다
  expect(screen.queryByRole('region', { name: '배치 못 한 항목' })).not.toBeInTheDocument() // 오늘 보기에는 없다
  expect(screen.getByRole('progressbar', { name: '전체 진도' })).toHaveAttribute('aria-valuenow', '0')

  fireEvent.click(check)
  await waitFor(() => expect(calls).toContainEqual({ method: 'PATCH', path: '/tasks/1', body: { done: true } }))
  expect(check).toBeChecked()
  expect(screen.getByRole('progressbar', { name: '전체 진도' })).toHaveAttribute('aria-valuenow', '32') // 80 / 250분

  const lock = screen.getByRole('button', { name: '3장 학습 (1/2) 고정' })
  fireEvent.click(lock)
  await waitFor(() => expect(lock).toHaveAttribute('aria-pressed', 'true'))
  expect(calls).toContainEqual({ method: 'PATCH', path: '/tasks/1', body: { locked: true } })
  expect(screen.queryByRole('button', { name: '5장 복습 고정' })).not.toBeInTheDocument() // 날짜 없는 항목은 고정 못 함
})

test('체크 저장이 실패하면 원래대로 되돌리고 알린다', async () => {
  stubApi({ ...signedIn, 'GET /tasks': [task(1)], 'PATCH /tasks/1': () => json(500, { message: '서버 오류' }) })
  renderAt('/planner')
  const check = await screen.findByRole('checkbox', { name: /3장 학습/ })
  fireEvent.click(check)
  expect(await screen.findByRole('alert')).toHaveTextContent('서버 오류')
  expect(check).not.toBeChecked()
})

test('플래너 날짜별·과목별 보기', async () => {
  stubApi({
    ...signedIn,
    'GET /tasks': [
      task(1),
      task(2, { date: addDays(TODAY, 1), title: '4장 학습', done: true }),
      task(3, { subjectId: 2, scopeItemId: 21, title: '1장 학습', date: addDays(TODAY, 2) }),
      task(4, { subjectId: 2, scopeItemId: 22, title: '2장 복습', kind: 'REVIEW', date: null }),
    ],
  })
  renderAt('/planner')
  await screen.findByRole('checkbox', { name: /3장 학습/ })

  fireEvent.click(screen.getByRole('button', { name: '날짜별' }))
  expect(screen.getByRole('checkbox', { name: /4장 학습/ })).toBeChecked()

  fireEvent.click(screen.getByRole('button', { name: '과목별' }))
  // 처음엔 시험이 가장 가까운 과목이 골라져 있다
  expect(screen.getByRole('button', { name: '자료구조' })).toHaveAttribute('aria-pressed', 'true')
  const ds = screen.getByRole('region', { name: '자료구조' })
  expect(within(ds).getByRole('progressbar', { name: '자료구조 진도' })).toHaveAttribute('aria-valuenow', '50')
  expect(screen.queryByRole('region', { name: '운영체제' })).not.toBeInTheDocument()
  expect(screen.queryByRole('region', { name: '배치 못 한 항목' })).not.toBeInTheDocument() // 자료구조에는 배치 못 한 항목이 없다

  // 다른 과목을 누르면 그 과목 일정만 보인다
  fireEvent.click(screen.getByRole('button', { name: '운영체제' }))
  expect(screen.getByRole('button', { name: '운영체제' })).toHaveAttribute('aria-pressed', 'true')
  expect(screen.getByRole('checkbox', { name: /1장 학습/ })).toBeInTheDocument()
  expect(screen.queryByRole('checkbox', { name: /3장 학습/ })).not.toBeInTheDocument()
  expect(screen.getByRole('region', { name: '배치 못 한 항목' })).toHaveTextContent('2장 복습')
})

test('일정이 없으면 만들기로 안내', async () => {
  stubApi({ ...signedIn, 'GET /tasks': [] })
  renderAt('/planner')
  expect(await screen.findByRole('link', { name: '일정을 만들어 보세요 ›' })).toHaveAttribute('href', '/planner/new')
})

const preview = (over) => ({
  start: TODAY,
  tasks: [
    { date: TODAY, subjectId: 1, scopeItemId: 11, kind: 'LEARN', title: '3장 학습', minutes: 80, reason: { code: 'PACE', text: 'D-9 · 중요도 높음 · 학습량 적음' } },
  ],
  days: [{ date: TODAY, capacity: 200, planned: 80, free: 120 }],
  shortage: null,
  warnings: [{ code: 'NO_SCOPE_ITEMS', subjectId: 1, date: null }],
  previewHash: 'h1',
  ...over,
})

test('미리보기: 저장하면 해시와 함께 수락하고 플래너로 돌아간다', async () => {
  stubApi({ ...signedIn, 'POST /schedule/preview': preview(), 'POST /schedule/accept': [task(1)], 'GET /tasks': [task(1)] })
  renderAt('/planner/new')

  expect(await screen.findByText('3장 학습 · 1시간 20분')).toBeInTheDocument()
  expect(screen.getByText(/자료구조: 범위를 항목으로 나눠 넣으면/)).toBeInTheDocument()
  expect(calls.filter((c) => c.path === '/tasks')).toHaveLength(0) // 미리보기 동안은 저장하지 않는다

  const save = screen.getByRole('button', { name: '이대로 저장' })
  await waitFor(() => expect(save).toBeEnabled())
  fireEvent.click(save)
  await waitFor(() =>
    expect(calls).toContainEqual({ method: 'POST', path: '/schedule/accept', body: { exclude: [], previewHash: 'h1' } }),
  )
  // 플래너로 돌아와 저장된 일정을 보여 준다(불러오는 중 화면의 제목은 곧 바뀌므로 다 불러온 뒤를 본다)
  expect(await screen.findByRole('link', { name: '일정 다시 조정' })).toHaveAttribute('href', '/planner/new')
})

test('플래너: 저장한 일정 이후 바뀐 것이 있으면 재조정을 안내한다', async () => {
  stubApi({
    ...signedIn,
    'GET /tasks': [task(1)],
    'GET /schedule/status': {
      hasTasks: true,
      reasons: [{ code: 'MISSED', subjectId: null, text: '지난 날 못 한 1개(80분)' }],
      summary: '지난 날 못 한 1개(80분) · 자료구조 시험 날짜 11/28 → 11/30',
    },
  })
  renderAt('/planner')
  const notice = await screen.findByRole('region', { name: '재조정 안내' })
  expect(notice).toHaveTextContent('일정에 반영되지 않은 변경이 있어요.')
  expect(notice).toHaveTextContent('자료구조 시험 날짜 11/28 → 11/30')
  expect(within(notice).getByRole('link', { name: '변경 전·후 보고 다시 조정' })).toHaveAttribute('href', '/planner/new')
})

test('플래너: 바뀐 것이 없으면 재조정 안내를 띄우지 않는다', async () => {
  stubApi({ ...signedIn, 'GET /tasks': [task(1)], 'GET /schedule/status': { hasTasks: true, reasons: [], summary: null } })
  renderAt('/planner')
  await screen.findByRole('link', { name: '일정 다시 조정' })
  await waitFor(() => expect(calls.some((c) => c.path === '/schedule/status')).toBe(true))
  expect(screen.queryByRole('region', { name: '재조정 안내' })).not.toBeInTheDocument()
})

test('재조정: 바뀐 날만 변경 전·후를 보여 주고, 그대로 두면 아무것도 저장하지 않는다', async () => {
  const before = { date: TODAY, subjectId: 1, scopeItemId: 11, kind: 'LEARN', title: '3장 학습 (1/2)', minutes: 80, done: false, locked: false }
  const kept = { ...before, title: '4장 학습 (1/1)', minutes: 30, done: true }
  const after = { ...before, title: '3장 학습 (1/3)', minutes: 60 }
  const revision = {
    reasons: [{ code: 'EXAM_DATE', subjectId: 1, text: '자료구조 시험 날짜 11/28 → 11/30' }],
    summary: '자료구조 시험 날짜 11/28 → 11/30',
    missedCount: 1,
    missedMinutes: 80,
    keptCount: 1,
    days: [{ date: TODAY, before: [before, kept], after: [kept, after] }],
  }
  stubApi({ ...signedIn, 'POST /schedule/preview': preview({ revision }), 'GET /tasks': [task(1)], 'GET /schedule/status': { hasTasks: true, reasons: [], summary: null } })
  renderAt('/planner/new')

  expect(await screen.findByRole('heading', { name: '일정 다시 조정' })).toBeInTheDocument()
  const compare = screen.getByRole('region', { name: '변경 전·후' })
  expect(compare).toHaveTextContent('자료구조 시험 날짜 11/28 → 11/30')
  expect(compare).toHaveTextContent('지난 날 못 한 1개(1시간 20분)를 남은 날에 다시 나눠요. 지난 기록은 그대로 남아요.')
  expect(compare).toHaveTextContent('완료하거나 고정한 1개는 움직이지 않아요.')
  expect(compare).toHaveTextContent('바뀌는 날 1일')
  const day = within(compare).getByRole('region', { name: formatDateLabel(TODAY) })
  expect(within(day).getByText('변경 전').parentElement).toHaveTextContent('3장 학습 (1/2) · 1시간 20분')
  expect(within(day).getByText('변경 후').parentElement).toHaveTextContent('3장 학습 (1/3) · 1시간')
  expect(day).toHaveTextContent('(완료, 그대로)')
  expect(screen.getByRole('button', { name: '이대로 바꾸기' })).toBeInTheDocument()

  fireEvent.click(screen.getByRole('link', { name: '그대로 두기' }))
  expect(await screen.findByRole('link', { name: '일정 다시 조정' })).toBeInTheDocument() // 플래너로 돌아옴
  expect(calls.some((c) => c.path === '/schedule/accept')).toBe(false)
})

test('미리보기: 시험이 너무 가까워 항목이 없으면 시험 날짜를 넣으라고 하지 않고 이유를 알린다', async () => {
  stubApi({
    ...signedIn,
    'POST /schedule/preview': preview({
      tasks: [],
      days: [],
      warnings: [{ code: 'EXAM_TOO_SOON', subjectId: 1, date: TODAY }],
    }),
  })
  renderAt('/planner/new')
  const notice = await screen.findByRole('list', { name: '일정 안내' })
  expect(notice).toHaveTextContent('자료구조: 시험(')
  expect(notice).toHaveTextContent('일정을 넣을 날이 남지 않았어요')
  expect(screen.queryByText(/과목 탭에서 시험 날짜를 넣어 주세요/)).not.toBeInTheDocument()
})

test('미리보기: 내일 시험인데 오늘 시간이 없으면 우선 항목을 날짜 없이 제안한다고 알린다', async () => {
  stubApi({
    ...signedIn,
    'POST /schedule/preview': preview({
      tasks: [{ date: null, subjectId: 1, scopeItemId: null, kind: 'FINAL', title: '자료구조 총정리', minutes: 80, reason: { code: 'UNPLACED', text: '내일 시험 · 오늘 시간이 모자라 못 넣은 우선 항목' } }],
      warnings: [{ code: 'IMMINENT', subjectId: 1, date: null }, { code: 'IMMINENT_SHORT', subjectId: 1, date: TODAY }],
    }),
  })
  renderAt('/planner/new')
  expect(await screen.findByText(/우선 항목\(총정리·중요한 복습\)을 날짜 없이 제안해요/)).toBeInTheDocument()
  expect(screen.getByRole('region', { name: '배치 못 한 항목' })).toHaveTextContent('자료구조 총정리')
})

test('미리보기 부족: 후보는 미리 체크되고, 빼고 다시 계산하면 exclude로 보낸다', async () => {
  const short = preview({
    tasks: [
      ...preview().tasks,
      { date: null, subjectId: 1, scopeItemId: 17, kind: 'REVIEW', title: '7장 복습', minutes: 60, reason: { code: 'UNPLACED', text: '시간이 모자라 아직 날짜를 정하지 못했어요' } },
    ],
    shortage: {
      totalMinutes: 60,
      byExam: [{ subjectId: 1, until: addDays(TODAY, 9), minutes: 60, cumulative: 60 }],
      candidates: [
        { subjectId: 1, scopeItemId: 17, kind: 'REVIEW', title: '7장 복습', minutes: 60, score: 0.83 },
        { subjectId: 1, scopeItemId: 16, kind: 'LEARN', title: '6장 학습', minutes: 200, score: 1.38 },
      ],
    },
  })
  stubApi({
    ...signedIn,
    'POST /schedule/preview': (body) => (body.exclude.length ? preview({ previewHash: 'h2', warnings: [] }) : short),
  })
  renderAt('/planner/new')

  expect(await screen.findByRole('heading', { name: '1시간 부족' })).toBeInTheDocument()
  const c1 = screen.getByRole('checkbox', { name: '자료구조 7장 복습 · 1시간' })
  const c2 = screen.getByRole('checkbox', { name: '자료구조 6장 학습 · 3시간 20분' })
  expect(c1).toBeChecked()
  fireEvent.click(c2) // 6장 학습은 빼지 않기로
  expect(screen.getByRole('link', { name: '공부 시간 늘리기' })).toHaveAttribute('href', '/settings')

  fireEvent.click(screen.getByRole('button', { name: '체크한 항목 빼고 다시 계산' }))
  await waitFor(() => expect(screen.queryByRole('heading', { name: '1시간 부족' })).not.toBeInTheDocument())
  expect(calls.at(-1)).toEqual({
    method: 'POST',
    path: '/schedule/preview',
    body: { exclude: [{ subjectId: 1, scopeItemId: 17, kind: 'REVIEW' }] },
  })
  expect(screen.getByText(/뺀 항목 1개/)).toBeInTheDocument()
})

test('미리보기: AI 문구와 배치 이유를 항목마다 보여 주고, 저장한 뒤 플래너 할 일에도 보인다', async () => {
  const phrased = preview({
    phrasing: 'AI',
    phrasingCode: null,
    tasks: [{ ...preview().tasks[0], detail: '<b>3장</b> 핵심 개념 정리하고 서술형 답안 써 보기', reason: { code: 'PACE', text: 'D-9 · 서술형 출제가 확인돼 먼저 배치' } }],
  })
  const saved = task(1, { detail: '3장 핵심 개념 정리하고 서술형 답안 써 보기', reasonText: 'D-9 · 서술형 출제가 확인돼 먼저 배치' })
  stubApi({ ...signedIn, 'POST /schedule/preview': phrased, 'POST /schedule/accept': [saved], 'GET /tasks': [saved] })
  renderAt('/planner/new')

  const item = (await screen.findByText('3장 학습 · 1시간 20분')).closest('li')
  expect(item).toHaveTextContent('<b>3장</b> 핵심 개념 정리하고 서술형 답안 써 보기') // 글자로만 넣는다
  expect(item.querySelector('b')).toBeNull()
  expect(item).toHaveTextContent('D-9 · 서술형 출제가 확인돼 먼저 배치')
  expect(screen.queryByLabelText('문구 안내')).not.toBeInTheDocument()
  expect(calls.some((c) => c.path === '/schedule/accept')).toBe(false) // 수락 전에는 저장하지 않는다

  const save = screen.getByRole('button', { name: '이대로 저장' })
  await waitFor(() => expect(save).toBeEnabled())
  fireEvent.click(save)
  const row = (await screen.findByRole('checkbox', { name: '3장 학습 (1/2) · 1시간 20분' })).closest('li')
  expect(row).toHaveTextContent('3장 핵심 개념 정리하고 서술형 답안 써 보기')
  expect(row).toHaveTextContent('D-9 · 서술형 출제가 확인돼 먼저 배치')
})

test('미리보기: AI 한도에 걸리면 규칙 문구 그대로 보여 주고 이유를 알린다', async () => {
  stubApi({ ...signedIn, 'POST /schedule/preview': preview({ phrasing: 'RULE', phrasingCode: 'AI_DAILY_LIMIT' }) })
  renderAt('/planner/new')
  const item = (await screen.findByText('3장 학습 · 1시간 20분')).closest('li')
  expect(item).toHaveTextContent('D-9 · 중요도 높음 · 학습량 적음')
  expect(screen.getByLabelText('문구 안내')).toHaveTextContent('오늘 AI 문구 횟수를 다 써서 기본 문구로 보여 드려요. 날짜와 시간은 그대로예요.')
  expect(screen.getByRole('button', { name: '이대로 저장' })).toBeInTheDocument()
})

test('수락 직전에 일정이 바뀌었으면(409) 다시 계산해 보여 준다', async () => {
  let n = 0
  stubApi({
    ...signedIn,
    'POST /schedule/preview': () => preview({ previewHash: `h${++n}` }),
    'POST /schedule/accept': () => json(409, { code: 'PREVIEW_STALE', message: '바뀜' }),
  })
  renderAt('/planner/new')
  const save = await screen.findByRole('button', { name: '이대로 저장' })
  await waitFor(() => expect(save).toBeEnabled())
  fireEvent.click(save)
  expect(await screen.findByRole('status')).toHaveTextContent('다시 계산한 결과')
  expect(calls.filter((c) => c.path === '/schedule/preview')).toHaveLength(2)
})

test('캘린더: 날짜별 할 일 양과 시험일, 날짜를 누르면 그날 목록', async () => {
  const exam = SUBJECTS[0].exam.date
  stubApi({
    ...signedIn,
    'GET /tasks': [task(1), task(2, { date: addDays(TODAY, 1), title: '4장 학습', minutes: 60 })],
  })
  renderAt(`/calendar?date=${TODAY}`)

  expect(await screen.findByRole('checkbox', { name: /3장 학습/ })).toBeInTheDocument()
  const tomorrow = addDays(TODAY, 1)
  const [, m, d] = tomorrow.split('-').map(Number)
  // 주간 보기에 내일이 없을 수 있어(일요일) 월간에서 고른다
  fireEvent.click(screen.getByRole('button', { name: '월간' }))
  if (Number(tomorrow.split('-')[1]) !== Number(TODAY.split('-')[1])) fireEvent.click(screen.getByRole('button', { name: '다음 달' }))
  fireEvent.click(screen.getByRole('button', { name: new RegExp(`^${m}월 ${d}일 .*할 일 1시간`) }))
  expect(screen.getByRole('checkbox', { name: '4장 학습 · 1시간' })).toBeInTheDocument()
  expect(screen.queryByRole('checkbox', { name: /3장 학습/ })).not.toBeInTheDocument()

  // 시험일 표시
  const [, em, ed] = exam.split('-').map(Number)
  renderAt(`/calendar?date=${exam}`)
  expect(await screen.findAllByRole('button', { name: new RegExp(`^${em}월 ${ed}일 .*시험: 자료구조`) })).not.toHaveLength(0)
})

test('홈: 오늘 할 일을 보여 주고 바로 체크할 수 있다', async () => {
  stubApi({
    ...signedIn,
    'GET /tasks': [task(1), task(2, { title: '4장 학습', done: true, minutes: 40 })],
    'PATCH /tasks/1': () => task(1, { done: true }),
  })
  renderAt('/')
  expect(await screen.findByText('2개 중 1개 완료 · 2시간')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('checkbox', { name: /3장 학습/ }))
  await waitFor(() => expect(calls).toContainEqual({ method: 'PATCH', path: '/tasks/1', body: { done: true } }))
})

test('과목 탭에 일정 기준 진도율', async () => {
  stubApi({ ...signedIn, 'GET /tasks': [task(1, { done: true, minutes: 30 }), task(2, { minutes: 90 })] })
  renderAt('/subjects')
  expect(await screen.findByRole('progressbar', { name: '진도' })).toHaveAttribute('aria-valuenow', '25')
})
