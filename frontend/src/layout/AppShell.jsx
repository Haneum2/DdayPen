// 로그인한 사용자 화면의 틀: 상단 머리글(로고 · 설정 톱니바퀴) + 하단 바 5칸. 로그인하지 않았으면 /login 으로 보낸다.
import { Link, Navigate, NavLink, Outlet } from 'react-router-dom'
import { CalendarIcon, GearIcon, HomeIcon, MemoIcon, PlannerIcon, SubjectIcon } from '../components/icons.jsx'
import { LogoMark } from '../components/Logo.jsx'
import { useSession } from './session.js'
import './app-shell.css'

const TABS = [
  { to: '/', label: '홈', Icon: HomeIcon, end: true },
  { to: '/planner', label: '플래너', Icon: PlannerIcon },
  { to: '/calendar', label: '캘린더', Icon: CalendarIcon },
  { to: '/subjects', label: '과목', Icon: SubjectIcon },
  { to: '/notes', label: '메모', Icon: MemoIcon },
]

export default function AppShell() {
  const { me } = useSession()
  if (!me) return <Navigate to="/login" replace />

  return (
    <div className="shell">
      <header className="shell__header">
        <Link to="/" className="shell__brand">
          <LogoMark size={30} />
          디데이펜
        </Link>
        <NavLink to="/settings" className="shell__settings" aria-label="설정">
          <GearIcon size={26} />
        </NavLink>
      </header>
      <div className="shell__body">
        <Outlet context={{ me }} />
      </div>
      <nav className="shell__bar" aria-label="주요 화면">
        {TABS.map(({ to, label, Icon, end }) => (
          <NavLink key={to} to={to} end={end} className="shell__tab">
            <span className="shell__tab-icon">
              <Icon />
            </span>
            <span className="shell__tab-label">{label}</span>
          </NavLink>
        ))}
      </nav>
    </div>
  )
}

/** 아직 만들지 않은 탭 */
export function PlaceholderPage({ title, children }) {
  return (
    <main className="dp-page">
      <h1 className="dp-title">{title}</h1>
      <p className="shell__placeholder">{children ?? '다음 단계에서 만들어요.'}</p>
    </main>
  )
}
