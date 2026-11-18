import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'

const json = (status, data) =>
  new Response(data === undefined ? null : JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

const ITEMS = [
  { id: 31, name: '3장', importance: 'NORMAL', volume: 'NORMAL', source: 'MANUAL' },
  { id: 32, name: '4장', importance: 'NORMAL', volume: 'NORMAL', source: 'MANUAL' },
]
const SUBJECT = {
  id: 7,
  name: '자료구조',
  color: 2,
  examFormat: 'WRITTEN',
  difficulty: 3,
  studyAmount: 3,
  exam: { date: '2099-12-01', time: null, scope: '3장, 4장', weight: 'NORMAL', scopeItems: ITEMS },
}
const AI_STATUS = { ownKey: null, serviceProvider: 'GEMINI', serviceAvailable: true, budgetExhausted: false, usage: [] }
const MEMO = '3장은 서술형으로 꼭 나온다고 하심. 6장 해시도 시험에 나옴.'
const NOTE = { id: 1, subjectId: 7, content: MEMO, analysisStatus: 'NONE', analysisMode: null, analysis: null, analyzedAt: null }
const AI_ANALYSIS = {
  items: [
    { scopeItemId: 31, newName: null, importance: 'HIGH', examFormat: 'ESSAY', evidence: ['3장은 서술형으로 꼭 나온다고 하심.'], note: null },
    { scopeItemId: null, newName: '6장 해시', importance: 'HIGH', examFormat: null, evidence: ['6장 해시도 시험에 나옴.'], note: null },
  ],
  cautions: [{ text: '계산기 사용 금지', evidence: ['계산기는 못 씀.'] }],
  questions: ['6장도 이번 시험 범위인가요?'],
}
const analyzed = (mode, analysis = AI_ANALYSIS) => ({ ...NOTE, analysisStatus: 'ANALYZED', analysisMode: mode, analysis, analyzedAt: 't' })

let calls
function stubApi(routes) {
  calls = []
  document.cookie = 'XSRF-TOKEN=t'
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url, init = {}) => {
      const method = init.method ?? 'GET'
      const path = url.replace(/^\/api/, '')
      const body = init.body ? JSON.parse(init.body) : undefined
      calls.push({ method, path, body })
      const route = routes[`${method} ${path}`]
      if (route === undefined) return json(401, {})
      const data = typeof route === 'function' ? route(body) : route
      return data instanceof Response ? data : json(200, data)
    }),
  )
}

const base = {
  'GET /auth/me': { id: 1, loginId: 'student1' },
  'GET /subjects': [SUBJECT],
  'GET /subjects/7': SUBJECT,
  'GET /ai/status': AI_STATUS,
  'GET /subjects/7/notes': [NOTE],
}

beforeEach(() => localStorage.clear())
afterEach(() => vi.unstubAllGlobals())

const renderNotes = () =>
  render(
    <MemoryRouter initialEntries={['/notes']}>
      <App />
    </MemoryRouter>,
  )

async function analyzeWith(name) {
  await screen.findByText(MEMO) // 메모를 다 불러온 뒤
  fireEvent.click(screen.getByRole('button', { name }))
}

test('AI 분석 결과를 근거와 함께 보여 주고, 확인 전에는 반영하지 않는다', async () => {
  stubApi({ ...base, 'POST /notes/1/analyze': analyzed('AI') })
  renderNotes()
  await analyzeWith('AI로 분석')

  const review = await screen.findByRole('region', { name: '분석 결과 확인' })
  expect(review).toHaveTextContent('AI 분석 결과')
  expect(within(review).getByRole('group', { name: '3장 중요도' })).toHaveTextContent('지금 보통 → 제안 높음')
  expect(within(review).getByLabelText('높음', { selector: '[name="imp-1-31"]' })).toBeChecked() // 제안값을 미리 고름
  expect(review).toHaveTextContent('출제 형태: 서술형')
  expect(within(review).getByRole('list', { name: '3장 근거' })).toHaveTextContent('3장은 서술형으로 꼭 나온다고 하심.')
  expect(within(review).getByRole('checkbox', { name: '6장 해시 추가' })).toBeChecked() // AI가 제안한 새 항목
  expect(within(review).getByRole('note', { name: '확인이 필요한 점' })).toHaveTextContent('6장도 이번 시험 범위인가요?')
  expect(review).toHaveTextContent('계산기 사용 금지')

  expect(calls.some((c) => c.path.endsWith('/confirm') || c.method === 'PUT')).toBe(false)
})

test('중요도·새 항목을 고쳐 확인하면 바뀐 것만 보내고, 새 항목은 AI 제안·직접 추가를 구분한다', async () => {
  stubApi({
    ...base,
    'POST /notes/1/analyze': analyzed('AI'),
    'POST /notes/1/confirm': () => ({ ...analyzed('AI'), analysisStatus: 'CONFIRMED' }),
  })
  renderNotes()
  await analyzeWith('AI로 분석')
  const review = await screen.findByRole('region', { name: '분석 결과 확인' })

  fireEvent.click(within(within(review).getByRole('group', { name: '4장 중요도' })).getByLabelText('확실하지 않음'))
  fireEvent.change(within(review).getByLabelText('항목 이름'), { target: { value: '6장 해시 테이블' } })
  fireEvent.change(within(review).getByLabelText('추가할 항목 이름'), { target: { value: '부록' } })
  fireEvent.click(within(review).getByRole('button', { name: '+ 추가' }))
  fireEvent.click(within(review).getByRole('button', { name: '확인하고 범위 항목에 반영' }))

  await waitFor(() => expect(calls.some((c) => c.path === '/notes/1/confirm')).toBe(true))
  expect(calls.find((c) => c.path === '/notes/1/confirm').body).toEqual({
    items: [
      { scopeItemId: 31, importance: 'HIGH' },
      { scopeItemId: 32, importance: 'UNSURE' },
    ],
    newItems: [
      { name: '6장 해시 테이블', importance: 'HIGH', fromAnalysis: true },
      { name: '부록', importance: 'NORMAL', fromAnalysis: false },
    ],
  })
  expect(await screen.findByRole('status')).toHaveTextContent('범위 항목에 반영했어요')
  expect(screen.getByText('확인됨')).toBeInTheDocument()
})

