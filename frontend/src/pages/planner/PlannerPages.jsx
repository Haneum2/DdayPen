// 플래너: 오늘 할 일 체크리스트, 날짜별·과목별 목록, 진행률, 항목 고정. 일정 만들기·재조정(미리보기 → 변경 전·후 비교 → 수락).
import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../../api/client.js'
import { formatDateLabel } from '../../components/datetime.js'
import { todayString } from '../../components/dday.js'
import { LockIcon, UnlockIcon } from '../../components/icons.jsx'
import { Button, Checkbox, Mark, SubjectTag } from '../../components/ui.jsx'
import { formatMinutes, groupBy, minutesOf, progress, subjectMap, useTasks } from './tasks.js'
import './planner.css'

/** 체크할 수 있는 일정 항목 한 줄. 캘린더·홈에서도 쓴다. */
export function TaskItem({ task, subject, onUpdate, showDate = false }) {
  return (
    <li className={`task ${task.done ? 'task--done' : ''}`}>
      <div className="task__main">
        <Checkbox
          checked={task.done}
          onChange={(e) => onUpdate(task.id, { done: e.target.checked })}
          label={`${task.title} · ${formatMinutes(task.minutes)}`}
        />
        {task.detail && <p className="task__detail">{task.detail}</p>}
        <p className="task__meta">
          {subject && <SubjectTag name={subject.name} color={subject.color} />}
          {showDate && task.date && <span className="task__date">{formatDateLabel(task.date)}</span>}
          <span className="task__reason">{task.reasonText}</span>
        </p>
      </div>
      {task.date && (
        <button
          type="button"
          className="task__lock"
          aria-pressed={task.locked}
          aria-label={`${task.title} 고정`}
          title={task.locked ? '고정됨: 다시 만들어도 이 날짜에 그대로 둬요' : '고정하기'}
          onClick={() => onUpdate(task.id, { locked: !task.locked })}
        >
          {task.locked ? <LockIcon /> : <UnlockIcon />}
        </button>
      )}
    </li>
  )
}

export function TaskList({ tasks, subjects, onUpdate, showDate }) {
  const bySubject = subjectMap(subjects)
  return (
    <ul className="task-list">
      {tasks.map((t) => (
        <TaskItem key={t.id} task={t} subject={bySubject.get(t.subjectId)} onUpdate={onUpdate} showDate={showDate} />
      ))}
    </ul>
  )
}

export function ProgressBar({ tasks, label = '전체 진도' }) {
  const p = progress(tasks)
  return (
    <div className="progress">
      <div className="progress__text">
        <span>{label}</span>
        <strong>{p.percent}%</strong>
        <span className="progress__minutes">
          {formatMinutes(p.done)} / {formatMinutes(p.total)}
        </span>
      </div>
      <div
        className="progress__bar"
        role="progressbar"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={p.percent}
      >
        <span style={{ width: `${p.percent}%` }} />
      </div>
    </div>
  )
}

const VIEWS = [
  { value: 'today', label: '오늘' },
  { value: 'date', label: '날짜별' },
  { value: 'subject', label: '과목별' },
]

function Segmented({ label, options, value, onChange }) {
  return (
    <div className="segmented" role="group" aria-label={label}>
      {options.map((o) => (
        <button key={o.value} type="button" aria-pressed={value === o.value} onClick={() => onChange(o.value)}>
          {o.label}
        </button>
      ))}
    </div>
  )
}

