// 가입 · 이메일 인증 안내 · 인증 · 로그인 · 비밀번호 재설정 화면
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { api } from '../../api/client.js'
import { Button, Mark, TextInput } from '../../components/ui.jsx'
import { useSession } from '../../layout/session.js'
import { LOGIN_ID_RULE, PASSWORD_RULE, validateEmail, validateLoginId, validatePassword } from './rules.js'
import './auth.css'

const errorMessage = (e) => e.data?.message ?? '잠시 후 다시 시도해 주세요.'

function AuthLayout({ title, children }) {
  return (
    <main className="dp-page auth">
      <p className="auth__brand">
        <Link to="/">디데이펜</Link>
      </p>
      <h1 className="dp-title">{title}</h1>
      {children}
    </main>
  )
}

function Notice({ tone = 'info', children }) {
  return (
    <p className={`auth__notice auth__notice--${tone}`} role={tone === 'error' ? 'alert' : 'status'}>
      {children}
    </p>
  )
}

/** 60초 쿨다운이 있는 재발송 버튼 (서버도 60초 안에는 다시 보내지 않는다) */
function ResendButton({ email }) {
  const [left, setLeft] = useState(0)
  const [message, setMessage] = useState(null)
  useEffect(() => {
    if (left <= 0) return
    const id = setTimeout(() => setLeft(left - 1), 1000)
    return () => clearTimeout(id)
  }, [left])

  async function resend() {
    try {
      await api('/auth/resend-verification', { method: 'POST', body: { email } })
      setMessage('인증 메일을 다시 보냈어요.')
      setLeft(60)
    } catch (e) {
      setMessage(errorMessage(e))
    }
  }
  return (
    <>
      <Button variant="secondary" onClick={resend} disabled={left > 0}>
        {left > 0 ? `${left}초 뒤 다시 보내기` : '인증 메일 다시 보내기'}
      </Button>
      {message && <Notice>{message}</Notice>}
    </>
  )
}