test('한도·월 예산에 걸리면 선택지 팝업에서 직접 입력(규칙 제안값)으로 이어 간다', async () => {
  const ruleAnalysis = { items: [{ scopeItemId: 31, newName: null, importance: 'HIGH', examFormat: 'ESSAY', evidence: ['3장은 서술형으로 꼭 나온다고 하심.'], note: null }], cautions: [], questions: [] }
  stubApi({
    ...base,
    'POST /notes/1/analyze': (body) =>
      body.mode === 'AI'
        ? json(429, { code: 'AI_BUDGET_EXHAUSTED', message: '이번 달 무료 AI 사용량이 모두 소진됐어요.', options: ['RETRY_TOMORROW', 'CONTINUE_WITHOUT_AI', 'CONNECT_OWN_KEY'] })
        : analyzed('RULE', ruleAnalysis),
  })
  renderNotes()
  await analyzeWith('AI로 분석')

  const dialog = await screen.findByRole('dialog', { name: '이번 달 무료 AI가 소진됐어요' })
  fireEvent.click(within(dialog).getByRole('button', { name: 'AI 없이 규칙으로 계속하기' }))

  const review = await screen.findByRole('region', { name: '분석 결과 확인' })
  expect(review).toHaveTextContent('직접 입력')
  expect(review).toHaveTextContent('범위와 중요도를 직접 정해 주세요')
  expect(within(review).getByLabelText('추가할 항목 이름')).toBeInTheDocument()
  expect(calls.filter((c) => c.path === '/notes/1/analyze').map((c) => c.body.mode)).toEqual(['AI', 'RULE'])
})

test('AI 형식 오류로 실패하면 안내하고 메모의 기존 상태를 그대로 둔다', async () => {
  stubApi({
    ...base,
    'POST /notes/1/analyze': () =>
      json(502, { code: 'AI_BAD_OUTPUT', message: 'AI 분석 결과를 읽지 못했어요. 이전 분석과 범위 항목은 그대로예요.', options: ['CONTINUE_WITHOUT_AI'] }),
  })
  renderNotes()
  await analyzeWith('AI로 분석')
  const dialog = await screen.findByRole('dialog')
  expect(dialog).toHaveTextContent('이전 분석과 범위 항목은 그대로예요')
  expect(screen.getByText('분석 전')).toBeInTheDocument()
  expect(screen.queryByRole('region', { name: '분석 결과 확인' })).not.toBeInTheDocument()
})

test('분석이 끝난 메모는 상태를 보여 주고 결과를 다시 열 수 있다', async () => {
  stubApi({ ...base, 'GET /subjects/7/notes': [analyzed('AI')] })
  renderNotes()
  expect(await screen.findByText('확인 필요')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: '결과 확인하기' }))
  expect(await screen.findByRole('region', { name: '분석 결과 확인' })).toBeInTheDocument()
})

test('본인 키가 없으면 무료 티어 안내를 보여 주고, 있으면 본인 AI로 분석한다', async () => {
  stubApi(base)
  const { unmount } = renderNotes()
  const notice = await screen.findByRole('list', { name: 'AI 안내' })
  expect(notice).toHaveTextContent('공급자 정책에 따라 처리될 수 있어요')
  expect(notice).toHaveTextContent('전화번호·이메일·주민등록번호 형태는 가린 뒤 보내요.')
  unmount()

  stubApi({ ...base, 'GET /ai/status': { ...AI_STATUS, ownKey: { provider: 'ANTHROPIC', last4: 'a1b2', createdAt: '' } } })
  renderNotes()
  expect(await screen.findByRole('button', { name: '본인 AI로 분석' })).toBeInTheDocument()
  expect(screen.queryByRole('list', { name: 'AI 안내' })).not.toBeInTheDocument()
})

test('메모를 추가한다', async () => {
  stubApi({ ...base, 'POST /subjects/7/notes': (body) => ({ ...NOTE, id: 2, content: body.content }) })
  renderNotes()
  fireEvent.change(await screen.findByLabelText('새 메모'), { target: { value: '4장 출제' } })
  fireEvent.click(screen.getByRole('button', { name: '메모 추가' }))
  expect(await screen.findByText('4장 출제')).toBeInTheDocument()
})

test('범위 항목이 없으면 항목 나누기로 안내하고 분석 버튼을 끈다', async () => {
  stubApi({ ...base, 'GET /subjects': [{ ...SUBJECT, exam: { ...SUBJECT.exam, scopeItems: [] } }] })
  renderNotes()
  expect(await screen.findByRole('link', { name: '범위 항목 나누기 ›' })).toHaveAttribute('href', '/subjects/7/edit')
  await screen.findByText(MEMO)
  expect(screen.getByRole('button', { name: 'AI로 분석' })).toBeDisabled()
})