export function PlannerPage() {
  const { tasks, subjects, error, update } = useTasks()
  const [view, setView] = useState('today')
  const [subjectId, setSubjectId] = useState(null)
  const [revise, setRevise] = useState(null)

  // 마지막으로 저장한 일정 이후 바뀐 것(못 한 항목·시험 날짜·범위·공부 시간). 체크하면 못 한 항목이 바뀌므로 다시 본다
  useEffect(() => {
    if (!tasks?.length) return
    api('/schedule/status').then(setRevise, () => setRevise(null))
  }, [tasks])

  if (!tasks) {
    return (
      <main className="dp-page">
        <h1 className="dp-title">플래너</h1>
        {error ? <p role="alert">{error}</p> : <p>불러오는 중…</p>}
      </main>
    )
  }

  const today = todayString()
  const placed = tasks.filter((t) => t.date)
  const unplaced = tasks.filter((t) => !t.date)
  const list = (items, showDate) => <TaskList tasks={items} subjects={subjects} onUpdate={update} showDate={showDate} />

  let body
  if (view === 'today') {
    const todays = placed.filter((t) => t.date === today)
    const missed = placed.filter((t) => t.date < today && !t.done)
    body = (
      <>
        <h2 className="planner__h2">
          <Mark>오늘</Mark> {formatDateLabel(today)} · {formatMinutes(minutesOf(todays))}
        </h2>
        {todays.length ? list(todays) : <p className="planner__empty">오늘은 할 일이 없어요.</p>}
        {missed.length > 0 && (
          <>
            <h2 className="planner__h2">지난 날 못 한 항목</h2>
            <p className="planner__hint">일정을 다시 조정하면 남은 날에 다시 나눠 넣어요. 지난 기록은 그대로 남아요.</p>
            {list(missed, true)}
          </>
        )}
      </>
    )
  } else if (view === 'date') {
    const days = groupBy(placed.filter((t) => t.date >= today), (t) => t.date)
    body = [...days].map(([date, items]) => (
      <section key={date} aria-label={formatDateLabel(date)}>
        <h2 className="planner__h2">
          {date === today ? <Mark>{formatDateLabel(date)}</Mark> : formatDateLabel(date)} · {formatMinutes(minutesOf(items))}
        </h2>
        {list(items)}
      </section>
    ))
  } else {
    // 과목을 카테고리로 고르면 그 과목 일정만 보여 준다(처음엔 시험이 가장 가까운 과목)
    const groups = groupBy(tasks, (t) => t.subjectId)
    const withTasks = (subjects ?? []).filter((s) => groups.has(s.id))
    const current = withTasks.find((s) => s.id === subjectId) ?? withTasks[0]
    const currentUnplaced = current ? unplaced.filter((t) => t.subjectId === current.id) : []
    body = current && (
      <>
        <div className="subject-tabs" role="group" aria-label="과목">
          {withTasks.map((s) => (
            <button
              key={s.id}
              type="button"
              className="subject-tabs__tab"
              aria-pressed={s.id === current.id}
              onClick={() => setSubjectId(s.id)}
            >
              <SubjectTag name={s.name} color={s.color} />
            </button>
          ))}
        </div>
        <section className="planner__subject" aria-label={current.name}>
          <ProgressBar tasks={groups.get(current.id)} label={`${current.name} 진도`} />
          {list(groups.get(current.id).filter((t) => t.date), true)}
        </section>
        {/* 배치 못 한 항목은 고른 과목에 속한 것만 그 과목 아래에 보여 준다 */}
        {currentUnplaced.length > 0 && (
          <section className="planner__unplaced" aria-label="배치 못 한 항목">
            <h2 className="planner__h2">배치 못 한 항목 · {formatMinutes(minutesOf(currentUnplaced))}</h2>
            <p className="planner__hint">공부 시간이 모자라 날짜를 못 정했어요. 시간을 늘리거나 항목을 빼고 다시 만들어 보세요.</p>
            {list(currentUnplaced)}
          </section>
        )}
      </>
    )
  }

  return (
    <main className="dp-page planner">
      <div className="planner__head">
        <h1 className="dp-title">플래너</h1>
        <Link to="/planner/new" className="dp-btn dp-btn--primary">
          {tasks.length ? '일정 다시 조정' : '일정 만들기'}
        </Link>
      </div>
      {error && <p role="alert">{error}</p>}
      {revise?.reasons?.length > 0 && (
        <section className="planner__notice planner__revise" aria-label="재조정 안내">
          <p>
            <strong>일정에 반영되지 않은 변경이 있어요.</strong> {revise.summary}
          </p>
          <Link to="/planner/new" className="dp-btn dp-btn--secondary">
            변경 전·후 보고 다시 조정
          </Link>
        </section>
      )}

      {tasks.length === 0 ? (
        <p className="planner__empty">
          아직 일정이 없어요. 과목에 시험 날짜와 범위를 넣고 <Link to="/planner/new">일정을 만들어 보세요 ›</Link>
        </p>
      ) : (
        <>
          <ProgressBar tasks={tasks} />
          <Segmented label="보기" options={VIEWS} value={view} onChange={setView} />
          {body}
        </>
      )}
    </main>
  )
}

// ---------- 일정 만들기: 미리보기 → 수락 ----------

const keyOf = (c) => `${c.subjectId}:${c.scopeItemId}:${c.kind}`

