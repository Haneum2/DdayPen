// 메모(F4)와 메모별 분석(F5): 메모 작성 → 분석(서비스 AI / 내 AI에 물어보기 / 규칙) → 근거와 함께 확인·수정 → 범위 항목에 반영.
// 분석 결과는 확인하기 전에는 범위 항목·일정에 반영되지 않는다.
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../api/client.js'
import AiLimitDialog from '../../components/AiLimitDialog.jsx'
import { aiLimitOf } from '../../components/aiLimit.js'
import { MASKING_NOTICE, SENSITIVE_NOTICE, serviceAiNotice } from '../../components/aiNotice.js'
import { Dialog } from '../../components/pickers.jsx'
import { Button, Checkbox, ChoiceGroup, SubjectTag, TextInput } from '../../components/ui.jsx'
import AskMyAi from './AskMyAi.jsx'
import { IMPORTANCES, labelOf } from '../subjects/subjectForm.js'
import '../planner/planner.css'
import './notes.css'

const errorText = (e) => e.data?.message ?? '잠시 후 다시 시도해 주세요.'
const FORMATS = {
  MULTIPLE_CHOICE: '객관식',
  SHORT_ANSWER: '단답형',
  ESSAY: '서술형',
  CALCULATION: '계산',
  PROOF: '증명',
  UNSURE: '형태 확실하지 않음',
}
const STATUS = { NONE: '분석 전', ANALYZED: '확인 필요', CONFIRMED: '확인됨' }
const MODES = { AI: 'AI 분석', RULE: '규칙 분석', MY_AI: '내 AI' }
const TITLES = { AI: 'AI 분석 결과', RULE: '직접 입력', MY_AI: '내 AI 답' }
const CHECK_EVIDENCE = '근거 확인 필요: 메모에서 이 문장을 찾지 못했어요'

function EvidenceCheck({ show }) {
  return show ? <p className="analysis__check">{CHECK_EVIDENCE}</p> : null
}

