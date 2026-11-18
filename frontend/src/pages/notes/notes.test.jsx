import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'
import { AI_APPS, openTarget, PREFILL_MAX } from './aiApps.js'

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
  await analyzeWith('서비스 AI로 분석')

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
  await analyzeWith('서비스 AI로 분석')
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
        ? json(429, { code: 'AI_BUDGET_EXHAUSTED', message: '이번 달 무료 AI 사용량이 모두 소진됐어요.', options: ['RETRY_TOMORROW', 'CONTINUE_WITHOUT_AI', 'ASK_MY_AI'] })
        : analyzed('RULE', ruleAnalysis),
  })
  renderNotes()
  await analyzeWith('서비스 AI로 분석')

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
  await analyzeWith('서비스 AI로 분석')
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
  expect(await screen.findByRole('button', { name: '본인 키 AI로 분석' })).toBeInTheDocument()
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
  for (const name of ['서비스 AI로 분석', '내 AI에 물어보기', '규칙으로 분석']) expect(screen.getByRole('button', { name })).toBeDisabled()
})


// ---- 내 AI에 물어보기 ----
const ISSUED = { requestId: 'DP-ABC123', prompt: '너는 대학생의 시험 대비 메모를 정리하는 도우미다.\n"requestId":"DP-ABC123"', expiresAt: '2099-01-01T00:00:00Z' }
const MY_AI_ANALYSIS = {
  items: [
    { scopeItemId: 31, newName: null, importance: 'HIGH', examFormat: 'ESSAY', evidence: ['3장은 서술형으로 꼭 나온다고 하심.'], note: null, needsEvidenceCheck: false },
    { scopeItemId: 32, newName: null, importance: 'UNSURE', examFormat: null, evidence: ['4장 강조하셨다'], note: null, needsEvidenceCheck: true },
    { scopeItemId: null, newName: '7장', importance: 'HIGH', examFormat: null, evidence: ['7장 나옴'], note: null, needsEvidenceCheck: true },
  ],
  cautions: [],
  questions: [],
}

function stubClipboard(writeText) {
  Object.defineProperty(navigator, 'clipboard', { value: writeText ? { writeText } : undefined, configurable: true })
}

async function openAskMyAi(routes = {}) {
  stubApi({ ...base, 'POST /notes/1/exchange': ISSUED, ...routes })
  renderNotes()
  await analyzeWith('내 AI에 물어보기')
  const panel = await screen.findByRole('region', { name: '내 AI에 물어보기' })
  await within(panel).findByLabelText('보낼 프롬프트')
  return panel
}

test('분석 방법 선택지: 서비스 AI(한도가 남았을 때만) / 내 AI에 물어보기 / 규칙으로 분석', async () => {
  stubApi(base)
  const { unmount } = renderNotes()
  await screen.findByText(MEMO)
  const group = screen.getByRole('group', { name: '분석 방법' })
  expect(within(group).getAllByRole('button').map((b) => b.textContent)).toEqual(['서비스 AI로 분석', '내 AI에 물어보기', '규칙으로 분석'])
  unmount()

  const used = { ...AI_STATUS, usage: [{ feature: 'MEMO_ANALYSIS', used: 20, limit: 20 }] }
  stubApi({ ...base, 'GET /ai/status': used })
  renderNotes()
  await screen.findByText(MEMO)
  await waitFor(() => expect(screen.queryByRole('button', { name: '서비스 AI로 분석' })).not.toBeInTheDocument())
  expect(screen.getByRole('button', { name: '내 AI에 물어보기' })).toBeEnabled()
})

