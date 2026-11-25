// 과목 탭: 과목 목록(D-day), 과목·시험 등록·수정·삭제
import { useEffect, useId, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api } from '../../api/client.js'
import { formatDateLabel, formatTimeLabel } from '../../components/datetime.js'
import { daysUntil, todayString } from '../../components/dday.js'
import { DateField, Dialog, TimeField } from '../../components/pickers.jsx'
import { Button, ChoiceGroup, DdayStamp, Mark, SubjectTag, TextInput } from '../../components/ui.jsx'
import {
  COLORS,
  EXAM_FORMATS,
  IMPORTANCES,
  LEVELS,
  VOLUMES,
  WEIGHTS,
  emptyForm,
  fromSubject,
  labelOf,
  newScopeItem,
  splitScope,
  toRequest,
  validate,
} from './subjectForm.js'
import { ProgressBar } from '../planner/PlannerPages.jsx'
import './subjects.css'

const errorMessage = (e) => e.data?.message ?? '잠시 후 다시 시도해 주세요.'

function formatExamDate(exam) {
  const date = formatDateLabel(exam.date)
  return exam.time ? `${date} ${formatTimeLabel(exam.time)}` : date
}

function SubjectCard({ subject, tasks }) {
  const { exam } = subject
  return (
    <li className="subject-card">
      <Link to={`/subjects/${subject.id}/edit`} className="subject-card__link" aria-label={`${subject.name} 수정`}>
        <div className="subject-card__top">
          <SubjectTag name={subject.name} color={subject.color} />
          {exam && <DdayStamp days={daysUntil(exam.date)} size="sm" />}
        </div>
        {exam ? (
          <dl className="subject-card__info">
            <dt>시험</dt>
            <dd>{formatExamDate(exam)}</dd>
            {exam.scope && (
              <>
                <dt>범위</dt>
                <dd>{exam.scope}</dd>
              </>
            )}
            <dt>비중</dt>
            <dd>{exam.weight === 'HIGH' ? <Mark>{labelOf(WEIGHTS, exam.weight)}</Mark> : labelOf(WEIGHTS, exam.weight)}</dd>
          </dl>
        ) : (
          <p className="subject-card__empty">시험 정보를 아직 안 넣었어요.</p>
        )}
        {tasks.length > 0 && <ProgressBar tasks={tasks} label="진도" />}
        <p className="subject-card__meta">
          {labelOf(EXAM_FORMATS, subject.examFormat)} · 난이도 {subject.difficulty} · 학습량 {subject.studyAmount}
        </p>
      </Link>
    </li>
  )
}

const SOURCE_LABELS = { AI: ' (AI 분석)', RULE: ' (규칙 분석)', MY_AI: ' (내 AI)' }

