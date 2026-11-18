// 메모(F4)와 분석(F5의 첫 형태): 과목별 메모 → AI 또는 규칙으로 분석 → 사용자가 확인해 범위 항목 중요도에 반영.
// 분석 결과는 확인하기 전에는 어디에도 반영되지 않는다.
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../api/client.js'
import AiLimitDialog from '../../components/AiLimitDialog.jsx'
import { aiLimitOf } from '../../components/aiLimit.js'
import { MASKING_NOTICE, SENSITIVE_NOTICE, SERVICE_AI_NOTICE } from '../../components/aiNotice.js'
import { Dialog } from '../../components/pickers.jsx'
import { Button, Checkbox, ChoiceGroup, SubjectTag, TextInput } from '../../components/ui.jsx'
import { IMPORTANCES, labelOf } from '../subjects/subjectForm.js'
import '../planner/planner.css'
import './notes.css'

const errorText = (e) => e.data?.message ?? '잠시 후 다시 시도해 주세요.'
const MODE_LABEL = { AI: 'AI 분석', RULE: '규칙 분석' }

function NoteItem({ note, onSave, onDelete }) {
  const [editing, setEditing] = useState(false)
  const [text, setText] = useState(note.content)
  if (editing) {
    return (
      <li className="note">
        <TextInput label="메모 고치기" multiline value={text} maxLength={2000} onChange={(e) => setText(e.target.value)} />
        <div className="note__tools">
          <Button
            onClick={async () => {
              if (await onSave(note.id, text)) setEditing(false)
            }}
          >
            저장
          </Button>
          <Button variant="secondary" onClick={() => setEditing(false)}>
            취소
          </Button>
        </div>
      </li>
    )
  }
  return (
    <li className="note">
      <p className="note__text">{note.content}</p>
      <div className="note__tools">
        <button type="button" className="note__link" onClick={() => setEditing(true)}>
          고치기
        </button>
        <button type="button" className="note__link" onClick={() => onDelete(note)}>
          지우기
        </button>
      </div>
    </li>
  )
}