/** 분석 결과 확인: 모든 범위 항목의 중요도를 정하고(제안값을 미리 채움), 새 항목을 고르거나 직접 더한다 */
function Review({ note, subject, onConfirmed, onClose }) {
  const analysis = note.analysis
  const suggestionOf = (id) => analysis.items.find((i) => i.scopeItemId === id)
  const [chosen, setChosen] = useState(() =>
    Object.fromEntries(subject.exam.scopeItems.map((i) => [i.id, suggestionOf(i.id)?.importance ?? i.importance])),
  )
  const [proposals, setProposals] = useState(() =>
    analysis.items
        .filter((i) => i.newName)
        .map((i, n) => ({ key: n, name: i.newName, importance: i.importance, add: !i.needsEvidenceCheck, item: i })),
  )
  const [manual, setManual] = useState([])
  const [manualName, setManualName] = useState('')
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(false)
  const isRule = note.analysisMode === 'RULE'

  async function confirm() {
    const items = subject.exam.scopeItems
      .filter((i) => chosen[i.id] !== i.importance)
      .map((i) => ({ scopeItemId: i.id, importance: chosen[i.id] }))
    const newItems = [
      ...proposals.filter((p) => p.add && p.name.trim()).map((p) => ({ name: p.name.trim(), importance: p.importance, fromAnalysis: true })),
      ...manual.map((m) => ({ name: m.name, importance: m.importance, fromAnalysis: false })),
    ]
    setBusy(true)
    try {
      const saved = await api(`/notes/${note.id}/confirm`, { method: 'POST', body: { items, newItems } })
      onConfirmed(saved)
    } catch (e) {
      setMessage({ error: true, text: errorText(e) })
      setBusy(false)
    }
  }

  return (
    <section className="analysis" aria-label="분석 결과 확인">
      <h3 className="planner__h2">{TITLES[note.analysisMode]} · 확인하고 반영해 주세요</h3>
      <p className="planner__hint">
        {isRule
          ? '규칙이 메모에서 찾은 제안을 미리 채웠어요. 범위와 중요도를 직접 정해 주세요.'
          : '메모의 근거 문장과 함께 보여 드려요. 확인하기 전에는 범위 항목과 일정이 바뀌지 않아요.'}
      </p>

      {analysis.questions.length > 0 && (
        <div className="analysis__questions" role="note" aria-label="확인이 필요한 점">
          <strong>확인이 필요해요</strong>
          <ul>
            {analysis.questions.map((q) => (
              <li key={q}>{q}</li>
            ))}
          </ul>
        </div>
      )}

      <ul className="analysis__list">
        {subject.exam.scopeItems.map((i) => {
          const s = suggestionOf(i.id)
          return (
            <li key={i.id} className={`analysis__item ${s ? 'analysis__item--suggested' : ''}`}>
              <ChoiceGroup
                legend={`${i.name} 중요도`}
                name={`imp-${note.id}-${i.id}`}
                options={IMPORTANCES}
                value={chosen[i.id]}
                onChange={(v) => setChosen({ ...chosen, [i.id]: v })}
                hint={s ? `지금 ${labelOf(IMPORTANCES, i.importance)} → 제안 ${labelOf(IMPORTANCES, s.importance)}` : `지금 ${labelOf(IMPORTANCES, i.importance)}`}
              />
              {s?.examFormat && <p className="analysis__format">출제 형태: {FORMATS[s.examFormat]}</p>}
              {s?.note && <p className="analysis__note">{s.note}</p>}
              <EvidenceCheck show={s?.needsEvidenceCheck} />
              {s && (
                <ul className="analysis__evidence" aria-label={`${i.name} 근거`}>
                  {s.evidence.map((e) => (
                    <li key={e}>“{e}”</li>
                  ))}
                </ul>
              )}
            </li>
          )
        })}
      </ul>

      {proposals.length > 0 && (
        <div className="analysis__new">
          <h4 className="analysis__h4">메모에 나온 새 범위 항목 ({note.analysisMode === 'MY_AI' ? '내 AI' : 'AI'} 제안)</h4>
          {proposals.map((p) => (
            <div key={p.key} className="analysis__item">
              <Checkbox
                checked={p.add}
                onChange={(e) => setProposals(proposals.map((x) => (x.key === p.key ? { ...x, add: e.target.checked } : x)))}
                label={`${p.name} 추가`}
              />
              <TextInput
                label="항목 이름"
                value={p.name}
                maxLength={50}
                onChange={(e) => setProposals(proposals.map((x) => (x.key === p.key ? { ...x, name: e.target.value } : x)))}
              />
              <ChoiceGroup
                legend={`${p.name} 중요도`}
                name={`new-${note.id}-${p.key}`}
                options={IMPORTANCES}
                value={p.importance}
                onChange={(v) => setProposals(proposals.map((x) => (x.key === p.key ? { ...x, importance: v } : x)))}
              />
              <EvidenceCheck show={p.item.needsEvidenceCheck} />
              <ul className="analysis__evidence">
                {p.item.evidence.map((e) => (
                  <li key={e}>“{e}”</li>
                ))}
              </ul>
            </div>
          ))}
        </div>
      )}

      <div className="analysis__new">
        <h4 className="analysis__h4">직접 범위 항목 추가</h4>
        {manual.map((m) => (
          <p key={m.name}>
            {m.name} · {labelOf(IMPORTANCES, m.importance)}{' '}
            <button type="button" className="note__link" onClick={() => setManual(manual.filter((x) => x.name !== m.name))}>
              빼기
            </button>
          </p>
        ))}
        <div className="analysis__add">
          <TextInput label="추가할 항목 이름" value={manualName} maxLength={50} onChange={(e) => setManualName(e.target.value)} />
          <Button
            variant="secondary"
            disabled={!manualName.trim()}
            onClick={() => {
              setManual([...manual, { name: manualName.trim(), importance: 'NORMAL' }])
              setManualName('')
            }}
          >
            + 추가
          </Button>
        </div>
      </div>

      {analysis.cautions.length > 0 && (
        <div className="analysis__cautions" aria-label="주의사항">
          <h4 className="analysis__h4">주의사항</h4>
          <ul>
            {analysis.cautions.map((c) => (
              <li key={c.text}>
                {c.text} <span className="analysis__quote">— “{c.evidence[0]}”</span>
                {c.needsEvidenceCheck && <span className="analysis__check"> ({CHECK_EVIDENCE})</span>}
              </li>
            ))}
          </ul>
        </div>
      )}

      {message && (
        <p role="alert" className="subjects__error">
          {message.text}
        </p>
      )}
      <div className="notes__actions">
        <Button onClick={confirm} disabled={busy}>
          확인하고 범위 항목에 반영
        </Button>
        <Button variant="secondary" onClick={onClose}>
          나중에
        </Button>
      </div>
    </section>
  )
}