/** 범위 항목: 일정 계산 단위. 범위 텍스트에서 나눠 만들고 중요도·분량·순서를 고른다. */
function ScopeItemsEditor({ items, scope, onChange, error }) {
  const headingId = useId()
  const update = (key, patch) => onChange(items.map((i) => (i.key === key ? { ...i, ...patch } : i)))
  const move = (index, delta) => {
    const next = [...items]
    const [item] = next.splice(index, 1)
    next.splice(index + delta, 0, item)
    onChange(next)
  }
  const fromScope = () => {
    const have = new Set(items.map((i) => i.name.trim()))
    onChange([...items, ...splitScope(scope).filter((n) => !have.has(n)).map((n) => newScopeItem(n))])
  }

  return (
    <section className="scope-items" aria-labelledby={headingId}>
      <h3 id={headingId} className="scope-items__title">
        범위 항목
      </h3>
      <p className="scope-items__hint">
        일정은 이 항목으로 계산해요. 비워 두면 범위 전체를 한 덩어리로 봐요.
      </p>
      <div className="scope-items__actions">
        <Button variant="secondary" onClick={fromScope} disabled={!splitScope(scope).length}>
          범위 글에서 항목 만들기
        </Button>
        <Button variant="secondary" onClick={() => onChange([...items, newScopeItem()])}>
          + 항목 추가
        </Button>
      </div>
      {error && (
        <p role="alert" className="subjects__error">
          {error}
        </p>
      )}
      <ol className="scope-items__list">
        {items.map((item, i) => {
          const name = item.name.trim() || `항목 ${i + 1}`
          return (
            <li key={item.key} className="scope-item">
              <div className="scope-item__head">
                <TextInput
                  label={`항목 ${i + 1}${SOURCE_LABELS[item.source] ?? ''}`}
                  value={item.name}
                  onChange={(e) => update(item.key, { name: e.target.value })}
                  maxLength={50}
                  placeholder="예: 3장 트리"
                />
                <div className="scope-item__tools">
                  <button type="button" aria-label={`${name} 위로`} disabled={i === 0} onClick={() => move(i, -1)}>
                    ↑
                  </button>
                  <button
                    type="button"
                    aria-label={`${name} 아래로`}
                    disabled={i === items.length - 1}
                    onClick={() => move(i, 1)}
                  >
                    ↓
                  </button>
                  <button
                    type="button"
                    aria-label={`${name} 삭제`}
                    onClick={() => onChange(items.filter((x) => x.key !== item.key))}
                  >
                    ✕
                  </button>
                </div>
              </div>
              <ChoiceGroup
                legend="중요도"
                name={`importance-${item.key}`}
                options={IMPORTANCES}
                value={item.importance}
                onChange={(v) => update(item.key, { importance: v })}
              />
              <ChoiceGroup
                legend="분량"
                name={`volume-${item.key}`}
                options={VOLUMES}
                value={item.volume}
                onChange={(v) => update(item.key, { volume: v })}
              />
            </li>
          )
        })}
      </ol>
    </section>
  )
}

export function SubjectsPage() {
  const [subjects, setSubjects] = useState(null)
  const [error, setError] = useState(null)
  const [tasks, setTasks] = useState([])

  useEffect(() => {
    api('/subjects').then(setSubjects, (e) => setError(errorMessage(e)))
    api('/tasks').then(setTasks, () => {}) // 진도율은 없어도 목록은 보여 준다
  }, [])

  return (
    <main className="dp-page">
      <div className="subjects__head">
        <h1 className="dp-title">과목</h1>
        <Link to="/subjects/new" className="dp-btn dp-btn--primary">
          + 과목 추가
        </Link>
      </div>
      {error && <p role="alert">{error}</p>}
      {subjects === null && !error && <p>불러오는 중…</p>}
      {subjects?.length === 0 && <p className="subjects__empty">아직 과목이 없어요. 시험 볼 과목을 추가해 주세요.</p>}
      {subjects?.length > 0 && (
        <ul className="subjects__list">
          {subjects.map((s) => (
            <SubjectCard key={s.id} subject={s} tasks={tasks.filter((t) => t.subjectId === s.id)} />
          ))}
        </ul>
      )}
    </main>
  )
}