test('내 AI에 물어보기: 개인정보 안내 후 3단계를 보여 주고, 복사 버튼은 성공을 표시한다', async () => {
  const writeText = vi.fn(async () => {})
  stubClipboard(writeText)
  const panel = await openAskMyAi()
  expect(within(panel).getByRole('list', { name: '개인정보 안내' })).toHaveTextContent(
    '이 내용은 내가 고른 AI 서비스로 직접 전달됩니다. 민감한 개인정보는 지우세요.',
  )
  expect(panel).toHaveTextContent('1. 프롬프트 복사')
  expect(panel).toHaveTextContent('2. AI 앱에 붙여 넣고 답 전체 복사')
  expect(panel).toHaveTextContent('3. 여기에 붙여 넣기')
  expect(within(panel).getByLabelText('보낼 프롬프트')).toHaveValue(ISSUED.prompt)

  fireEvent.click(within(panel).getByRole('button', { name: '프롬프트 복사' }))
  expect(await within(panel).findByRole('button', { name: '복사했어요 ✓' })).toBeInTheDocument()
  expect(writeText).toHaveBeenCalledWith(ISSUED.prompt)
  expect(calls.some((c) => c.path === '/notes/1/analyze')).toBe(false) // 서비스 AI를 부르지 않는다
})

test('클립보드를 못 쓰면 글상자를 선택해 두고 길게 눌러 복사하라고 안내한다', async () => {
  stubClipboard(vi.fn(async () => Promise.reject(new Error('denied'))))
  const panel = await openAskMyAi()
  fireEvent.click(within(panel).getByRole('button', { name: '프롬프트 복사' }))
  expect(await within(panel).findByRole('alert')).toHaveTextContent('길게 눌러 전체 선택한 뒤 복사해 주세요')
  expect(document.activeElement).toBe(within(panel).getByLabelText('보낼 프롬프트'))
})

test('AI 앱 열기: Claude는 주소로 채워 열고, ChatGPT·Gemini는 복사한 뒤 첫 화면을 연다', async () => {
  const writeText = vi.fn(async () => {})
  stubClipboard(writeText)
  const open = vi.fn()
  vi.stubGlobal('open', open)
  const panel = await openAskMyAi()

  fireEvent.click(within(panel).getByRole('button', { name: 'Claude 열기' }))
  expect(open).toHaveBeenLastCalledWith(`https://claude.ai/new?q=${encodeURIComponent(ISSUED.prompt)}`, '_blank', 'noopener')
  expect(within(panel).getByRole('status')).toHaveTextContent('Claude에 프롬프트를 채워 열었어요')
  expect(writeText).not.toHaveBeenCalled()

  fireEvent.click(within(panel).getByRole('button', { name: 'ChatGPT 열기' }))
  expect(open).toHaveBeenLastCalledWith('https://chatgpt.com/', '_blank', 'noopener')
  expect(await within(panel).findByText(/프롬프트를 복사했어요. ChatGPT 입력칸에/)).toBeInTheDocument()
  fireEvent.click(within(panel).getByRole('button', { name: 'Gemini 열기' }))
  expect(open).toHaveBeenLastCalledWith('https://gemini.google.com/app', '_blank', 'noopener')
  await waitFor(() => expect(writeText).toHaveBeenCalledTimes(2))
})

test('프롬프트가 너무 길면 Claude도 복사 방식으로 연다', async () => {
  const claude = AI_APPS.find((a) => a.id === 'claude')
  expect(openTarget(claude, 'a'.repeat(PREFILL_MAX + 1))).toEqual({ url: 'https://claude.ai/new', prefilled: false })
  expect(openTarget(claude, '짧은 글').prefilled).toBe(true)
})

test('붙여 넣은 답을 가져오면 확인 화면으로 이어지고, 근거를 못 찾은 항목은 "근거 확인 필요"로 보여 준다', async () => {
  stubClipboard(undefined)
  const panel = await openAskMyAi({ 'POST /notes/1/exchange/import': analyzed('MY_AI', MY_AI_ANALYSIS) })
  const pasted = '```json\n{"requestId":"DP-ABC123"}\n```'
  fireEvent.change(within(panel).getByLabelText('AI 답 붙여 넣기'), { target: { value: pasted } })
  fireEvent.click(within(panel).getByRole('button', { name: '가져오기' }))

  const review = await screen.findByRole('region', { name: '분석 결과 확인' })
  expect(review).toHaveTextContent('내 AI 답 · 확인하고 반영해 주세요')
  expect(within(review).getAllByText(/근거 확인 필요/)).toHaveLength(2)
  expect(within(review).getByRole('checkbox', { name: '7장 추가' })).not.toBeChecked() // 근거를 못 찾은 새 항목은 기본으로 빼 둔다
  expect(screen.queryByRole('region', { name: '내 AI에 물어보기' })).not.toBeInTheDocument()
  expect(calls.find((c) => c.path === '/notes/1/exchange/import').body).toEqual({ text: pasted })
  expect(calls.some((c) => c.path.endsWith('/confirm'))).toBe(false) // 확인 전에는 반영하지 않는다
})

