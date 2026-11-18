import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'

const json = (status, data) =>
  new Response(data === undefined ? null : JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

const SUBJECT = {
  id: 7,
  name: '자료구조',
  color: 2,
  examFormat: 'WRITTEN',
  difficulty: 3,
  studyAmount: 3,
  exam: {
    date: '2099-12-01',
    time: null,
    scope: '3장, 4장',
    weight: 'NORMAL',
    scopeItems: [
      { id: 31, name: '3장', importance: 'NORMAL', volume: 'NORMAL', source: 'MANUAL' },
      { id: 32, name: '4장', importance: 'NORMAL', volume: 'NORMAL', source: 'MANUAL' },
    ],
  },
}
const AI_STATUS = { ownKey: null, serviceProvider: 'GEMINI', serviceAvailable: false, budgetExhausted: false, usage: [] }
const RULE_RESULT = {
  mode: 'RULE',
  findings: [
    { scopeItemId: 31, name: '3장', currentImportance: 'NORMAL', importance: 'HIGH', evidence: ['3장은 꼭 나온다고 하심.'], note: null },
  ],
  unlinked: ['6장 해시는 시험에 나온다'],
}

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
  'GET /ai/status': AI_STATUS,
  'GET /subjects/7/notes': [{ id: 1, subjectId: 7, content: '3장은 꼭 나온다고 하심.', createdAt: '', updatedAt: '' }],
}

beforeEach(() => localStorage.clear())
afterEach(() => vi.unstubAllGlobals())

const renderNotes = () =>
  render(
    <MemoryRouter initialEntries={['/notes']}>
      <App />
    </MemoryRouter>,
  )

test('규칙 분석: 결과를 확인하고 반영하면 출처 RULE로 범위 항목을 저장한다', async () => {
  stubApi({
    ...base,
    'POST /subjects/7/notes/analyze': RULE_RESULT,
    'PUT /subjects/7/scope-items': (body) => ({ ...SUBJECT, exam: { ...SUBJECT.exam, scopeItems: body.items } }),
  })
  renderNotes()

  expect(await screen.findByText('3장은 꼭 나온다고 하심.')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: 'AI 없이 규칙으로 분석' }))

  const result = await screen.findByRole('region', { name: '분석 결과' })
  expect(within(result).getByRole('checkbox', { name: '3장: 지금 보통 → 제안 높음' })).toBeChecked()
  expect(result).toHaveTextContent('6장 해시는 시험에 나온다') // 항목을 만들지 않고 보여 주기만
  expect(calls).toContainEqual({ method: 'POST', path: '/subjects/7/notes/analyze', body: { mode: 'RULE' } })
  expect(calls.some((c) => c.method === 'PUT')).toBe(false) // 확인 전에는 반영하지 않는다

  fireEvent.click(within(result).getByRole('button', { name: '확인하고 범위 항목에 반영' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true))
  expect(calls.find((c) => c.method === 'PUT').body.items).toEqual([
    { id: 31, name: '3장', importance: 'HIGH', volume: 'NORMAL', source: 'RULE' },
    { id: 32, name: '4장', importance: 'NORMAL', volume: 'NORMAL', source: 'MANUAL' },
  ])
  expect(await within(result).findByRole('status')).toHaveTextContent('범위 항목에 반영했어요')
})

test('서비스 기본 AI가 꺼져 있으면 선택지 팝업을 보여 주고, AI 없이 규칙으로 계속하기를 누르면 규칙 분석이 돈다', async () => {
  stubApi({
    ...base,
    'POST /subjects/7/notes/analyze': (body) =>
      body.mode === 'AI'
        ? json(503, { code: 'AI_UNAVAILABLE', message: '지금은 무료 AI를 쓸 수 없어요.', options: ['CONTINUE_WITHOUT_AI', 'CONNECT_OWN_KEY'] })
        : RULE_RESULT,
  })
  renderNotes()

  await screen.findByText('3장은 꼭 나온다고 하심.') // 메모를 다 불러온 뒤(그 전엔 분석 버튼이 꺼져 있다)
  fireEvent.click(screen.getByRole('button', { name: 'AI로 분석' }))
  const dialog = await screen.findByRole('dialog', { name: '지금은 무료 AI를 쓸 수 없어요' })
  expect(within(dialog).queryByRole('button', { name: '내일 다시 쓰기' })).not.toBeInTheDocument()
  expect(within(dialog).getByRole('button', { name: '본인 AI 연동하기' })).toBeInTheDocument()

  fireEvent.click(within(dialog).getByRole('button', { name: 'AI 없이 규칙으로 계속하기' }))
  expect(await screen.findByRole('region', { name: '분석 결과' })).toHaveTextContent('규칙 분석 결과')
  expect(calls.filter((c) => c.path === '/subjects/7/notes/analyze').map((c) => c.body.mode)).toEqual(['AI', 'RULE'])
})

test('본인 키가 없으면 무료 티어 안내를 보여 주고, 있으면 본인 AI로 분석한다', async () => {
  stubApi(base)
  const { unmount } = renderNotes()
  const notice = await screen.findByRole('list', { name: 'AI 안내' })
  expect(notice).toHaveTextContent('공급자 정책에 따라 처리될 수 있어요')
  expect(notice).toHaveTextContent('전화번호·이메일·주민등록번호 형태는 가린 뒤 보내요.')
  expect(notice).toHaveTextContent('AI 없이 규칙으로 분석하거나 본인 AI 키를 쓰세요')
  unmount()

  stubApi({ ...base, 'GET /ai/status': { ...AI_STATUS, ownKey: { provider: 'ANTHROPIC', last4: 'a1b2', createdAt: '' } } })
  renderNotes()
  expect(await screen.findByRole('button', { name: '본인 AI로 분석' })).toBeInTheDocument()
  expect(screen.queryByRole('list', { name: 'AI 안내' })).not.toBeInTheDocument()
})

test('메모를 추가한다', async () => {
  stubApi({
    ...base,
    'POST /subjects/7/notes': (body) => ({ id: 2, subjectId: 7, content: body.content, createdAt: '', updatedAt: '' }),
  })
  renderNotes()
  fireEvent.change(await screen.findByLabelText('새 메모'), { target: { value: '4장 출제' } })
  fireEvent.click(screen.getByRole('button', { name: '메모 추가' }))
  expect(await screen.findByText('4장 출제')).toBeInTheDocument()
})

test('범위 항목이 없으면 분석 대신 항목 나누기로 안내한다', async () => {
  stubApi({ ...base, 'GET /subjects': [{ ...SUBJECT, exam: { ...SUBJECT.exam, scopeItems: [] } }] })
  renderNotes()
  expect(await screen.findByRole('link', { name: '범위 항목 나누기 ›' })).toHaveAttribute('href', '/subjects/7/edit')
  expect(screen.queryByRole('button', { name: 'AI로 분석' })).not.toBeInTheDocument()
})
