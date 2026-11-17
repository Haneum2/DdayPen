// 앱을 열 때: 스플래시(로고)를 보여 주는 동안 로그인 상태와 글꼴을 준비하고,
// 처음 방문한 비로그인 사용자는 온보딩(/welcome)으로 보낸다.
import { useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { api } from '../api/client.js'
import { Logo } from '../components/Logo.jsx'
import { SessionContext, hasOnboarded } from './session.js'
import './launch.css'

// 테스트에선 기다리지 않는다
const SPLASH_MS = import.meta.env.MODE === 'test' ? 0 : 1300 // 글자 4개가 다 떠오를 시간
const FONT_WAIT_MS = 1500

// 메일 링크로 들어오는 화면은 온보딩으로 가로채지 않는다
const NO_ONBOARDING = ['/welcome', '/verify-email', '/password-reset', '/signup', '/login', '/help', '/style']

const prefersReducedMotion = () => window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false

function wait(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

export default function Launch({ children }) {
  const [me, setMe] = useState(undefined)
  const [splashDone, setSplashDone] = useState(false)
  const navigate = useNavigate()
  const { pathname } = useLocation()

  const refresh = useCallback(() => api('/auth/me').then(setMe, () => setMe(null)), [])

  useEffect(() => {
    const fonts = document.fonts?.ready ?? Promise.resolve()
    Promise.all([
      refresh(),
      wait(prefersReducedMotion() ? 0 : SPLASH_MS),
      Promise.race([fonts, wait(FONT_WAIT_MS)]), // 손글씨 글꼴이 늦으면 기다리지 않는다
    ]).then(() => setSplashDone(true))
  }, [refresh])

  const ready = splashDone && me !== undefined
  const decided = useRef(false) // 앱을 연 직후 한 번만 판단한다 (이후 화면 이동에는 끼어들지 않음)

  useEffect(() => {
    if (!ready || decided.current) return
    decided.current = true
    if (!me && !hasOnboarded() && !NO_ONBOARDING.some((p) => pathname.startsWith(p))) {
      navigate('/welcome', { replace: true })
    }
  }, [ready, me, pathname, navigate])

  if (!ready) {
    return (
      <div className="launch" role="status" aria-label="디데이펜 시작 중">
        <Logo size={112} />
      </div>
    )
  }

  return <SessionContext.Provider value={{ me, setMe, refresh }}>{children}</SessionContext.Provider>
}