test('가져오기 오류: 어디가 왜 틀렸는지와 팁을 글자로만 보여 준다', async () => {
  stubClipboard(undefined)
  let reply = json(422, { code: 'PASTE_NO_JSON', message: '붙여 넣은 글에서 JSON을 찾지 못했어요.', problems: [] })
  const panel = await openAskMyAi({ 'POST /notes/1/exchange/import': () => reply })
  const paste = (text) => {
    fireEvent.change(within(panel).getByLabelText('AI 답 붙여 넣기'), { target: { value: text } })
    fireEvent.click(within(panel).getByRole('button', { name: '가져오기' }))
  }

  paste('죄송해요, 분석할 수 없어요.')
  const alert = await within(panel).findByRole('alert')
  expect(alert).toHaveTextContent('JSON을 찾지 못했어요')
  expect(alert).toHaveTextContent('코드 블록 전체를 복사해 주세요')

  reply = json(422, {
    code: 'PASTE_INVALID',
    message: '결과에서 고칠 곳이 있어요.',
    problems: [{ path: 'items[1].importance', message: '허용되지 않는 값 "<b>VERY_HIGH</b>" (HIGH, NORMAL, UNSURE 중 하나)' }],
  })
  paste('{"items":[]}')
  const list = await within(panel).findByRole('list', { name: '고칠 곳' })
  expect(list).toHaveTextContent('items[1].importance 허용되지 않는 값 "<b>VERY_HIGH</b>"')
  expect(list.querySelector('b')).toBeNull() // 이스케이프: 태그로 해석하지 않는다
  expect(within(panel).getByRole('alert')).toHaveTextContent('JSON 코드 블록 하나로 다시 답해 줘')
})

test('요청 ID가 만료되면 프롬프트를 새로 만들 수 있다', async () => {
  stubClipboard(undefined)
  const panel = await openAskMyAi({
    'POST /notes/1/exchange/import': () => json(410, { code: 'EXCHANGE_EXPIRED', message: '프롬프트의 유효 시간(60분)이 지났어요.', problems: [] }),
  })
  fireEvent.change(within(panel).getByLabelText('AI 답 붙여 넣기'), { target: { value: '{}' } })
  fireEvent.click(within(panel).getByRole('button', { name: '가져오기' }))
  fireEvent.click(await within(panel).findByRole('button', { name: '프롬프트 새로 만들기' }))
  await waitFor(() => expect(calls.filter((c) => c.path === '/notes/1/exchange')).toHaveLength(2))
})

test('한도 팝업의 기본 선택 "내 AI에 물어보기"로 수동 분석을 연다', async () => {
  stubApi({
    ...base,
    'POST /notes/1/analyze': () =>
      json(429, { code: 'AI_DAILY_LIMIT', message: '오늘 쓸 수 있는 무료 AI 횟수를 다 썼어요.', options: ['RETRY_TOMORROW', 'ASK_MY_AI', 'CONTINUE_WITHOUT_AI'] }),
    'POST /notes/1/exchange': ISSUED,
  })
  renderNotes()
  await analyzeWith('서비스 AI로 분석')
  const dialog = await screen.findByRole('dialog', { name: '오늘 무료 AI를 다 썼어요' })
  fireEvent.click(within(dialog).getByRole('button', { name: '내 AI에 물어보기' }))
  expect(await screen.findByRole('region', { name: '내 AI에 물어보기' })).toBeInTheDocument()
})
