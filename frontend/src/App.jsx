import { useEffect, useState } from 'react'
import { Link, Route, Routes } from 'react-router-dom'
import { api } from './api/client.js'
import { Button } from './components/ui.jsx'
import {
  LoginPage,
  PasswordResetConfirmPage,
  PasswordResetRequestPage,
  SignupPage,
  SignupSentPage,
  VerifyEmailPage,
} from './pages/auth/AuthPages.jsx'
import StylePage from './pages/StylePage.jsx'

// 임시 홈: 로그인 상태만 보여 준다. 오늘 할 일 화면은 다음 단계에서 만든다.
function HomePage() {
  const [me, setMe] = useState(undefined) // undefined = 확인 중, null = 비로그인

  useEffect(() => {
    api('/auth/me').then(setMe, () => setMe(null))
  }, [])

  async function logout() {
    await api('/auth/logout', { method: 'POST' })
    setMe(null)
  }

  return (
    <main className="dp-page">
      <h1 className="dp-title">디데이펜</h1>
      {me === undefined && <p>확인 중…</p>}
      {me === null && (
        <p>
          <Link to="/login">로그인</Link> · <Link to="/signup">가입하기</Link>
        </p>
      )}
      {me && (
        <>
          <p>{me.loginId}님, 로그인되어 있어요.</p>
          <Button variant="secondary" onClick={logout}>
            로그아웃
          </Button>
        </>
      )}
      <p>
        <Link to="/style">스타일 확인 화면 →</Link>
      </p>
    </main>
  )
}

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="/signup" element={<SignupPage />} />
      <Route path="/signup/sent" element={<SignupSentPage />} />
      <Route path="/verify-email" element={<VerifyEmailPage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/password-reset" element={<PasswordResetRequestPage />} />
      <Route path="/password-reset/confirm" element={<PasswordResetConfirmPage />} />
      <Route path="/style" element={<StylePage />} />
    </Routes>
  )
}
