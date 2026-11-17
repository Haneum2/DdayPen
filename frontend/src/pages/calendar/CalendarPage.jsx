// 캘린더: 주간·월간 달력에 시험일과 날짜별 할 일 양을 보여 주고, 날짜를 누르면 그날 목록이 나온다.
import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { addDays, formatDateLabel, joinDate, mondayOf, splitDate, weekdayOf } from '../../components/datetime.js'
import { todayString } from '../../components/dday.js'
import { Button, SubjectTag } from '../../components/ui.jsx'
import { TaskList } from '../planner/PlannerPages.jsx'
import { formatMinutes, groupBy, minutesOf, useTasks } from '../planner/tasks.js'
import './calendar.css'

const WEEKDAYS = ['월', '화', '수', '목', '금', '토', '일']

/** 주간이면 그 주 7일, 월간이면 그 달을 덮는 월~일 줄들 */
function visibleDays(view, cursor) {
  if (view === 'week') return Array.from({ length: 7 }, (_, i) => addDays(mondayOf(cursor), i))
  const { year, month } = splitDate(cursor)
  const first = joinDate({ year, month, day: 1 })
  const last = joinDate({ year, month, day: new Date(year, month, 0).getDate() })
  const days = []
  for (let d = mondayOf(first); d <= last || days.length % 7; d = addDays(d, 1)) days.push(d)
  return days
}

function shiftMonth(value, n) {
  const { year, month } = splitDate(value)
  const d = new Date(year, month - 1 + n, 1)
  return joinDate({ year: d.getFullYear(), month: d.getMonth() + 1, day: 1 })
}

function rangeLabel(view, cursor, days) {
  const { year, month } = splitDate(cursor)
  if (view === 'month') return `${year}년 ${month}월`
  const a = splitDate(days[0])
  const b = splitDate(days[6])
  return `${a.month}월 ${a.day}일 ~ ${b.month === a.month ? '' : `${b.month}월 `}${b.day}일`
}

export default function CalendarPage() {
  const [params] = useSearchParams()
  const today = todayString()
  const [selected, setSelected] = useState(params.get('date') ?? today)
  const [cursor, setCursor] = useState(selected)
  const [view, setView] = useState('week')
  const { tasks, subjects, error, update } = useTasks()

  const days = visibleDays(view, cursor)
  const byDate = groupBy((tasks ?? []).filter((t) => t.date), (t) => t.date)
  const examsOn = (date) => (subjects ?? []).filter((s) => s.exam?.date === date)
  const colorOf = new Map((subjects ?? []).map((s) => [s.id, s.color]))
  const move = (n) => setCursor(view === 'week' ? addDays(cursor, 7 * n) : shiftMonth(cursor, n))
  const { month: cursorMonth } = splitDate(cursor)

  const selectedTasks = byDate.get(selected) ?? []
  const selectedExams = examsOn(selected)

  return (
    <main className="dp-page calendar">
      <h1 className="dp-title">캘린더</h1>
      {error && <p role="alert">{error}</p>}

      <div className="calendar__bar">
        <div className="segmented" role="group" aria-label="달력 보기">
          <button type="button" aria-pressed={view === 'week'} onClick={() => setView('week')}>
            주간
          </button>
          <button type="button" aria-pressed={view === 'month'} onClick={() => setView('month')}>
            월간
          </button>
        </div>
      </div>
      <div className="calendar__nav">
        <Button variant="secondary" aria-label={view === 'week' ? '지난주' : '지난달'} onClick={() => move(-1)}>
          ‹
        </Button>
        <h2 className="calendar__range">{rangeLabel(view, cursor, days)}</h2>
        <Button variant="secondary" aria-label={view === 'week' ? '다음 주' : '다음 달'} onClick={() => move(1)}>
          ›
        </Button>
      </div>

      <div className={`calendar__grid calendar__grid--${view}`}>
        {WEEKDAYS.map((w) => (
          <span key={w} className="calendar__wd" aria-hidden="true">
            {w}
          </span>
        ))}
        {days.map((date) => {
          const { year, month, day } = splitDate(date)
          const items = byDate.get(date) ?? []
          const minutes = minutesOf(items)
          const exams = examsOn(date)
          const colors = [...new Set(items.map((t) => colorOf.get(t.subjectId)))]
          const label = [
            `${month}월 ${day}일 ${weekdayOf(year, month, day)}요일`,
            minutes ? `할 일 ${formatMinutes(minutes)}` : '할 일 없음',
            exams.length ? `시험: ${exams.map((s) => s.name).join(', ')}` : '',
          ]
            .filter(Boolean)
            .join(', ')
          const cls = [
            'calendar__day',
            date === today && 'calendar__day--today',
            view === 'month' && month !== cursorMonth && 'calendar__day--other',
          ]
            .filter(Boolean)
            .join(' ')
          return (
            <button
              key={date}
              type="button"
              className={cls}
              aria-label={label}
              aria-pressed={date === selected}
              onClick={() => setSelected(date)}
            >
              <span className="calendar__num">{day}</span>
              {exams.map((s) => (
                <span key={s.id} className="calendar__exam" style={{ background: `var(--subject-${s.color})` }}>
                  시험
                </span>
              ))}
              {minutes > 0 && <span className="calendar__min">{formatMinutes(minutes)}</span>}
              <span className="calendar__dots" aria-hidden="true">
                {colors.map((c) => (
                  <span key={c} style={{ background: `var(--subject-${c})` }} />
                ))}
              </span>
            </button>
          )
        })}
      </div>

      <section className="calendar__list" aria-labelledby="calendar-day">
        <h2 id="calendar-day" className="planner__h2">
          {formatDateLabel(selected)}
          {selectedTasks.length > 0 && <span className="planner__day-sum">{formatMinutes(minutesOf(selectedTasks))}</span>}
        </h2>
        {selectedExams.map((s) => (
          <p key={s.id} className="calendar__exam-line">
            <SubjectTag name={s.name} color={s.color} /> 시험 날
          </p>
        ))}
        {tasks === null && !error ? (
          <p>불러오는 중…</p>
        ) : selectedTasks.length ? (
          <TaskList tasks={selectedTasks} subjects={subjects} onUpdate={update} />
        ) : (
          <p className="planner__empty">이날은 할 일이 없어요.</p>
        )}
      </section>
    </main>
  )
}
