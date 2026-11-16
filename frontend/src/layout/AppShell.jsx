// 로그인한 사용자 화면의 틀: 상단 머리글 + 하단 탭 4개(PRD 섹션 8). 로그인하지 않았으면 /login 으로 보낸다.
import { useEffect, useState } from 'react'
import { Link, Navigate, NavLink, Outlet } from 'react-router-dom'
import { api } from '../api/client.js'
import './app-shell.css'

const TABS = [
  { to: '/', label: '오늘', end: true },
  { to: '/schedule', label: '일정' },
  { to: '/subjects', label: '과목' },
  { to: '/notes', label: '메모' },
]

export default function AppShell() {
  const [me, setMe] = useState(undefined) // undefined = 확인 중, null = 비로그인

  useEffect(() => {
    api('/auth/me').then(setMe, () => setMe(null))
  }, [])

  if (me === null) return <Navigate to="/login" replace />
  if (me === undefined) return <p className="dp-page">불러오는 중…</p>

  return (
    <div className="shell">
      <header className="shell__header">
        <Link to="/" className="shell__brand">
          디데이펜
        </Link>
        <Link to="/settings" className="shell__settings">
          설정
        </Link>
      </header>
      <div className="shell__body">
        <Outlet context={{ me }} />
      </div>
      <nav className="shell__tabs" aria-label="주요 화면">
        {TABS.map((t) => (
          <NavLink key={t.to} to={t.to} end={t.end} className="shell__tab">
            {t.label}
          </NavLink>
        ))}
      </nav>
    </div>
  )
}

/** 아직 만들지 않은 탭 */
export function PlaceholderPage({ title }) {
  return (
    <main className="dp-page">
      <h1 className="dp-title">{title}</h1>
      <p className="shell__placeholder">다음 단계에서 만들어요.</p>
    </main>
  )
}
