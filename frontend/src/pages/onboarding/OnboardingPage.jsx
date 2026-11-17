// 처음 방문한 사람에게 앱 소개 4장. 옆으로 넘기거나(스와이프·스크롤) 버튼으로 넘긴다.
import { useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { LogoMark } from '../../components/Logo.jsx'
import { Button } from '../../components/ui.jsx'
import { markOnboarded } from '../../layout/session.js'
import './onboarding.css'

// 손그림 느낌의 소개 그림 (장식)
const ink = { fill: 'none', stroke: 'var(--color-ink)', strokeWidth: 3, strokeLinecap: 'round', strokeLinejoin: 'round' }
const red = { ...ink, stroke: 'var(--color-pen-red)' }

const ILLUSTRATIONS = [
  // 1. 달력에 시험날 동그라미
  <svg key="1" viewBox="0 0 160 140" aria-hidden="true">
    <rect x="24" y="26" width="112" height="96" rx="8" {...ink} />
    <path d="M24 50h112M52 16v20M108 16v20" {...ink} />
    <path d="M44 72h12M74 72h12M104 72h12M44 98h12M74 98h12" {...ink} strokeWidth="2.5" />
    <path d="M96 88c10-6 28-2 26 12-2 12-26 14-32 4-4-7 2-14 12-16" {...red} />
    <text x="110" y="134" textAnchor="middle" className="onboarding__ill-text">
      D-day
    </text>
  </svg>,
  // 2. 메모에 형광펜
  <svg key="2" viewBox="0 0 160 140" aria-hidden="true">
    <path d="M34 18h92v76l-26 28H34z" {...ink} />
    <path d="M126 94h-22c-3 0-4 1-4 4v24" {...ink} />
    <rect x="46" y="38" width="64" height="12" rx="3" fill="var(--color-highlight)" />
    <path d="M48 44h60M48 64h44M48 82h52" {...ink} strokeWidth="2.5" />
    <path d="M100 62c6 2 8 6 6 8" {...red} />
    <path d="M114 30l14-14 8 8-14 14z" fill="var(--color-highlight)" stroke="var(--color-ink)" strokeWidth="2.5" strokeLinejoin="round" />
  </svg>,
  // 3. 체크리스트
  <svg key="3" viewBox="0 0 160 140" aria-hidden="true">
    <rect x="30" y="16" width="100" height="112" rx="8" {...ink} />
    {[40, 70, 100].map((y, i) => (
      <g key={y}>
        <rect x="44" y={y} width="16" height="16" rx="3" {...ink} strokeWidth="2.5" />
        {i < 2 && <path d={`M42 ${y + 6}l8 9 14-18`} {...red} />}
        <path d={`M70 ${y + 8}h44`} {...ink} strokeWidth="2.5" opacity={i < 2 ? 0.45 : 1} />
        {i < 2 && <path d={`M68 ${y + 8}h48`} {...red} strokeWidth="2" />}
      </g>
    ))}
  </svg>,
  // 4. 다시 짜기 화살표
  <svg key="4" viewBox="0 0 160 140" aria-hidden="true">
    <path d="M42 70c0-22 16-38 38-38 14 0 26 7 32 18" {...ink} />
    <path d="M114 34l-1 17-17-2" {...ink} />
    <path d="M118 70c0 22-16 38-38 38-14 0-26-7-32-18" {...red} />
    <path d="M46 106l1-17 17 2" {...red} />
    <path d="M70 62l8 8 14-16" {...ink} strokeWidth="2.5" />
  </svg>,
]

const SLIDES = [
  { title: '시험만 알려 주세요', body: '과목, 시험 날짜, 범위를 넣으면 시험 날까지 날마다 무엇을 얼마나 할지 디데이펜이 짜 줘요.' },
  { title: '교수님 말씀은 메모로', body: '"3장은 꼭 나온다"처럼 들은 내용을 적어 두면, 중요한 범위를 골라 일정에 먼저 반영해요.' },
  { title: '하루씩 펜으로 채워요', body: '오늘 할 일을 체크하면서 D-day까지 한 칸씩 채워 가요. 시험이 며칠 남았는지 늘 보여요.' },
  { title: '틀어져도 괜찮아요', body: '하루 못 했어도 버튼 한 번이면 남은 날에 다시 나눠 드려요. 바뀐 점을 보고 고를 수 있어요.' },
]

export default function OnboardingPage() {
  const navigate = useNavigate()
  const trackRef = useRef(null)
  const [index, setIndex] = useState(0)
  const last = index === SLIDES.length - 1

  const goTo = (i) => {
    const track = trackRef.current
    const left = i * track.clientWidth
    if (track.scrollTo) track.scrollTo({ left, behavior: 'smooth' })
    else track.scrollLeft = left
    setIndex(i)
  }

  const onScroll = () => {
    const track = trackRef.current
    if (track.clientWidth) setIndex(Math.round(track.scrollLeft / track.clientWidth))
  }

  const finish = (to) => {
    markOnboarded()
    navigate(to, { replace: true })
  }

  return (
    <main className="onboarding">
      <header className="onboarding__top">
        <LogoMark size={36} />
        {!last && (
          <button type="button" className="onboarding__skip" onClick={() => finish('/login')}>
            건너뛰기
          </button>
        )}
      </header>

      <div className="onboarding__track" ref={trackRef} onScroll={onScroll} aria-roledescription="carousel" aria-label="디데이펜 소개">
        {SLIDES.map((s, i) => (
          <section
            key={s.title}
            className="onboarding__slide"
            aria-roledescription="slide"
            aria-label={`${i + 1} / ${SLIDES.length}`}
            aria-hidden={i !== index}
          >
            <div className="onboarding__ill">{ILLUSTRATIONS[i]}</div>
            <h1 className="onboarding__title">{s.title}</h1>
            <p className="onboarding__body">{s.body}</p>
          </section>
        ))}
      </div>

      <div className="onboarding__dots" aria-hidden="true">
        {SLIDES.map((s, i) => (
          <span key={s.title} className={`onboarding__dot ${i === index ? 'onboarding__dot--on' : ''}`} />
        ))}
      </div>

      <footer className="onboarding__actions">
        {last ? (
          <>
            <Button className="onboarding__cta" onClick={() => finish('/signup')}>
              시작하기
            </Button>
            <Link to="/login" className="onboarding__login" onClick={markOnboarded} replace>
              이미 계정이 있어요
            </Link>
          </>
        ) : (
          <Button className="onboarding__cta" onClick={() => goTo(index + 1)}>
            다음
          </Button>
        )}
      </footer>
    </main>
  )
}
