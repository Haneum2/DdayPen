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

test('설정은 계정·테마·학습자 설정·도움말 박스로 나뉜다', async () => {
  loggedIn()
  renderAt('/settings')

  for (const name of ['계정', '테마', '학습자 설정', '도움말']) {
    expect(await screen.findByRole('region', { name })).toBeInTheDocument()
  }
  const account = screen.getByRole('region', { name: '계정' })
  expect(await within(account).findByText('s1@example.com')).toBeInTheDocument()
  expect(within(account).getByRole('button', { name: '로그아웃' })).toBeInTheDocument()
  expect(within(account).getByRole('button', { name: '계정 삭제' })).toBeInTheDocument()
  const help = screen.getByRole('region', { name: '도움말' })
  expect(within(help).getByRole('link', { name: /사용 가이드/ })).toHaveAttribute('href', '/help/guide')
  expect(within(help).getByRole('link', { name: /개인정보 처리방침/ })).toHaveAttribute('href', '/help/privacy')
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