function warningText(w, name) {
  switch (w.code) {
    case 'EVE_MOVED':
      return `${name(w.subjectId)}: 시험 전날 공부 시간이 없어 총정리를 ${formatDateLabel(w.date)}로 앞당겼어요.`
    case 'NO_SCOPE_ITEMS':
      return `${name(w.subjectId)}: 범위를 항목으로 나눠 넣으면 일정이 더 정확해져요.`
    case 'IMMINENT':
      return `${name(w.subjectId)}: 시험이 내일이라 총정리와 중요한 항목만 넣었어요.`
    case 'EXAM_TOO_SOON':
      return `${name(w.subjectId)}: 시험(${formatDateLabel(w.date)})까지 일정을 넣을 날이 남지 않았어요(오늘 시험이거나 밤 10시가 지났어요). 중요한 부분부터 직접 훑어 보세요.`
    case 'IMMINENT_SHORT':
      return `${name(w.subjectId)}: 내일 시험인데 오늘 공부 시간이 없어 우선 항목(총정리·중요한 복습)을 날짜 없이 제안해요. 설정에서 오늘 공부 시간을 넣으면 오늘 일정으로 넣어요.`
    case 'LOCKED_OVER_CAPACITY':
      return `${formatDateLabel(w.date)}: 고정한 항목이 그날 공부 시간보다 많아요.`
    default:
      return w.code
  }
}

/** AI 문구 없이 규칙 문구로 만든 이유(서버 phrasingCode) */
const PHRASING_FALLBACK = {
  AI_DAILY_LIMIT: '오늘 AI 문구 횟수를 다 써서 기본 문구로 보여 드려요.',
  AI_SERVICE_LIMIT: '오늘은 무료 AI를 다 써서 기본 문구로 보여 드려요.',
  AI_PROVIDER_LIMIT: '무료 AI 사용량이 잠시 가득 차서 기본 문구로 보여 드려요.',
  AI_BUDGET_EXHAUSTED: '이번 달 무료 AI를 다 써서 기본 문구로 보여 드려요.',
  AI_UNAVAILABLE: '지금은 AI를 쓸 수 없어 기본 문구로 보여 드려요.',
  AI_BAD_OUTPUT: 'AI 문구가 일정과 맞지 않아 기본 문구로 보여 드려요.',
  default: 'AI 문구를 받지 못해 기본 문구로 보여 드려요.',
}

function PreviewItem({ task, subject }) {
  return (
    <li className="task task--preview">
      <div className="task__main">
        <p className="task__title">
          {task.title} · {formatMinutes(task.minutes)}
        </p>
        {task.detail && <p className="task__detail">{task.detail}</p>}
        <p className="task__meta">
          {subject && <SubjectTag name={subject.name} color={subject.color} />}
          <span className="task__reason">{task.reason.text}</span>
        </p>
      </div>
    </li>
  )
}

/** 변경 전·후 한 줄 */
function CompareItem({ task, subject }) {
  return (
    <li className="compare__item">
      {subject && <SubjectTag name={subject.name} color={subject.color} />} {task.title} · {formatMinutes(task.minutes)}
      {(task.done || task.locked) && <span className="compare__kept"> ({task.done ? '완료' : '고정'}, 그대로)</span>}
    </li>
  )
}

/** 재조정: 무엇이 바뀌어서, 어떻게 바뀌는지. 바뀐 날만 변경 전·후를 나란히 보여 준다 */
function RevisionCompare({ revision, bySubject }) {
  return (
    <section className="compare" aria-label="변경 전·후">
      <h2 className="planner__h2">
        <Mark>바뀌는 것</Mark>
      </h2>
      <ul className="compare__summary">
        <li>{revision.reasons.length ? revision.summary : '직접 다시 조정해요.'}</li>
        {revision.missedCount > 0 && (
          <li>
            지난 날 못 한 {revision.missedCount}개({formatMinutes(revision.missedMinutes)})를 남은 날에 다시 나눠요. 지난 기록은
            그대로 남아요.
          </li>
        )}
        {revision.keptCount > 0 && <li>완료하거나 고정한 {revision.keptCount}개는 움직이지 않아요.</li>}
        <li>{revision.days.length ? `바뀌는 날 ${revision.days.length}일` : '바뀌는 날이 없어요.'}</li>
      </ul>
      {revision.days.map((d) => (
        <section key={d.date ?? 'none'} className="compare__day" aria-label={d.date ? formatDateLabel(d.date) : '날짜 없음'}>
          <h3 className="compare__date">{d.date ? formatDateLabel(d.date) : '날짜 없음(배치 못 함)'}</h3>
          <div className="compare__cols">
            <div className="compare__col compare__col--before">
              <p className="compare__label">변경 전</p>
              {d.before.length ? (
                <ul>
                  {d.before.map((t, i) => (
                    <CompareItem key={i} task={t} subject={bySubject.get(t.subjectId)} />
                  ))}
                </ul>
              ) : (
                <p className="compare__empty">없음</p>
              )}
            </div>
            <div className="compare__col compare__col--after">
              <p className="compare__label">변경 후</p>
              {d.after.length ? (
                <ul>
                  {d.after.map((t, i) => (
                    <CompareItem key={i} task={t} subject={bySubject.get(t.subjectId)} />
                  ))}
                </ul>
              ) : (
                <p className="compare__empty">없음</p>
              )}
            </div>
          </div>
        </section>
      ))}
    </section>
  )
}

