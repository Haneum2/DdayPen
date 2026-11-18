// "내 AI에 물어보기": 1. 프롬프트 복사 → 2. AI 앱에 붙여 넣고 답 전체 복사 → 3. 여기에 붙여 넣기.
// 서비스 AI를 부르지 않아 무료 한도·비용과 무관하다. 붙여 넣은 답은 서버가 모두 검증하고, 화면에는 글자로만 보여 준다(HTML로 넣지 않음).
import { useCallback, useEffect, useState } from 'react'
import { api } from '../../api/client.js'
import { MASKING_NOTICE, MY_AI_NOTICE } from '../../components/aiNotice.js'
import { Button, TextInput } from '../../components/ui.jsx'
import { AI_APPS, openTarget } from './aiApps.js'

const TIPS = {
  PASTE_NO_JSON: 'AI 답의 코드 블록 전체를 복사해 주세요. 코드 블록 오른쪽 위의 "복사" 버튼을 쓰면 편해요.',
  PASTE_BAD_JSON: '답이 중간에 잘린 것 같아요. 코드 블록 전체를 처음부터 끝까지 복사해 주세요.',
  PASTE_INVALID: 'AI에게 "같은 형식의 JSON 코드 블록 하나로 다시 답해 줘"라고 한 뒤 새 답을 붙여 넣어 보세요.',
  PASTE_TOO_LONG: '설명은 빼고 JSON 코드 블록만 복사해 주세요.',
}
const NEEDS_NEW_PROMPT = ['EXCHANGE_NOT_FOUND', 'EXCHANGE_OTHER_TARGET', 'EXCHANGE_USED', 'EXCHANGE_EXPIRED', 'EXCHANGE_STALE']
const PROMPT_BOX = 'my-ai-prompt'

/** 클립보드에 복사. 못 쓰면 false(글상자를 길게 눌러 복사하도록 안내) */
async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    return false
  }
}

export default function AskMyAi({ note, onImported, onClose }) {
  const [issued, setIssued] = useState(null)
  const [copy, setCopy] = useState(null) // 'ok' | 'fail' | 앱 이름
  const [answer, setAnswer] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const fetchPrompt = useCallback(
    () =>
      api(`/notes/${note.id}/exchange`, { method: 'POST' }).then(setIssued, (e) =>
        setError({ message: e.data?.message ?? '프롬프트를 만들지 못했어요. 잠시 후 다시 해 주세요.' }),
      ),
    [note.id],
  )
  useEffect(() => {
    fetchPrompt()
  }, [fetchPrompt])

  function issue() {
    setIssued(null)
    setCopy(null)
    setError(null)
    fetchPrompt()
  }

  function selectPromptBox() {
    const box = document.getElementById(PROMPT_BOX)
    box?.focus()
    box?.select()
  }

  async function copyPrompt() {
    const ok = await copyText(issued.prompt)
    setCopy(ok ? 'ok' : 'fail')
    if (!ok) selectPromptBox()
  }

  function openApp(app) {
    const target = openTarget(app, issued.prompt)
    // 창은 누른 순간 바로 연다(기다렸다 열면 팝업 차단에 걸린다). 채우지 못하는 앱은 복사해 둔다
    window.open(target.url, '_blank', 'noopener')
    if (target.prefilled) return setCopy(`${app.name}:prefilled`)
    copyText(issued.prompt).then((ok) => {
      setCopy(ok ? `${app.name}:copied` : 'fail')
      if (!ok) selectPromptBox()
    })
  }

  async function importAnswer() {
    setBusy(true)
    setError(null)
    try {
      onImported(await api(`/notes/${note.id}/exchange/import`, { method: 'POST', body: { text: answer } }))
    } catch (e) {
      setError({
        code: e.data?.code,
        message: e.data?.message ?? '가져오지 못했어요. 잠시 후 다시 해 주세요.',
        problems: Array.isArray(e.data?.problems) ? e.data.problems : [],
      })
    } finally {
      setBusy(false)
    }
  }

  const [appName, appState] = (copy ?? '').split(':')
  return (
    <section className="analysis my-ai" aria-label="내 AI에 물어보기">
      <h3 className="planner__h2">내 AI에 물어보기</h3>
      <p className="planner__hint">평소 쓰는 AI 채팅 앱에 물어보고 답을 붙여 넣어요. 무료 AI 한도를 쓰지 않아요.</p>
      <ul className="notes__notice" aria-label="개인정보 안내">
        <li>
          <strong>{MY_AI_NOTICE}</strong>
        </li>
        <li>{MASKING_NOTICE}</li>
      </ul>

      <ol className="my-ai__steps">
        <li>
          <h4 className="analysis__h4">1. 프롬프트 복사</h4>
          {!issued && !error && <p>프롬프트를 만드는 중…</p>}
          {issued && (
            <>
              <textarea
                id={PROMPT_BOX}
                className="my-ai__prompt"
                aria-label="보낼 프롬프트"
                readOnly
                rows={6}
                value={issued.prompt}
                onFocus={(e) => e.target.select()}
              />
              <Button onClick={copyPrompt}>{copy === 'ok' ? '복사했어요 ✓' : '프롬프트 복사'}</Button>
              {copy === 'fail' && (
                <p role="alert" className="subjects__error">
                  클립보드를 쓸 수 없어요. 위 글상자를 길게 눌러 전체 선택한 뒤 복사해 주세요.
                </p>
              )}
            </>
          )}
        </li>
        <li>
          <h4 className="analysis__h4">2. AI 앱에 붙여 넣고 답 전체 복사</h4>
          <div className="my-ai__apps">
            {AI_APPS.map((app) => (
              <Button key={app.id} variant="secondary" disabled={!issued} onClick={() => openApp(app)}>
                {app.name} 열기
              </Button>
            ))}
          </div>
          {appState === 'prefilled' && <p role="status">{appName}에 프롬프트를 채워 열었어요. 보내기를 눌러 주세요.</p>}
          {appState === 'copied' && <p role="status">프롬프트를 복사했어요. {appName} 입력칸에 붙여 넣어 보내 주세요.</p>}
          <p className="planner__hint">답이 오면 코드 블록 전체를 복사해요(코드 블록의 "복사" 버튼).</p>
        </li>
        <li>
          <h4 className="analysis__h4">3. 여기에 붙여 넣기</h4>
          <TextInput
            label="AI 답 붙여 넣기"
            multiline
            rows={6}
            value={answer}
            maxLength={20000}
            onChange={(e) => setAnswer(e.target.value)}
            placeholder={'```json\n{ "requestId": "DP-…", "items": [ … ] }\n```'}
          />
        </li>
      </ol>

      {error && (
        <div role="alert" className="my-ai__error">
          <p className="subjects__error">{error.message}</p>
          {error.problems?.length > 0 && (
            <ul aria-label="고칠 곳">
              {error.problems.map((p, i) => (
                <li key={i}>
                  <code>{p.path}</code> {p.message}
                </li>
              ))}
            </ul>
          )}
          {TIPS[error.code] && <p>{TIPS[error.code]}</p>}
          {NEEDS_NEW_PROMPT.includes(error.code) && (
            <Button variant="secondary" onClick={issue}>
              프롬프트 새로 만들기
            </Button>
          )}
        </div>
      )}
      <div className="notes__actions">
        <Button onClick={importAnswer} disabled={busy || !issued || !answer.trim()}>
          가져오기
        </Button>
        <Button variant="secondary" onClick={onClose}>
          닫기
        </Button>
      </div>
    </section>
  )
}