export function SignupPage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({ loginId: '', password: '', passwordConfirm: '', email: '' })
  const [errors, setErrors] = useState({})
  const [idCheck, setIdCheck] = useState(null) // { loginId, available, reason }
  const [submitError, setSubmitError] = useState(null)
  const [busy, setBusy] = useState(false)

  const set = (key) => (e) => {
    setForm({ ...form, [key]: e.target.value })
    setErrors({ ...errors, [key]: undefined })
    if (key === 'loginId') setIdCheck(null)
  }

  async function checkId() {
    const error = validateLoginId(form.loginId)
    if (error) return setErrors({ ...errors, loginId: error })
    try {
      const result = await api(`/auth/check-id?loginId=${encodeURIComponent(form.loginId)}`)
      setIdCheck({ loginId: form.loginId, ...result })
    } catch (e) {
      setErrors({ ...errors, loginId: errorMessage(e) })
    }
  }

  async function submit(e) {
    e.preventDefault()
    const next = {
      loginId: validateLoginId(form.loginId),
      password: validatePassword(form.password),
      passwordConfirm: form.password === form.passwordConfirm ? null : '비밀번호가 서로 달라요.',
      email: validateEmail(form.email),
    }
    if (!next.loginId && idCheck?.loginId !== form.loginId) next.loginId = '아이디 중복 확인을 해 주세요.'
    else if (!next.loginId && !idCheck.available) next.loginId = idCheck.reason
    setErrors(next)
    if (Object.values(next).some(Boolean)) return

    setBusy(true)
    setSubmitError(null)
    try {
      const { email, emailVerified } = await api('/auth/signup', {
        method: 'POST',
        body: { loginId: form.loginId, password: form.password, email: form.email },
      })
      // 시연 기간 인증 생략이 켜져 있으면(서버 설정) 메일 없이 바로 로그인 화면으로
      if (emailVerified) navigate('/login', { state: { notice: '가입이 끝났어요. 로그인해 주세요.' } })
      else navigate('/signup/sent', { state: { email } })
    } catch (err) {
      if (err.data?.field) setErrors({ [err.data.field]: err.data.message })
      else setSubmitError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  const idHint = idCheck?.loginId === form.loginId && idCheck.available ? '사용할 수 있는 아이디예요.' : LOGIN_ID_RULE

  return (
    <AuthLayout title="가입하기">
      <form onSubmit={submit} noValidate>
        <div className="auth__row">
          <TextInput
            label="아이디"
            autoComplete="username"
            autoCapitalize="none"
            value={form.loginId}
            onChange={set('loginId')}
            hint={idHint}
            error={errors.loginId}
          />
          <Button variant="secondary" onClick={checkId}>
            중복 확인
          </Button>
        </div>
        <TextInput
          label="비밀번호"
          type="password"
          autoComplete="new-password"
          value={form.password}
          onChange={set('password')}
          hint={PASSWORD_RULE}
          error={errors.password}
        />
        <TextInput
          label="비밀번호 확인"
          type="password"
          autoComplete="new-password"
          value={form.passwordConfirm}
          onChange={set('passwordConfirm')}
          error={errors.passwordConfirm}
        />
        <TextInput
          label="이메일"
          type="email"
          autoComplete="email"
          value={form.email}
          onChange={set('email')}
          hint="인증 메일을 보내요. 비밀번호를 잊었을 때도 써요."
          error={errors.email}
        />
        {submitError && <Notice tone="error">{submitError}</Notice>}
        <Button type="submit" className="auth__submit" disabled={busy}>
          가입하기
        </Button>
      </form>
      <p className="auth__links">
        이미 계정이 있나요? <Link to="/login">로그인</Link>
      </p>
      <p className="auth__links">
        <Link to="/help/privacy">개인정보 처리방침</Link>
      </p>
    </AuthLayout>
  )
}

export function SignupSentPage() {
  const email = useLocation().state?.email
  return (
    <AuthLayout title="메일함을 확인해 주세요">
      <p>
        {email ? (
          <>
            <Mark>{email}</Mark>로 인증 메일을 보냈어요.
          </>
        ) : (
          '가입한 이메일로 인증 메일을 보냈어요.'
        )}{' '}
        메일의 링크를 누르면 가입이 끝나요. 링크는 24시간 동안 쓸 수 있어요.
      </p>
      {email && <ResendButton email={email} />}
      <p className="auth__links">
        <Link to="/login">로그인 화면으로</Link>
      </p>
    </AuthLayout>
  )
}

export function VerifyEmailPage() {
  const token = useSearchParams()[0].get('token')
  const [state, setState] = useState({ status: 'pending' })
  const sent = useRef(false) // StrictMode에서 두 번 보내면 토큰이 이미 사용돼 실패하므로 한 번만

  useEffect(() => {
    if (sent.current) return
    sent.current = true
    api('/auth/verify-email', { method: 'POST', body: { token: token ?? '' } })
      .then(() => setState({ status: 'done' }))
      .catch((e) => setState({ status: 'error', message: errorMessage(e) }))
  }, [token])

  return (
    <AuthLayout title="이메일 인증">
      {state.status === 'pending' && <Notice>인증하는 중이에요…</Notice>}
      {state.status === 'done' && (
        <>
          <Notice>인증이 끝났어요. 이제 로그인할 수 있어요.</Notice>
          <Link to="/login" className="dp-btn dp-btn--primary">
            로그인하기
          </Link>
        </>
      )}
      {state.status === 'error' && (
        <>
          <Notice tone="error">{state.message}</Notice>
          <p className="auth__links">
            로그인하면 인증 메일을 다시 받을 수 있어요. <Link to="/login">로그인</Link>
          </p>
        </>
      )}
    </AuthLayout>
  )
}

export function LoginPage() {
  const navigate = useNavigate()
  const notice = useLocation().state?.notice
  const { refresh } = useSession()
  const [form, setForm] = useState({ loginId: '', password: '' })
  const [error, setError] = useState(null) // { message, unverifiedEmail? }
  const [busy, setBusy] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function submit(e) {
    e.preventDefault()
    if (!form.loginId || !form.password) return setError({ message: '아이디와 비밀번호를 입력해 주세요.' })
    setBusy(true)
    setError(null)
    try {
      await api('/auth/login', { method: 'POST', body: form })
      await refresh() // 앱 전체의 로그인 상태를 갱신한 뒤 홈으로
      navigate('/')
    } catch (err) {
      setError({
        message: errorMessage(err),
        unverifiedEmail: err.data?.code === 'EMAIL_NOT_VERIFIED' ? err.data.email : null,
      })
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthLayout title="로그인">
      {notice && !error && <Notice>{notice}</Notice>}
      <form onSubmit={submit} noValidate>
        <TextInput label="아이디" autoComplete="username" autoCapitalize="none" value={form.loginId} onChange={set('loginId')} />
        <TextInput
          label="비밀번호"
          type="password"
          autoComplete="current-password"
          value={form.password}
          onChange={set('password')}
        />
        {error && <Notice tone="error">{error.message}</Notice>}
        {error?.unverifiedEmail && <ResendButton email={error.unverifiedEmail} />}
        <Button type="submit" className="auth__submit" disabled={busy}>
          로그인
        </Button>
      </form>
      <p className="auth__links">
        <Link to="/signup">가입하기</Link> · <Link to="/password-reset">비밀번호를 잊었어요</Link>
      </p>
    </AuthLayout>
  )
}

export function PasswordResetRequestPage() {
  const [email, setEmail] = useState('')
  const [error, setError] = useState(null)
  const [sent, setSent] = useState(false)

  async function submit(e) {
    e.preventDefault()
    const invalid = validateEmail(email)
    if (invalid) return setError(invalid)
    try {
      await api('/auth/password-reset/request', { method: 'POST', body: { email } })
      setSent(true)
    } catch (err) {
      setError(errorMessage(err))
    }
  }

  return (
    <AuthLayout title="비밀번호 재설정">
      {sent ? (
        // 가입 여부를 드러내지 않도록 항상 같은 안내를 보여 준다
        <Notice>가입된 이메일이라면 재설정 링크를 보냈어요. 링크는 30분 동안 쓸 수 있어요.</Notice>
      ) : (
        <form onSubmit={submit} noValidate>
          <TextInput
            label="가입한 이메일"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(e) => {
              setEmail(e.target.value)
              setError(null)
            }}
            error={error}
          />
          <Button type="submit" className="auth__submit">
            재설정 링크 받기
          </Button>
        </form>
      )}
      <p className="auth__links">
        <Link to="/login">로그인 화면으로</Link>
      </p>
    </AuthLayout>
  )
}

export function PasswordResetConfirmPage() {
  const token = useSearchParams()[0].get('token') ?? ''
  const [form, setForm] = useState({ password: '', passwordConfirm: '' })
  const [errors, setErrors] = useState({})
  const [result, setResult] = useState(null) // { ok, message }

  async function submit(e) {
    e.preventDefault()
    const next = {
      password: validatePassword(form.password),
      passwordConfirm: form.password === form.passwordConfirm ? null : '비밀번호가 서로 달라요.',
    }
    setErrors(next)
    if (Object.values(next).some(Boolean)) return
    try {
      await api('/auth/password-reset/confirm', { method: 'POST', body: { token, newPassword: form.password } })
      setResult({ ok: true })
    } catch (err) {
      setResult({ ok: false, message: errorMessage(err) })
    }
  }

  if (result?.ok) {
    return (
      <AuthLayout title="비밀번호 재설정">
        <Notice>새 비밀번호로 바꿨어요.</Notice>
        <Link to="/login" className="dp-btn dp-btn--primary">
          로그인하기
        </Link>
      </AuthLayout>
    )
  }
  return (
    <AuthLayout title="새 비밀번호">
      <form onSubmit={submit} noValidate>
        <TextInput
          label="새 비밀번호"
          type="password"
          autoComplete="new-password"
          value={form.password}
          onChange={(e) => setForm({ ...form, password: e.target.value })}
          hint={PASSWORD_RULE}
          error={errors.password}
        />
        <TextInput
          label="새 비밀번호 확인"
          type="password"
          autoComplete="new-password"
          value={form.passwordConfirm}
          onChange={(e) => setForm({ ...form, passwordConfirm: e.target.value })}
          error={errors.passwordConfirm}
        />
        {result && <Notice tone="error">{result.message}</Notice>}
        <Button type="submit" className="auth__submit">
          비밀번호 바꾸기
        </Button>
      </form>
      {result && (
        <p className="auth__links">
          <Link to="/password-reset">재설정 링크 다시 받기</Link>
        </p>
      )}
    </AuthLayout>
  )
}
