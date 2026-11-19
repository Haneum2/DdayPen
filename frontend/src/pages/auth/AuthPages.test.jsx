import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, expect, test, vi } from 'vitest'
import { LoginPage, SignupPage } from './AuthPages.jsx'
import { validateLoginId, validatePassword } from './rules.js'

const json = (status, data) =>
  new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

afterEach(() => vi.unstubAllGlobals())

function renderAt(path, element) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path={path} element={element} />
        <Route path="/signup/sent" element={<p>메일 보냄 화면</p>} />
        {path !== '/login' && <Route path="/login" element={<LoginPage />} />}
        <Route path="/" element={<p>홈 화면</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

const type = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

test('아이디·비밀번호 규칙은 서버와 같다', () => {
  expect(validateLoginId('student1')).toBeNull()
  expect(validateLoginId('1student')).not.toBeNull()
  expect(validateLoginId('abc')).not.toBeNull()
  expect(validatePassword('secret1234')).toBeNull()
  expect(validatePassword('onlyletters')).toBeNull() // 8자 이상이면 조합 조건 없음
  expect(validatePassword('12345678')).toBeNull()
  expect(validatePassword('seven77')).not.toBeNull() // 7자
  expect(validatePassword('has space1')).not.toBeNull()
  expect(validatePassword('한글비밀번호1234')).not.toBeNull()
})

test('가입: 형식이 틀리면 서버에 보내지 않고 이유를 보여 준다', () => {
  const fetchMock = vi.fn()
  vi.stubGlobal('fetch', fetchMock)
  renderAt('/signup', <SignupPage />)

  type('아이디', '1abc')
  type('비밀번호', 'short')
  type('비밀번호 확인', 'different')
  type('이메일', 'not-an-email')
  fireEvent.click(screen.getByRole('button', { name: '가입하기' }))

  expect(screen.getByLabelText('아이디')).toHaveAttribute('aria-invalid', 'true')
  expect(screen.getByLabelText('비밀번호')).toHaveAttribute('aria-invalid', 'true')
  expect(screen.getByLabelText('비밀번호 확인')).toHaveAccessibleDescription('비밀번호가 서로 달라요.')
  expect(screen.getByLabelText('이메일')).toHaveAccessibleDescription('이메일 형식이 아니에요.')
  expect(fetchMock).not.toHaveBeenCalled()
})

test('가입: 중복 확인 후 제출하면 인증 안내 화면으로 간다', async () => {
  document.cookie = 'XSRF-TOKEN=t'
  const fetchMock = vi.fn().mockImplementation(async (url) =>
    url.startsWith('/api/auth/check-id')
      ? json(200, { available: true })
      : json(201, { loginId: 'student1', email: 's1@example.com' }),
  )
  vi.stubGlobal('fetch', fetchMock)
  renderAt('/signup', <SignupPage />)

  type('아이디', 'student1')
  fireEvent.click(screen.getByRole('button', { name: '중복 확인' }))
  await screen.findByText('사용할 수 있는 아이디예요.')
  type('비밀번호', 'secret1234')
  type('비밀번호 확인', 'secret1234')
  type('이메일', 's1@example.com')
  fireEvent.click(screen.getByRole('button', { name: '가입하기' }))

  await screen.findByText('메일 보냄 화면')
  const [url, init] = fetchMock.mock.calls.at(-1)
  expect(url).toBe('/api/auth/signup')
  expect(JSON.parse(init.body)).toEqual({ loginId: 'student1', password: 'secret1234', email: 's1@example.com' })
})

test('가입: 시연용 인증 생략이 켜져 있으면 메일 안내 대신 로그인 화면으로 간다', async () => {
  document.cookie = 'XSRF-TOKEN=t'
  vi.stubGlobal(
    'fetch',
    vi.fn().mockImplementation(async (url) =>
      url.startsWith('/api/auth/check-id')
        ? json(200, { available: true })
        : json(201, { loginId: 'student1', email: 's1@example.com', emailVerified: true }),
    ),
  )
  renderAt('/signup', <SignupPage />)
  type('아이디', 'student1')
  fireEvent.click(screen.getByRole('button', { name: '중복 확인' }))
  await screen.findByText('사용할 수 있는 아이디예요.')
  type('비밀번호', 'secret1234')
  type('비밀번호 확인', 'secret1234')
  type('이메일', 's1@example.com')
  fireEvent.click(screen.getByRole('button', { name: '가입하기' }))

  expect(await screen.findByRole('status')).toHaveTextContent('가입이 끝났어요. 로그인해 주세요.')
  expect(screen.getByRole('button', { name: '로그인' })).toBeInTheDocument()
  expect(screen.queryByText('메일 보냄 화면')).not.toBeInTheDocument()
})

test('로그인: 미인증 계정이면 안내와 인증 메일 재발송 버튼을 보여 준다', async () => {
  document.cookie = 'XSRF-TOKEN=t'
  vi.stubGlobal(
    'fetch',
    vi.fn().mockResolvedValue(
      json(403, { code: 'EMAIL_NOT_VERIFIED', message: '이메일 인증을 마쳐야 로그인할 수 있어요.', email: 's1@example.com' }),
    ),
  )
  renderAt('/login', <LoginPage />)

  type('아이디', 'student1')
  type('비밀번호', 'secret1234')
  fireEvent.click(screen.getByRole('button', { name: '로그인' }))

  expect(await screen.findByRole('alert')).toHaveTextContent('이메일 인증을 마쳐야 로그인할 수 있어요.')
  await waitFor(() => expect(screen.getByRole('button', { name: '인증 메일 다시 보내기' })).toBeInTheDocument())
})