export function SchedulePreviewPage() {
  const navigate = useNavigate()
  const [subjects, setSubjects] = useState(null)
  const [preview, setPreview] = useState(null)
  const [exclude, setExclude] = useState([])
  const [checked, setChecked] = useState(new Set())
  const [notice, setNotice] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(true)

  /** 부르기 전에 setBusy(true). 첫 계산은 busy=true로 시작한다. */
  const load = useCallback(
    (ex) =>
      api('/schedule/preview', { method: 'POST', body: { exclude: ex } })
        .then(
          (p) => {
            setPreview(p)
            setChecked(new Set((p.shortage?.candidates ?? []).map(keyOf))) // 후보는 미리 체크
            setError(null)
          },
          (e) => setError(e.data?.message ?? '일정을 계산하지 못했어요.'),
        )
        .finally(() => setBusy(false)),
    [],
  )

  useEffect(() => {
    api('/subjects').then(setSubjects, () => setSubjects([]))
  }, [])
  useEffect(() => {
    load([])
  }, [load])

  const bySubject = subjectMap(subjects)
  const name = (id) => bySubject.get(id)?.name ?? '과목'

  async function accept() {
    setBusy(true)
    try {
      await api('/schedule/accept', { method: 'POST', body: { exclude, previewHash: preview.previewHash } })
      navigate('/planner')
    } catch (e) {
      if (e.data?.code === 'PREVIEW_STALE') {
        setNotice('그사이 시간이 지나 일정이 바뀌었어요. 다시 계산한 결과를 확인해 주세요.')
        await load(exclude)
      } else {
        setError(e.data?.message ?? '저장하지 못했어요.')
      }
      setBusy(false)
    }
  }

  function removeChecked() {
    const picked = preview.shortage.candidates
      .filter((c) => checked.has(keyOf(c)))
      .map(({ subjectId, scopeItemId, kind }) => ({ subjectId, scopeItemId, kind }))
    const next = [...exclude, ...picked]
    setExclude(next)
    setBusy(true)
    load(next)
  }

  function toggle(key) {
    const next = new Set(checked)
    if (next.has(key)) next.delete(key)
    else next.add(key)
    setChecked(next)
  }

  const header = (
    <>
      <p className="subjects__back">
        <Link to="/planner">← 플래너</Link>
      </p>
      <h1 className="dp-title">{preview?.revision ? '일정 다시 조정' : '일정 미리보기'}</h1>
    </>
  )

  if (!preview) {
    return (
      <main className="dp-page">
        {header}
        {error ? <p role="alert">{error}</p> : <p>일정을 나누고 AI가 문구를 쓰는 중…</p>}
      </main>
    )
  }

  const placed = preview.tasks.filter((t) => t.date)
  const unplaced = preview.tasks.filter((t) => !t.date)
  const byDate = groupBy(placed, (t) => t.date)
  const shortage = preview.shortage

  if (preview.tasks.length === 0) {
    return (
      <main className="dp-page">
        {header}
        {preview.warnings.length > 0 ? (
          // 시험이 너무 가까워 넣을 날이 없는 경우 등: "시험 날짜를 넣어 주세요"로 잘못 안내하지 않는다
          <ul className="planner__warnings" aria-label="일정 안내">
            {preview.warnings.map((w, i) => (
              <li key={i}>{warningText(w, name)}</li>
            ))}
          </ul>
        ) : (
          <p className="planner__empty">
            일정을 만들 시험이 없어요. <Link to="/subjects">과목 탭에서 시험 날짜를 넣어 주세요 ›</Link>
          </p>
        )}
      </main>
    )
  }

  return (
    <main className="dp-page planner">
      {header}
      <p className="planner__hint">
        {formatDateLabel(preview.start)}부터 시험까지 나눈 결과예요.{' '}
        {preview.revision ? '"이대로 바꾸기"를 누르기 전까지 지금 일정은 그대로예요.' : '저장하기 전까지는 바뀌지 않아요.'}
        {exclude.length > 0 && (
          <>
            {' '}
            뺀 항목 {exclude.length}개.{' '}
            <button
              type="button"
              className="planner__link"
              onClick={() => {
                setExclude([])
                setBusy(true)
                load([])
              }}
            >
              되돌리기
            </button>
          </>
        )}
      </p>
      {notice && <p role="status" className="planner__notice">{notice}</p>}
      {preview.phrasing === 'RULE' && preview.phrasingCode && (
        <p className="planner__hint" aria-label="문구 안내">
          {PHRASING_FALLBACK[preview.phrasingCode] ?? PHRASING_FALLBACK.default} 날짜와 시간은 그대로예요.
        </p>
      )}
      {error && <p role="alert" className="subjects__error">{error}</p>}
      {preview.warnings.length > 0 && (
        <ul className="planner__warnings">
          {preview.warnings.map((w, i) => (
            <li key={i}>{warningText(w, name)}</li>
          ))}
        </ul>
      )}

      {preview.revision && <RevisionCompare revision={preview.revision} bySubject={bySubject} />}

      {shortage && (
        <section className="shortage" aria-labelledby="shortage-title">
          <h2 id="shortage-title" className="planner__h2">
            <Mark variant="underline" color="var(--color-pen-red)">{formatMinutes(shortage.totalMinutes)} 부족</Mark>
          </h2>
          <ul className="shortage__exams">
            {shortage.byExam
              .filter((e) => e.minutes > 0)
              .map((e) => (
                <li key={e.subjectId}>
                  {name(e.subjectId)} 시험({formatDateLabel(e.until)})까지 {formatMinutes(e.minutes)} 모자라요.
                </li>
              ))}
          </ul>
          <p className="planner__hint">몰래 줄이지 않아요. 뺄 항목을 고르거나, 공부 시간을 늘리거나, 그대로 저장할 수 있어요.</p>
          <fieldset className="shortage__candidates">
            <legend className="dp-field__label">빼기 후보 (덜 중요한 것부터)</legend>
            {shortage.candidates.map((c) => (
              <Checkbox
                key={keyOf(c)}
                checked={checked.has(keyOf(c))}
                onChange={() => toggle(keyOf(c))}
                label={`${name(c.subjectId)} ${c.title} · ${formatMinutes(c.minutes)}`}
              />
            ))}
          </fieldset>
          <div className="shortage__actions">
            <Button onClick={removeChecked} disabled={busy || checked.size === 0}>
              체크한 항목 빼고 다시 계산
            </Button>
            <Link to="/settings" className="dp-btn dp-btn--secondary">
              공부 시간 늘리기
            </Link>
            <Button variant="secondary" onClick={accept} disabled={busy}>
              그대로 저장
            </Button>
          </div>
        </section>
      )}

      {preview.revision && <h2 className="planner__h2">바뀐 뒤 전체 일정</h2>}
      {[...byDate].map(([date, items]) => {
        const day = preview.days.find((d) => d.date === date)
        return (
          <section key={date} aria-label={formatDateLabel(date)}>
            <h2 className="planner__h2">
              {formatDateLabel(date)}
              <span className="planner__day-sum">
                {formatMinutes(minutesOf(items))}
                {day && ` / 가용 ${formatMinutes(day.capacity)}`}
              </span>
            </h2>
            <ul className="task-list">
              {items.map((t, i) => (
                <PreviewItem key={i} task={t} subject={bySubject.get(t.subjectId)} />
              ))}
            </ul>
          </section>
        )
      })}

      {unplaced.length > 0 && (
        <section aria-label="배치 못 한 항목">
          <h2 className="planner__h2">배치 못 한 항목 · {formatMinutes(minutesOf(unplaced))}</h2>
          <ul className="task-list">
            {unplaced.map((t, i) => (
              <PreviewItem key={i} task={t} subject={bySubject.get(t.subjectId)} />
            ))}
          </ul>
        </section>
      )}

      {!shortage && (
        <Button className="planner__accept" onClick={accept} disabled={busy}>
          {preview.revision ? '이대로 바꾸기' : '이대로 저장'}
        </Button>
      )}
      {preview.revision && (
        <Link to="/planner" className="dp-btn dp-btn--secondary planner__keep">
          그대로 두기
        </Link>
      )}
    </main>
  )
}
