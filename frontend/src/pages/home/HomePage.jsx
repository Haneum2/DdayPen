// 홈: 모든 목록을 짧게 모아 보여 주고, 누르면 해당 화면으로 간다.
import { useEffect, useState } from 'react'
import { Link, useOutletContext } from 'react-router-dom'
import { api } from '../../api/client.js'
import { addDays, formatDateLabel, formatTimeLabel, mondayOf, weekdayOf } from '../../components/datetime.js'
import { daysUntil, formatDday, todayString } from '../../components/dday.js'
import { DdayStamp, Mark, SubjectTag } from '../../components/ui.jsx'
import { TaskList } from '../planner/PlannerPages.jsx'
import { formatMinutes, groupBy, minutesOf, useTasks } from '../planner/tasks.js'
import './home.css'

const SUBJECT_PREVIEW = 4
const TODAY_PREVIEW = 4

/** 이번 주 월~일 "YYYY-MM-DD" */
const thisWeek = (today = todayString()) => Array.from({ length: 7 }, (_, i) => addDays(mondayOf(today), i))

/** 카드: 제목이 해당 화면으로 가는 링크. 안의 항목은 각자 링크라 카드 전체를 링크로 감싸지 않는다. */
function Card({ title, to, more = '보기', children }) {
  return (
    <section className="home-card" aria-labelledby={`home-${to}`}>
      <div className="home-card__head">
        <h2 id={`home-${to}`} className="home-card__title">
          {title}
        </h2>
        <Link to={to} className="home-card__more" aria-label={`${title} ${more}`}>
          {more} ›
        </Link>
      </div>
      {children}
    </section>
  )
}

export default function HomePage() {
  const { me } = useOutletContext()
  const [subjects, setSubjects] = useState(null)
  const { tasks, update } = useTasks()

  useEffect(() => {
    api('/subjects').then(setSubjects, () => setSubjects([]))
  }, [])

  const today = todayString()
  const upcoming = (subjects ?? []).filter((s) => s.exam && s.exam.date >= today) // 서버가 시험 가까운 순으로 준다
  const next = upcoming[0]
  const week = thisWeek()
  const examsOn = (date) => upcoming.filter((s) => s.exam.date === date)
  const byDate = groupBy((tasks ?? []).filter((t) => t.date), (t) => t.date)
  const todays = byDate.get(today) ?? []
  const doneToday = todays.filter((t) => t.done).length

  return (
    <main className="dp-page home">
      <p className="home__hello">
        <Mark>{me.nickname ?? me.loginId}</Mark>님, 오늘도 한 칸 채워 볼까요?
      </p>

      {/* 가장 가까운 시험 */}
      {subjects === null ? (
        <p>불러오는 중…</p>
      ) : next ? (
        <Link to={`/subjects/${next.id}/edit`} className="home-next">
          <DdayStamp days={daysUntil(next.exam.date)} />
          <span className="home-next__info">
            <span className="home-next__label">가장 가까운 시험</span>
            <SubjectTag name={next.name} color={next.color} />
            <span className="home-next__date">
              {formatDateLabel(next.exam.date)}
              {next.exam.time && ` ${formatTimeLabel(next.exam.time)}`}
            </span>
          </span>
        </Link>
      ) : (
        <Link to="/subjects/new" className="home-next home-next--empty">
          아직 다가오는 시험이 없어요. <strong>과목과 시험을 추가해 보세요 ›</strong>
        </Link>
      )}

      <Card title="오늘 할 일" to="/planner">
        {todays.length ? (
          <>
            <p className="home-card__sub">
              {todays.length}개 중 {doneToday}개 완료 · {formatMinutes(minutesOf(todays))}
            </p>
            <TaskList tasks={todays.slice(0, TODAY_PREVIEW)} subjects={subjects} onUpdate={update} />
            {todays.length > TODAY_PREVIEW && <p className="home-card__sub">외 {todays.length - TODAY_PREVIEW}개</p>}
          </>
        ) : tasks?.length ? (
          <p className="home-card__empty">오늘은 할 일이 없어요.</p>
        ) : (
          <p className="home-card__empty">
            <Link to="/planner/new">일정을 만들면 오늘 할 일이 여기에 보여요 ›</Link>
          </p>
        )}
      </Card>

      <Card title="이번 주" to="/calendar">
        <ol className="home-week">
          {week.map((date) => {
            const exams = examsOn(date)
            const minutes = minutesOf(byDate.get(date) ?? [])
            const [y, m, d] = date.split('-').map(Number)
            const label = `${m}월 ${d}일 ${weekdayOf(y, m, d)}요일${minutes ? `, 할 일 ${formatMinutes(minutes)}` : ''}${exams.length ? `, 시험: ${exams.map((s) => s.name).join(', ')}` : ''}`
            return (
              <li key={date}>
                <Link
                  to={`/calendar?date=${date}`}
                  className={`home-week__day ${date === today ? 'home-week__day--today' : ''}`}
                  aria-label={label}
                >
                  <span className="home-week__wd">{weekdayOf(y, m, d)}</span>
                  <span className="home-week__num">{d}</span>
                  {minutes > 0 && <span className="home-week__min">{formatMinutes(minutes)}</span>}
                  {exams.map((s) => (
                    <span key={s.id} className="home-week__exam" style={{ background: `var(--subject-${s.color})` }}>
                      {s.name}
                    </span>
                  ))}
                </Link>
              </li>
            )
          })}
        </ol>
      </Card>

      <Card title="과목" to="/subjects" more="전체">
        {subjects?.length ? (
          <ul className="home-subjects">
            {subjects.slice(0, SUBJECT_PREVIEW).map((s) => (
              <li key={s.id}>
                <Link to={`/subjects/${s.id}/edit`} className="home-subjects__item">
                  <SubjectTag name={s.name} color={s.color} />
                  <span className="home-subjects__dday">{s.exam ? formatDday(daysUntil(s.exam.date)) : '시험 미정'}</span>
                </Link>
              </li>
            ))}
            {subjects.length > SUBJECT_PREVIEW && (
              <li className="home-subjects__rest">외 {subjects.length - SUBJECT_PREVIEW}과목</li>
            )}
          </ul>
        ) : (
          <p className="home-card__empty">
            <Link to="/subjects/new">첫 과목을 추가해 보세요 ›</Link>
          </p>
        )}
      </Card>

      <Card title="메모" to="/notes">
        <p className="home-card__empty">
          <Link to="/notes">교수님·선생님이 강조한 내용을 적고, 범위 항목 중요도로 정리해 보세요 ›</Link>
        </p>
      </Card>
    </main>
  )
}