/** /subjects/new 와 /subjects/:id/edit 공용 */
export function SubjectFormPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [form, setForm] = useState(id ? null : emptyForm())
  const [originalDate, setOriginalDate] = useState('')
  const [errors, setErrors] = useState({})
  const [submitError, setSubmitError] = useState(null)
  const [busy, setBusy] = useState(false)
  const [subjectName, setSubjectName] = useState('') // 저장된 이름(삭제 팝업용)
  const [deleting, setDeleting] = useState(false)
  const [deleteError, setDeleteError] = useState(null)

  useEffect(() => {
    if (!id) return
    api(`/subjects/${id}`).then(
      (s) => {
        setForm(fromSubject(s))
        setSubjectName(s.name)
        setOriginalDate(s.exam?.date ?? '')
      },
      (e) => setSubmitError(errorMessage(e)),
    )
  }, [id])

  if (!form) {
    return <main className="dp-page">{submitError ? <p role="alert">{submitError}</p> : <p>불러오는 중…</p>}</main>
  }

  const set = (key) => (value) => {
    setForm({ ...form, [key]: value })
    setErrors({ ...errors, [key]: undefined })
  }
  const setText = (key) => (e) => set(key)(e.target.value)

  async function submit(e) {
    e.preventDefault()
    const next = validate(form, { today: todayString(), originalDate })
    setErrors(next)
    if (Object.keys(next).length) return
    setBusy(true)
    setSubmitError(null)
    try {
      await api(id ? `/subjects/${id}` : '/subjects', { method: id ? 'PUT' : 'POST', body: toRequest(form) })
      navigate('/subjects')
    } catch (err) {
      if (err.data?.code === 'EXAM_DATE_PAST') setErrors({ examDate: err.data.message })
      else if (err.data?.field) setErrors({ [err.data.field.replace('exam.', '')]: err.data.message })
      else setSubmitError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    setBusy(true)
    setDeleteError(null)
    try {
      await api(`/subjects/${id}`, { method: 'DELETE' })
      navigate('/subjects')
    } catch (err) {
      setDeleteError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  function closeDelete() {
    setDeleting(false)
    setDeleteError(null)
  }

  return (
    <main className="dp-page">
      <p className="subjects__back">
        <Link to="/subjects">← 과목 목록</Link>
      </p>
      <h1 className="dp-title">{id ? '과목 수정' : '과목 추가'}</h1>
      <form onSubmit={submit} noValidate>
        <TextInput label="과목명" value={form.name} onChange={setText('name')} maxLength={30} error={errors.name} />
        <ChoiceGroup
          legend="색"
          name="color"
          options={COLORS.map((c) => ({ value: c.value, label: <SubjectTag name={c.label} color={c.value} /> }))}
          value={form.color}
          onChange={set('color')}
          hint={form.color ? null : '고르지 않으면 안 쓴 색을 자동으로 골라요.'}
        />
        <ChoiceGroup legend="시험 형태" name="examFormat" options={EXAM_FORMATS} value={form.examFormat} onChange={set('examFormat')} />
        <ChoiceGroup
          legend="난이도"
          name="difficulty"
          options={LEVELS}
          value={form.difficulty}
          onChange={set('difficulty')}
          hint="1 쉬움 ~ 5 어려움"
        />
        <ChoiceGroup
          legend="학습량"
          name="studyAmount"
          options={LEVELS}
          value={form.studyAmount}
          onChange={set('studyAmount')}
          hint="지금까지 공부한 정도 · 1 거의 안 봄 ~ 5 충분히 봄"
        />

        <h2 className="dp-heading">시험 정보</h2>
        <div className="subjects__row">
          <DateField
            label="시험 날짜"
            min={todayString()}
            value={form.examDate}
            onChange={set('examDate')}
            clearable
            error={errors.examDate}
            hint="모르면 비워 두고 나중에 넣어도 돼요."
          />
          <TimeField label="시간 (선택)" value={form.examTime} onChange={set('examTime')} clearable />
        </div>
        <TextInput
          label="시험 범위"
          multiline
          value={form.scope}
          onChange={setText('scope')}
          maxLength={500}
          placeholder="예: 3~7장, 강의자료 4주차까지"
          error={errors.scope}
        />
        <ScopeItemsEditor
          items={form.scopeItems}
          scope={form.scope}
          onChange={set('scopeItems')}
          error={errors.scopeItems}
        />
        <ChoiceGroup legend="비중" name="weight" options={WEIGHTS} value={form.weight} onChange={set('weight')} hint="이 시험이 얼마나 중요한지" />

        {submitError && <p role="alert" className="subjects__error">{submitError}</p>}
        <Button type="submit" className="subjects__submit" disabled={busy}>
          저장
        </Button>
      </form>
      {id && (
        <>
          <Button variant="secondary" className="subjects__delete" onClick={() => setDeleting(true)}>
            과목 삭제
          </Button>
          <Dialog
            open={deleting}
            title="과목을 삭제할까요?"
            onClose={closeDelete}
            actions={
              <>
                <Button variant="secondary" onClick={closeDelete}>
                  취소
                </Button>
                <Button className="subjects__delete-confirm" onClick={remove} disabled={busy}>
                  삭제
                </Button>
              </>
            }
          >
            <p>
              <strong>{subjectName}</strong>의 시험·메모·일정(완료한 것 포함)이 모두 지워지고 되돌릴 수 없어요.
            </p>
            {deleteError && (
              <p role="alert" className="subjects__error">
                {deleteError}
              </p>
            )}
          </Dialog>
        </>
      )}
    </main>
  )
}