function NoteItem({ note, ownKey, serviceReady, busy, onSave, onDelete, onAnalyze, onAskMyAi, onOpen }) {
  const [editing, setEditing] = useState(false)
  const [text, setText] = useState(note.content)
  if (editing) {
    return (
      <li className="note">
        <TextInput label="메모 고치기" multiline value={text} maxLength={2000} onChange={(e) => setText(e.target.value)} />
        <p className="planner__hint">고치면 이 메모의 분석 결과는 지워져요.</p>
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
    <li className="note" aria-label={`메모: ${note.content.slice(0, 20)}`}>
      <p className="note__text">{note.content}</p>
      <p className="note__status">
        <span className={`note__badge note__badge--${note.analysisStatus.toLowerCase()}`}>{STATUS[note.analysisStatus]}</span>
        {note.analysisMode && <span>{MODES[note.analysisMode]}</span>}
      </p>
      <div className="note__tools">
        {note.analysisStatus === 'NONE' ? (
          <div className="note__choices" role="group" aria-label="분석 방법">
            {(ownKey || serviceReady) && (
              <Button onClick={() => onAnalyze(note, 'AI')} disabled={busy}>
                {ownKey ? '본인 키 AI로 분석' : '서비스 AI로 분석'}
              </Button>
            )}
            <Button variant={ownKey || serviceReady ? 'secondary' : 'primary'} onClick={() => onAskMyAi(note)} disabled={busy}>
              내 AI에 물어보기
            </Button>
            <Button variant="secondary" onClick={() => onAnalyze(note, 'RULE')} disabled={busy}>
              규칙으로 분석
            </Button>
          </div>
        ) : (
          <Button variant="secondary" onClick={() => onOpen(note)}>
            {note.analysisStatus === 'ANALYZED' ? '결과 확인하기' : '결과 다시 보기'}
          </Button>
        )}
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

export default function NotesPage() {
  const [subjects, setSubjects] = useState(null)
  const [aiStatus, setAiStatus] = useState(null)
  const [selectedId, setSelectedId] = useState(null)
  const [notes, setNotes] = useState([])
  const [draft, setDraft] = useState('')
  const [error, setError] = useState(null)
  const [notice, setNotice] = useState(null)
  const [reviewId, setReviewId] = useState(null)
  const [askId, setAskId] = useState(null)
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

  const replaceNote = (saved) => setNotes((list) => list.map((n) => (n.id === saved.id ? saved : n)))
  const select = (id) => {
    setSelectedId(id)
    setReviewId(null)
    setAskId(null)
    setError(null)
    setNotice(null)
  }

  async function add(e) {
    e.preventDefault()
    if (!draft.trim()) return
    try {
      const saved = await api(`/subjects/${subject.id}/notes`, { method: 'POST', body: { content: draft } })
      setNotes([...notes, saved])
      setDraft('')
    } catch (err) {
      setError(errorText(err))
    }
  }

  async function save(id, content) {
    try {
      replaceNote(await api(`/notes/${id}`, { method: 'PUT', body: { content } }))
      if (reviewId === id) setReviewId(null)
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
      if (reviewId === note.id) setReviewId(null)
    } catch (err) {
      setError(errorText(err))
    }
  }

  async function analyze(note, mode) {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      replaceNote(await api(`/notes/${note.id}/analyze`, { method: 'POST', body: { mode } }))
      setAskId(null)
      setReviewId(note.id)
    } catch (err) {
      const l = aiLimitOf(err)
      if (l) setLimit({ ...l, noteId: note.id })
      else setError(errorText(err))
    } finally {
      setBusy(false)
    }
  }

  async function confirmed(saved) {
    replaceNote(saved)
    setReviewId(null)
    const fresh = await api(`/subjects/${subject.id}`).catch(() => null)
    if (fresh) setSubjects((list) => list.map((s) => (s.id === fresh.id ? fresh : s)))
    setNotice('범위 항목에 반영했어요. 플래너에서 "다시 만들기"를 누르면 일정에 적용돼요.')
  }

  function askMyAi(note) {
    setError(null)
    setNotice(null)
    setReviewId(null)
    setAskId(note.id)
  }

  function imported(saved) {
    replaceNote(saved)
    setAskId(null)
    setReviewId(saved.id)
  }

  const ownKey = aiStatus?.ownKey
  // 서비스 AI는 켜져 있고 오늘 메모 분석 한도가 남았을 때만 고를 수 있다
  const memoUsage = aiStatus?.usage?.find((u) => u.feature === 'MEMO_ANALYSIS')
  const serviceReady = Boolean(aiStatus?.serviceAvailable && (!memoUsage || memoUsage.used < memoUsage.limit))
  const asking = notes.find((n) => n.id === askId)
  const scopeItems = subject.exam?.scopeItems ?? []
  const reviewing = notes.find((n) => n.id === reviewId && n.analysis)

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

      {!ownKey && (
        <ul className="notes__notice" aria-label="AI 안내">
          <li>{serviceAiNotice(aiStatus?.serviceProvider)}</li>
          <li>{MASKING_NOTICE}</li>
          <li>
            {SENSITIVE_NOTICE} <Link to="/settings#ai">AI 연동 설정 ›</Link>
          </li>
        </ul>
      )}
      {scopeItems.length === 0 && (
        <p className="planner__hint">
          분석하려면 시험 범위를 항목으로 나눠야 해요. <Link to={`/subjects/${subject.id}/edit`}>범위 항목 나누기 ›</Link>
        </p>
      )}
      {error && (
        <p role="alert" className="subjects__error">
          {error}
        </p>
      )}
      {notice && (
        <p role="status" className="planner__notice">
          {notice}
        </p>
      )}

      <section aria-label={`${subject.name} 메모`}>
        <h2 className="planner__h2">교수님·선생님 말씀</h2>
        {notes.length === 0 && <p className="planner__hint">아직 메모가 없어요. 수업에서 강조한 내용을 적어 두세요.</p>}
        <ul className="notes__list">
          {notes.map((n) => (
            <NoteItem
              key={n.id}
              note={n}
              ownKey={ownKey}
              serviceReady={serviceReady}
              busy={busy || scopeItems.length === 0}
              onSave={save}
              onDelete={setToDelete}
              onAnalyze={analyze}
              onAskMyAi={askMyAi}
              onOpen={(note) => setReviewId(note.id)}
            />
          ))}
        </ul>
        {asking && scopeItems.length > 0 && (
          <AskMyAi key={asking.id} note={asking} onImported={imported} onClose={() => setAskId(null)} />
        )}
        {reviewing && scopeItems.length > 0 && (
          <Review
            key={`${reviewing.id}-${reviewing.analyzedAt}`}
            note={reviewing}
            subject={subject}
            onConfirmed={confirmed}
            onClose={() => setReviewId(null)}
          />
        )}
        <form onSubmit={add} noValidate>
          <TextInput
            label="새 메모"
            multiline
            value={draft}
            maxLength={2000}
            onChange={(e) => setDraft(e.target.value)}
            placeholder="예: 3장은 서술형으로 꼭 나온다고 하심. 5장은 이번 시험 범위 아님."
          />
          <Button type="submit" variant="secondary" disabled={!draft.trim()}>
            메모 추가
          </Button>
        </form>
      </section>

      <AiLimitDialog
        limit={limit}
        onClose={() => setLimit(null)}
        onAskMyAi={() => {
          const note = notes.find((n) => n.id === limit?.noteId)
          if (note) askMyAi(note)
        }}
        onContinueWithoutAi={() => {
          const note = notes.find((n) => n.id === limit?.noteId)
          if (note) analyze(note, 'RULE') // 한도·예산 소진: 사용자가 범위·중요도를 직접 정하는 화면으로
        }}
      />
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
        <p>지운 메모는 되돌릴 수 없어요. 이미 반영한 범위 항목은 그대로예요.</p>
      </Dialog>
    </main>
  )
}
