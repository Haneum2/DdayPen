import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'
import { TextInput } from '../../components/ui.jsx'

const json = (status, data) =>
  new Response(status === 204 ? null : JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })

const PROFILE = {
  learnerType: 'UNIVERSITY',
  studyMinutes: { mon: 180, tue: 180, wed: 180, thu: 180, fri: 180, sat: 300, sun: null },
}

const AI_STATUS = {
  ownKey: null,
  serviceAvailable: true,
  budgetExhausted: false,
  usage: [
    { feature: 'MEMO_ANALYSIS', used: 1, limit: 20 },
    { feature: 'TASK_PHRASING', used: 0, limit: 10 },
  ],
}
const CONNECTED = { ...AI_STATUS, ownKey: { provider: 'ANTHROPIC', last4: 'a1b2', createdAt: '2026-11-19T01:00:00Z' } }

/** "GET /auth/me" 형태 키로 응답을 정한다. 호출 기록은 fetch.mock.calls로 본다. */
function stubApi(routes) {
  document.cookie = 'XSRF-TOKEN=t'
  const fetchMock = vi.fn(async (url, init = {}) => {
    const key = `${init.method ?? 'GET'} ${url.replace('/api', '')}`
    const hit = routes[key]
    return hit ? json(hit[0], hit[1]) : json(401, {})
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const loggedIn = (extra = {}) =>
  stubApi({
    'GET /auth/me': [200, { id: 1, loginId: 'student1', nickname: '공부왕' }],
    'GET /account': [200, { loginId: 'student1', email: 's1@example.com', nickname: '공부왕' }],
    'GET /profile': [200, PROFILE],
    'GET /ai/status': [200, AI_STATUS],
    ...extra,
  })

function renderAt(path) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
  delete document.documentElement.dataset.theme
})

test('비밀번호 칸: 처음엔 가려져 있고 오른쪽 끝 버튼으로 보이기/가리기', () => {
  render(<TextInput label="비밀번호" type="password" defaultValue="secret12" />)
  const input = screen.getByLabelText('비밀번호')
  const toggle = screen.getByRole('button', { name: '비밀번호 보기' })

  expect(input).toHaveAttribute('type', 'password')
  expect(toggle).toHaveAttribute('aria-pressed', 'false')

  fireEvent.click(toggle)
  expect(input).toHaveAttribute('type', 'text')
  expect(toggle).toHaveAttribute('aria-pressed', 'true')

  fireEvent.click(toggle)
  expect(input).toHaveAttribute('type', 'password')
})

test('설정은 닉네임 박스로 시작해 계정·도움말 박스로 끝난다', async () => {
  loggedIn()
  renderAt('/settings')

  await screen.findByRole('region', { name: '닉네임' })
  expect([...document.querySelectorAll('.settings-box__title')].map((h) => h.textContent)).toEqual([
    '닉네임',
    '테마',
    '학습자 설정',
    'AI 연동',
    '계정',
    '도움말',
  ])
  const nickname = screen.getByRole('region', { name: '닉네임' })
  expect(within(nickname).getByLabelText('닉네임')).toHaveValue('공부왕')
  const account = screen.getByRole('region', { name: '계정' })
  expect(await within(account).findByText('s1@example.com')).toBeInTheDocument()
  expect(within(account).queryByLabelText('닉네임')).toBeNull()
  expect(within(account).getByRole('button', { name: '로그아웃' })).toBeInTheDocument()
  expect(within(account).getByRole('button', { name: '계정 삭제' })).toBeInTheDocument()
  const help = screen.getByRole('region', { name: '도움말' })
  expect(within(help).getByRole('link', { name: /사용 가이드/ })).toHaveAttribute('href', '/help/guide')
  expect(within(help).getByRole('link', { name: /개인정보 처리방침/ })).toHaveAttribute('href', '/help/privacy')
})

test('닉네임: 빈칸은 막고, 저장하면 서버가 다듬은 이름을 보여 준다', async () => {
  const fetchMock = loggedIn({
    'PUT /account/nickname': [200, { loginId: 'student1', email: 's1@example.com', nickname: '새이름' }],
  })
  renderAt('/settings')
  const box = await screen.findByRole('region', { name: '닉네임' })
  const input = within(box).getByLabelText('닉네임')
  const puts = () => fetchMock.mock.calls.filter(([, init]) => init?.method === 'PUT')

  fireEvent.change(input, { target: { value: ' ' } })
  fireEvent.click(within(box).getByRole('button', { name: '저장' }))
  expect(within(box).getByRole('alert')).toHaveTextContent('닉네임을 입력해 주세요.')
  expect(puts()).toHaveLength(0)

  fireEvent.change(input, { target: { value: ' 새이름 ' } })
  fireEvent.click(within(box).getByRole('button', { name: '저장' }))
  expect(await within(box).findByText('닉네임을 바꿨어요.')).toBeInTheDocument()
  expect(input).toHaveValue('새이름')
  expect(JSON.parse(puts()[0][1].body)).toEqual({ nickname: ' 새이름 ' })
})

test('학습자 유형은 팝업에서 고르고, 확인하면 공부 시간은 그대로 둔 채 저장된다', async () => {
  const fetchMock = loggedIn({ 'PUT /profile': [200, { ...PROFILE, learnerType: 'SECONDARY' }] })
  renderAt('/settings')

  fireEvent.click(await screen.findByRole('button', { name: '바꾸기' }))
  const dialog = screen.getByRole('dialog', { name: '학습자 유형' })
  expect(dialog).toHaveAttribute('open')

  fireEvent.click(within(dialog).getByLabelText('중·고등학생'))
  fireEvent.click(within(dialog).getByRole('button', { name: '확인' }))

  await screen.findByText('학습자 유형을 중·고등학생(으)로 바꿨어요.')
  const put = fetchMock.mock.calls.find(([url, init]) => url === '/api/profile' && init?.method === 'PUT')
  expect(JSON.parse(put[1].body)).toEqual({ learnerType: 'SECONDARY', studyMinutes: PROFILE.studyMinutes })
  expect(dialog).not.toHaveAttribute('open')
})

test('테마: 다크를 고르면 바로 적용되고 저장되며, 기기 설정 따름은 표시를 지운다', async () => {
  loggedIn()
  renderAt('/settings')

  fireEvent.click(await screen.findByLabelText('다크'))
  expect(document.documentElement.dataset.theme).toBe('dark')
  expect(localStorage.getItem('ddaypen.theme')).toBe('dark')

  fireEvent.click(screen.getByLabelText('기기 설정 따름'))
  expect(document.documentElement.dataset.theme).toBeUndefined()
})

test('계정 삭제: 팝업에서 비밀번호를 넣어야 하고, 삭제하면 로그인 화면으로', async () => {
  const fetchMock = loggedIn({ 'DELETE /account': [204] })
  renderAt('/settings')

  fireEvent.click(await screen.findByRole('button', { name: '계정 삭제' }))
  const dialog = screen.getByRole('dialog', { name: '계정을 삭제할까요?' })
  fireEvent.click(within(dialog).getByRole('button', { name: '삭제' }))
  expect(within(dialog).getByLabelText('비밀번호')).toHaveAccessibleDescription('비밀번호를 입력해 주세요.')

  fireEvent.change(within(dialog).getByLabelText('비밀번호'), { target: { value: 'secret123' } })
  fireEvent.click(within(dialog).getByRole('button', { name: '삭제' }))

  expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  const del = fetchMock.mock.calls.find(([, init]) => init?.method === 'DELETE')
  expect(JSON.parse(del[1].body)).toEqual({ password: 'secret123' })
})

test('홈 인사말은 닉네임을 형광펜으로 강조해 또렷하게 보여 준다', async () => {
  loggedIn({ 'GET /subjects': [200, []] })
  renderAt('/')
  const hello = await screen.findByText(/오늘도 한 칸 채워 볼까요/)
  await waitFor(() => expect(within(hello).getByText('공부왕').tagName).toBe('MARK'))
})

test('AI 연동: 요금 안내를 보여 주고, 키를 확인해 연동하면 끝 4자리만 보인다', async () => {
  const fetchMock = loggedIn({ 'PUT /ai/key': [200, CONNECTED] })
  renderAt('/settings')

  const input = await screen.findByLabelText('Claude API 키') // 상태를 다 불러온 뒤
  const box = screen.getByRole('region', { name: 'AI 연동' })
  expect(box).toHaveTextContent('API 키가 필요하며 구독 요금과 별도일 수 있어요.')
  expect(box).toHaveTextContent('본인 API 요금은 본인 계정에 부과돼요.')
  expect(box).toHaveTextContent('메모 분석 1/20회')
  expect(box).toHaveTextContent('공급자 정책에 따라 처리될 수 있어요') // 서비스 기본 AI(무료 티어) 안내
  expect(box).toHaveTextContent('규칙으로 분석하거나 "내 AI에 물어보기"를 쓰세요')
  expect(box).toHaveTextContent('API 키가 필요 없고 무료 AI 한도를 쓰지 않아요')
  // API 키 등록은 접어 둔 "고급" 영역에 있다
  const advanced = input.closest('details')
  expect(advanced).not.toHaveAttribute('open')
  expect(within(advanced).getByText('고급: 본인 API 키 연결')).toBeInTheDocument()

  expect(input).toHaveAttribute('type', 'password')
  fireEvent.change(input, { target: { value: 'sk-ant-api03-secret-000000000000-a1b2' } })
  fireEvent.click(within(box).getByRole('button', { name: '확인하고 연동하기' }))

  expect(await within(box).findByText('••••a1b2')).toBeInTheDocument()
  expect(box).not.toHaveTextContent('sk-ant-api03-secret')
  const put = fetchMock.mock.calls.find(([url, init]) => url === '/api/ai/key' && init?.method === 'PUT')
  expect(JSON.parse(put[1].body)).toEqual({ provider: 'ANTHROPIC', apiKey: 'sk-ant-api03-secret-000000000000-a1b2' })
})

test('AI 연동: 공급자를 GPT로 고르면 안내와 입력 칸이 바뀌고 공급자와 함께 보낸다', async () => {
  const gpt = { ...AI_STATUS, ownKey: { provider: 'OPENAI', last4: 'q1w2', createdAt: '2026-11-19T01:00:00Z' } }
  const fetchMock = loggedIn({ 'PUT /ai/key': [200, gpt] })
  renderAt('/settings')
  await screen.findByLabelText('Claude API 키')
  const box = screen.getByRole('region', { name: 'AI 연동' })
  expect(within(box).getByRole('group', { name: 'AI 공급자' })).toBeInTheDocument()

  fireEvent.click(within(box).getByLabelText('GPT'))
  const input = within(box).getByLabelText('GPT API 키')
  expect(box).toHaveTextContent('OpenAI 정책을 따라요')
  expect(box).toHaveTextContent('platform.openai.com')
  fireEvent.change(input, { target: { value: 'sk-proj-secret-0000000000000-q1w2' } })
  fireEvent.click(within(box).getByRole('button', { name: '확인하고 연동하기' }))

  expect(await within(box).findByText(/연동됨 · GPT 키/)).toBeInTheDocument()
  const put = fetchMock.mock.calls.find(([url, init]) => url === '/api/ai/key' && init?.method === 'PUT')
  expect(JSON.parse(put[1].body)).toEqual({ provider: 'OPENAI', apiKey: 'sk-proj-secret-0000000000000-q1w2' })
})

test('AI 연동: 서비스 기본 AI가 학교 게이트웨이면 게이트웨이 안내를 보여 준다', async () => {
  loggedIn({ 'GET /ai/status': [200, { ...AI_STATUS, serviceProvider: 'GATEWAY' }] })
  renderAt('/settings')
  const box = await screen.findByRole('region', { name: 'AI 연동' })
  expect(await within(box).findByText(/학교 API Gateway, 시연용/)).toBeInTheDocument()
  expect(box).not.toHaveTextContent('Gemini 무료 티어')
})

test('AI 연동: 확인에 실패하면 서버가 알려 준 이유를 보여 준다', async () => {
  loggedIn({ 'PUT /ai/key': [400, { code: 'AI_KEY_INVALID', message: 'API 키가 올바르지 않아요. 키를 다시 확인해 주세요.' }] })
  renderAt('/settings')
  fireEvent.change(await screen.findByLabelText('Claude API 키'), { target: { value: 'sk-ant-wrong-key-0000000000000' } })
  const box = screen.getByRole('region', { name: 'AI 연동' })
  fireEvent.click(within(box).getByRole('button', { name: '확인하고 연동하기' }))
  expect(await within(box).findByRole('alert')).toHaveTextContent('API 키가 올바르지 않아요.')
})

test('AI 연동: 해제는 팝업에서 확인한 뒤 키를 지운다', async () => {
  const fetchMock = loggedIn({ 'GET /ai/status': [200, CONNECTED], 'DELETE /ai/key': [200, AI_STATUS] })
  renderAt('/settings')
  const box = await screen.findByRole('region', { name: 'AI 연동' })
  fireEvent.click(await within(box).findByRole('button', { name: '연동 해제' }))
  fireEvent.click(screen.getByRole('button', { name: '해제하고 키 지우기' }))

  expect(await within(box).findByLabelText('Claude API 키')).toBeInTheDocument()
  expect(fetchMock.mock.calls.some(([url, init]) => url === '/api/ai/key' && init?.method === 'DELETE')).toBe(true)
})