/** 분석 결과 확인: 항목마다 반영 여부와 중요도를 고른 뒤 범위 항목에 반영 */
function AnalysisReview({ analysis, subject, onApplied }) {
  const [rows, setRows] = useState(() =>
    analysis.findings.map((f) => ({ ...f, apply: f.importance !== f.currentImportance, chosen: f.importance })),
  )
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(false)
  const update = (id, patch) => setRows(rows.map((r) => (r.scopeItemId === id ? { ...r, ...patch } : r)))

  async function apply() {
    const chosen = new Map(rows.filter((r) => r.apply).map((r) => [r.scopeItemId, r.chosen]))
    const items = subject.exam.scopeItems.map((i) => {
      const next = chosen.get(i.id)
      const changed = next && next !== i.importance
      return { id: i.id, name: i.name, importance: changed ? next : i.importance, volume: i.volume, source: changed ? analysis.mode : i.source }
    })
    setBusy(true)
    try {
      const saved = await api(`/subjects/${subject.id}/scope-items`, { method: 'PUT', body: { items } })
      setMessage({ text: '범위 항목에 반영했어요. 플래너에서 "다시 만들기"를 누르면 일정에 적용돼요.' })
      onApplied(saved)
    } catch (e) {
      setMessage({ error: true, text: errorText(e) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="analysis" aria-label="분석 결과">
      <h3 className="planner__h2">{MODE_LABEL[analysis.mode]} 결과 · 확인하고 반영해 주세요</h3>
      {rows.length === 0 && <p className="planner__hint">메모에서 범위 항목 이름을 찾지 못했어요.</p>}
      <ul className="analysis__list">
        {rows.map((r) => (
          <li key={r.scopeItemId} className="analysis__item">
            <Checkbox
              checked={r.apply}
              onChange={(e) => update(r.scopeItemId, { apply: e.target.checked })}
              label={`${r.name}: 지금 ${labelOf(IMPORTANCES, r.currentImportance)} → 제안 ${labelOf(IMPORTANCES, r.importance)}`}
            />
            <ChoiceGroup
              legend={`${r.name} 중요도`}
              name={`imp-${r.scopeItemId}`}
              options={IMPORTANCES}
              value={r.chosen}
              onChange={(v) => update(r.scopeItemId, { chosen: v, apply: true })}
            />
            {r.note && <p className="analysis__note">{r.note}</p>}
            <ul className="analysis__evidence" aria-label={`${r.name} 근거`}>
              {r.evidence.map((e) => (
                <li key={e}>“{e}”</li>
              ))}
            </ul>
          </li>
        ))}
      </ul>
      {analysis.unlinked.length > 0 && (
        <div className="analysis__unlinked">
          <p className="planner__hint">강조했지만 범위 항목에 없는 내용이에요. 필요하면 과목 화면에서 항목을 추가해 주세요.</p>
          <ul>
            {analysis.unlinked.map((s) => (
              <li key={s}>“{s}”</li>
            ))}
          </ul>
        </div>
      )}
      {message && (
        <p role={message.error ? 'alert' : 'status'} className="planner__notice">
          {message.text}
        </p>
      )}
      {rows.length > 0 && (
        <Button onClick={apply} disabled={busy || !rows.some((r) => r.apply)}>
          확인하고 범위 항목에 반영
        </Button>
      )}
    </section>
  )
}

export default function NotesPage() {
  const [subjects, setSubjects] = useState(null)
  const [aiStatus, setAiStatus] = useState(null)
  const [selectedId, setSelectedId] = useState(null)
  const [notes, setNotes] = useState([])
  const [draft, setDraft] = useState('')
  const [error, setError] = useState(null)
  const [analysis, setAnalysis] = useState(null)
  const [limit, setLimit] = useState(null)
  const [busy, setBusy] = useState(false)
  const [toDelete, setToDelete] = useState(null)

  useEffect(() => {
    api('/subjects').then(setSubjects, (e) => setError(errorText(e)))
    api('/ai/status').then(setAiStatus, () => setAiStatus(null))
  }, [])

  const subject = (subjects ?? []).find((s) => s.id === selectedId) ?? (subjects ?? [])[0]

  const subjectId = subject?.id
  const loadNotes = useCallback((id) => api(`/subjects/${id}/notes`).then(setNotes, (e) => setError(errorText(e))), [])
  useEffect(() => {
    if (subjectId) loadNotes(subjectId)
  }, [subjectId, loadNotes])

  if (!subjects) {
    return (
      <main className="dp-page">
        <h1 className="dp-title">메모</h1>
        {error ? <p role="alert">{error}</p> : <p>불러오는 중…</p>}
      </main>
    )
  }
  if (!subject) {
    return (
      <main className="dp-page">
        <h1 className="dp-title">메모</h1>
        <p className="planner__empty">
          먼저 <Link to="/subjects/new">과목을 추가해 주세요 ›</Link>
        </p>
      </main>
    )
  }

  const select = (id) => {
    setSelectedId(id)
    setAnalysis(null)
    setError(null)
  }

  async function add(e) {
    e.preventDefault()
    if (!draft.trim()) return
    try {
      const saved = await api(`/subjects/${subject.id}/notes`, { method: 'POST', body: { content: draft } })
      setNotes([...notes, saved])
      setDraft('')
      setAnalysis(null)
    } catch (err) {
      setError(errorText(err))
    }
  }

  async function save(id, content) {
    try {
      const saved = await api(`/notes/${id}`, { method: 'PUT', body: { content } })
      setNotes(notes.map((n) => (n.id === id ? saved : n)))
      setAnalysis(null)
      return true
    } catch (err) {
      setError(errorText(err))
      return false
    }
  }

  async function remove() {
    const note = toDelete
    setToDelete(null)
    try {
      await api(`/notes/${note.id}`, { method: 'DELETE' })
      setNotes(notes.filter((n) => n.id !== note.id))
      setAnalysis(null)
    } catch (err) {
      setError(errorText(err))
    }
  }

  async function analyze(mode) {
    setBusy(true)
    setError(null)
    setAnalysis(null)
    try {
      setAnalysis(await api(`/subjects/${subject.id}/notes/analyze`, { method: 'POST', body: { mode } }))
    } catch (err) {
      const l = aiLimitOf(err)
      if (l) setLimit(l)
      else setError(errorText(err))
    } finally {
      setBusy(false)
    }
  }

  const ownKey = aiStatus?.ownKey
  const scopeItems = subject.exam?.scopeItems ?? []

  return (
    <main className="dp-page notes">
      <h1 className="dp-title">메모</h1>
      <div className="subject-tabs" role="group" aria-label="과목">
        {subjects.map((s) => (
          <button key={s.id} type="button" className="subject-tabs__tab" aria-pressed={s.id === subject.id} onClick={() => select(s.id)}>
            <SubjectTag name={s.name} color={s.color} />
          </button>
        ))}
      </div>

      <section aria-label={`${subject.name} 메모`}>
        <h2 className="planner__h2">교수님·선생님 말씀</h2>
        {notes.length === 0 && <p className="planner__hint">아직 메모가 없어요. 수업에서 강조한 내용을 적어 두세요.</p>}
        <ul className="notes__list">
          {notes.map((n) => (
            <NoteItem key={n.id} note={n} onSave={save} onDelete={setToDelete} />
          ))}
        </ul>
        <form onSubmit={add} noValidate>
          <TextInput
            label="새 메모"
            multiline
            value={draft}
            maxLength={2000}
            onChange={(e) => setDraft(e.target.value)}
            placeholder="예: 3장은 꼭 나온다고 하심. 5장은 이번 시험 범위 아님."
          />
          <Button type="submit" variant="secondary" disabled={!draft.trim()}>
            메모 추가
          </Button>
        </form>
      </section>

      <section className="notes__analyze" aria-label="메모 분석">
        <h2 className="planner__h2">메모 분석</h2>
        {scopeItems.length === 0 ? (
          <p className="planner__hint">
            분석하려면 시험 범위를 항목으로 나눠야 해요. <Link to={`/subjects/${subject.id}/edit`}>범위 항목 나누기 ›</Link>
          </p>
        ) : (
          <>
            {!ownKey && (
              <ul className="notes__notice" aria-label="AI 안내">
                <li>{SERVICE_AI_NOTICE}</li>
                <li>{MASKING_NOTICE}</li>
                <li>
                  {SENSITIVE_NOTICE} <Link to="/settings#ai">본인 AI 연동하기 ›</Link>
                </li>
              </ul>
            )}
            <div className="notes__actions">
              <Button onClick={() => analyze('AI')} disabled={busy || notes.length === 0}>
                {ownKey ? '본인 AI로 분석' : 'AI로 분석'}
              </Button>
              <Button variant="secondary" onClick={() => analyze('RULE')} disabled={busy || notes.length === 0}>
                AI 없이 규칙으로 분석
              </Button>
            </div>
          </>
        )}
        {error && (
          <p role="alert" className="subjects__error">
            {error}
          </p>
        )}
        {analysis && (
          <AnalysisReview
            key={`${analysis.mode}-${subject.id}`}
            analysis={analysis}
            subject={subject}
            onApplied={(saved) => setSubjects(subjects.map((s) => (s.id === saved.id ? saved : s)))}
          />
        )}
      </section>

      <AiLimitDialog limit={limit} onClose={() => setLimit(null)} onContinueWithoutAi={() => analyze('RULE')} />
      <Dialog
        open={Boolean(toDelete)}
        title="메모를 지울까요?"
        onClose={() => setToDelete(null)}
        actions={
          <>
            <Button variant="secondary" onClick={() => setToDelete(null)}>
              취소
            </Button>
            <Button onClick={remove}>지우기</Button>
          </>
        }
      >
        <p>지운 메모는 되돌릴 수 없어요.</p>
      </Dialog>
    </main>
  )
}
