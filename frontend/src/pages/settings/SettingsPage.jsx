// 설정: 닉네임 · 테마 · 학습자 설정 · AI 연동 · 계정 · 도움말을 박스로 나눠 보여 준다.
import { useEffect, useId, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { api } from '../../api/client.js'
import { MASKING_NOTICE, SENSITIVE_NOTICE, serviceAiNotice } from '../../components/aiNotice.js'
import { Dialog } from '../../components/pickers.jsx'
import { THEMES, getTheme, setTheme } from '../../components/theme.js'
import { Button, ChoiceGroup, TextInput } from '../../components/ui.jsx'
import { useSession } from '../../layout/session.js'
import './settings.css'

const DAYS = [
  ['mon', '월'],
  ['tue', '화'],
  ['wed', '수'],
  ['thu', '목'],
  ['fri', '금'],
  ['sat', '토'],
  ['sun', '일'],
]
const LEARNER_TYPES = [
  { value: 'UNIVERSITY', label: '대학생' },
  { value: 'SECONDARY', label: '중·고등학생' },
]
const labelOf = (value) => LEARNER_TYPES.find((t) => t.value === value)?.label

// 화면은 시간(0.5 단위), 서버는 분. 빈칸 = 아직 설정 안 함(null)
const toHours = (minutes) => (minutes == null ? '' : String(minutes / 60))
const toMinutes = (hours) => (hours === '' ? null : Math.round(Number(hours) * 60))
const validHours = (value) => value === '' || (Number.isFinite(Number(value)) && Number(value) >= 0 && Number(value) <= 24)

const errorText = (e) => e.data?.message ?? '잠시 후 다시 시도해 주세요.'

function Box({ title, children, anchor }) {
  const id = useId()
  return (
    <section className="settings-box" aria-labelledby={id} id={anchor}>
      <h2 id={id} className="settings-box__title">
        {title}
      </h2>
      {children}
    </section>
  )
}

function Status({ message }) {
  if (!message) return null
  return (
    <p role={message.error ? 'alert' : 'status'} className={`settings__msg ${message.error ? 'settings__msg--error' : ''}`}>
      {message.text}
    </p>
  )
}

// ---------- 닉네임 ----------
function NicknameBox() {
  const { me, refresh } = useSession()
  const [nickname, setNickname] = useState(me.nickname ?? me.loginId)
  const [message, setMessage] = useState(null)

  async function saveNickname(e) {
    e.preventDefault()
    if (!nickname.trim()) return setMessage({ error: true, text: '닉네임을 입력해 주세요.' })
    try {
      const a = await api('/account/nickname', { method: 'PUT', body: { nickname } })
      setNickname(a.nickname)
      await refresh() // 홈 인사말 등에 바로 반영
      setMessage({ text: '닉네임을 바꿨어요.' })
    } catch (err) {
      setMessage({ error: true, text: errorText(err) })
    }
  }

  return (
    <Box title="닉네임">
      <form onSubmit={saveNickname} noValidate className="settings-row">
        <TextInput
          label="닉네임"
          value={nickname}
          maxLength={12}
          onChange={(e) => {
            setNickname(e.target.value)
            setMessage(null)
          }}
          hint="홈에서 이 이름으로 불러 드려요 (12자까지)"
        />
        <Button type="submit" variant="secondary">
          저장
        </Button>
      </form>
      <Status message={message} />
    </Box>
  )
}

// ---------- 계정 ----------
function AccountBox() {
  const { setMe } = useSession()
  const navigate = useNavigate()
  const [account, setAccount] = useState(null)
  const [deleting, setDeleting] = useState(false)
  const [password, setPassword] = useState('')
  const [deleteError, setDeleteError] = useState(null)
  const [loadError, setLoadError] = useState(null)

  useEffect(() => {
    api('/account').then(setAccount, (err) => setLoadError(errorText(err)))
  }, [])

  async function logout() {
    await api('/auth/logout', { method: 'POST' })
    setMe(null)
    navigate('/login')
  }

  async function deleteAccount() {
    if (!password) return setDeleteError('비밀번호를 입력해 주세요.')
    try {
      await api('/account', { method: 'DELETE', body: { password } })
      setMe(null)
      navigate('/login', { replace: true })
    } catch (err) {
      setDeleteError(errorText(err))
    }
  }

  const closeDelete = () => {
    setDeleting(false)
    setPassword('')
    setDeleteError(null)
  }

  if (!account) return <Box title="계정">{loadError ? <Status message={{ error: true, text: loadError }} /> : '불러오는 중…'}</Box>

  return (
    <Box title="계정">
      <dl className="settings-info">
        <dt>아이디</dt>
        <dd>{account.loginId}</dd>
        <dt>이메일</dt>
        <dd>{account.email}</dd>
      </dl>
      <div className="settings-actions">
        <Button variant="secondary" onClick={logout}>
          로그아웃
        </Button>
        <Button variant="secondary" className="settings-danger" onClick={() => setDeleting(true)}>
          계정 삭제
        </Button>
      </div>

      <Dialog
        open={deleting}
        title="계정을 삭제할까요?"
        onClose={closeDelete}
        actions={
          <>
            <Button variant="secondary" onClick={closeDelete}>
              취소
            </Button>
            <Button className="settings-danger-fill" onClick={deleteAccount}>
              삭제
            </Button>
          </>
        }
      >
        <p className="settings__warn">과목·시험·일정이 모두 지워지고 되돌릴 수 없어요. 확인을 위해 비밀번호를 입력해 주세요.</p>
        <TextInput
          label="비밀번호"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => {
            setPassword(e.target.value)
            setDeleteError(null)
          }}
          error={deleteError}
        />
      </Dialog>
    </Box>
  )
}

// ---------- 테마 ----------
function ThemeBox() {
  const [theme, setThemeState] = useState(getTheme)
  return (
    <Box title="테마">
      <ChoiceGroup
        legend="화면 모드"
        name="theme"
        options={THEMES}
        value={theme}
        onChange={(t) => {
          setTheme(t)
          setThemeState(t)
        }}
        hint="이 기기에만 저장돼요."
      />
    </Box>
  )
}

// ---------- 학습자 설정 ----------
function LearnerBox() {
  const [profile, setProfile] = useState(null) // 서버에 저장된 값
  const [hours, setHours] = useState(null)
  const [picking, setPicking] = useState(null) // 팝업에서 고르는 중인 유형
  const [message, setMessage] = useState(null)
  const [submitted, setSubmitted] = useState(false) // 저장을 누른 뒤에만 칸별 오류 표시

  useEffect(() => {
    api('/profile').then(
      (p) => {
        setProfile(p)
        setHours(Object.fromEntries(DAYS.map(([key]) => [key, toHours(p.studyMinutes[key])])))
      },
      (err) => setMessage({ error: true, text: errorText(err) }),
    )
  }, [])

  if (!profile) return <Box title="학습자 설정">{message ? <Status message={message} /> : '불러오는 중…'}</Box>

  const saveProfile = async (next) => {
    const saved = await api('/profile', { method: 'PUT', body: next })
    setProfile(saved)
    return saved
  }

  async function confirmType() {
    try {
      // 유형만 바꾼다: 공부 시간은 저장된 값 그대로
      await saveProfile({ learnerType: picking, studyMinutes: profile.studyMinutes })
      setMessage({ text: `학습자 유형을 ${labelOf(picking)}(으)로 바꿨어요.` })
    } catch (err) {
      setMessage({ error: true, text: errorText(err) })
    }
    setPicking(null)
  }

  const invalidDays = DAYS.filter(([key]) => !validHours(hours[key])).map(([, label]) => label)

  async function saveHours(e) {
    e.preventDefault()
    setSubmitted(true)
    if (invalidDays.length) {
      return setMessage({ error: true, text: `${invalidDays.join('·')}요일 시간을 0~24 사이로 넣어 주세요.` })
    }
    try {
      const studyMinutes = Object.fromEntries(DAYS.map(([key]) => [key, toMinutes(hours[key])]))
      await saveProfile({ learnerType: profile.learnerType, studyMinutes })
      setMessage({ text: '공부 가능 시간을 저장했어요.' })
    } catch (err) {
      setMessage({ error: true, text: errorText(err) })
    }
  }

  return (
    <Box title="학습자 설정">
      <div className="settings-line">
        <span>
          학습자 유형 <strong>{labelOf(profile.learnerType)}</strong>
        </span>
        <Button variant="secondary" onClick={() => setPicking(profile.learnerType)} aria-haspopup="dialog">
          바꾸기
        </Button>
      </div>

      <form onSubmit={saveHours} noValidate>
        <h3 className="settings-sub">요일별 공부 가능 시간</h3>
        <p className="settings__help">
          수업·아르바이트를 빼고 실제로 공부할 수 있는 시간(시간 단위, 0.5 = 30분). 비워 두면 그날은 일정을 넣지 않아요.
        </p>
        <div className="settings-hours">
          {DAYS.map(([key, label]) => (
            <TextInput
              key={key}
              label={`${label}요일`}
              type="number"
              inputMode="decimal"
              min={0}
              max={24}
              step={0.5}
              value={hours[key]}
              onChange={(e) => {
                setHours({ ...hours, [key]: e.target.value })
                setMessage(null)
              }}
              error={submitted && !validHours(hours[key]) ? '0~24' : undefined}
            />
          ))}
        </div>
        <Button variant="secondary" onClick={() => setHours({ ...hours, tue: hours.mon, wed: hours.mon, thu: hours.mon, fri: hours.mon })}>
          화~금을 월요일과 같게
        </Button>
        <Button type="submit" className="settings-save">
          시간 저장
        </Button>
      </form>
      <Status message={message} />

      <Dialog
        open={picking !== null}
        title="학습자 유형"
        onClose={() => setPicking(null)}
        actions={
          <>
            <Button variant="secondary" onClick={() => setPicking(null)}>
              취소
            </Button>
            <Button onClick={confirmType}>확인</Button>
          </>
        }
      >
        <ChoiceGroup legend="어떤 시험을 준비하나요?" name="learnerType" options={LEARNER_TYPES} value={picking} onChange={setPicking} />
      </Dialog>
    </Box>
  )
}

// ---------- 도움말 ----------
// ---------- AI 연동 ----------
const FEATURE_LABELS = { MEMO_ANALYSIS: '메모 분석', TASK_PHRASING: '일정 문구' }
// 본인 키로 쓸 수 있는 공급자(서버 ownKeyProviders와 같은 값). where: 키를 만드는 곳
const OWN_KEY_PROVIDERS = {
  ANTHROPIC: { label: 'Claude', company: 'Anthropic', where: 'Anthropic Console(console.anthropic.com)' },
  GEMINI: { label: 'Gemini', company: 'Google', where: 'Google AI Studio(aistudio.google.com)' },
  OPENAI: { label: 'GPT', company: 'OpenAI', where: 'OpenAI Platform(platform.openai.com)' },
}

function AiBox() {
  const [status, setStatus] = useState(null)
  const [apiKey, setApiKey] = useState('')
  const [provider, setProvider] = useState('ANTHROPIC')
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)

  useEffect(() => {
    api('/ai/status').then(setStatus, (e) => setMessage({ error: true, text: errorText(e) }))
  }, [])

  async function register(e) {
    e.preventDefault()
    if (!apiKey.trim()) return setMessage({ error: true, text: 'API 키를 붙여 넣어 주세요.' })
    setBusy(true)
    setMessage({ text: '키를 확인하고 있어요…' })
    try {
      setStatus(await api('/ai/key', { method: 'PUT', body: { provider, apiKey: apiKey.trim() } }))
      setApiKey('') // 화면에도 키 원문을 남기지 않는다
      setMessage({ text: '연동했어요. 이제 AI 기능은 본인 키로 쓰고, 무료 한도는 적용되지 않아요.' })
    } catch (err) {
      setMessage({ error: true, text: errorText(err) })
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    setConfirmDelete(false)
    try {
      setStatus(await api('/ai/key', { method: 'DELETE' }))
      setMessage({ text: '연동을 해제하고 키를 지웠어요.' })
    } catch (err) {
      setMessage({ error: true, text: errorText(err) })
    }
  }

  if (!status) return <Box title="AI 연동" anchor="ai">{message ? <Status message={message} /> : '불러오는 중…'}</Box>

  const own = status.ownKey
  const picked = OWN_KEY_PROVIDERS[own?.provider] ?? OWN_KEY_PROVIDERS[provider] // 연동돼 있으면 그 공급자 안내
  const providerOptions = (status.ownKeyProviders ?? Object.keys(OWN_KEY_PROVIDERS))
    .filter((p) => OWN_KEY_PROVIDERS[p])
    .map((p) => ({ value: p, label: OWN_KEY_PROVIDERS[p].label }))
  return (
    <Box title="AI 연동" anchor="ai">
      <h3 className="settings-ai__h">서비스 무료 AI</h3>
      <ul className="settings-ai__notes" aria-label="서비스 기본 AI 안내">
        <li>{serviceAiNotice(status.serviceProvider)}</li>
        <li>{MASKING_NOTICE}</li>
        <li>{SENSITIVE_NOTICE}</li>
      </ul>
      {!own && (
        <>
          <p className="settings-ai__usage">
            무료 AI 오늘 사용:{' '}
            {status.usage.map((u) => `${FEATURE_LABELS[u.feature] ?? u.feature} ${u.used}/${u.limit}회`).join(' · ')}
          </p>
          {!status.serviceAvailable && (
            <p className="settings-ai__usage">지금은 무료 AI를 쓸 수 없어요. 내 AI에 물어보거나 규칙으로 분석할 수 있어요.</p>
          )}
          {status.budgetExhausted && <p className="settings-ai__usage">이번 달 무료 AI 사용량이 모두 소진됐어요.</p>}
        </>
      )}

      <h3 className="settings-ai__h">내 AI에 물어보기</h3>
      <ul className="settings-ai__notes" aria-label="내 AI에 물어보기 안내">
        <li>메모 화면에서 프롬프트를 복사해 평소 쓰는 AI 채팅 앱(ChatGPT·Claude·Gemini 등)에 붙여 넣고, 답을 다시 붙여 넣어요.</li>
        <li>API 키가 필요 없고 무료 AI 한도를 쓰지 않아요. 내용은 내가 고른 AI 서비스의 정책을 따라요.</li>
      </ul>

      <details className="settings-ai__advanced" open={Boolean(own)}>
        <summary>고급: 본인 API 키 연결</summary>
        <ul className="settings-ai__notes" aria-label="본인 AI 안내">
          <li>
            본인 {picked.label} API 키를 연결하면 무료 한도 없이 AI 기능을 쓸 수 있어요. 본인 키로 보낸 내용은 {picked.company}{' '}
            정책을 따라요.
          </li>
          <li>
            <strong>API 키가 필요하며 구독 요금과 별도일 수 있어요.</strong> {picked.label} 채팅 구독만으로는 API 키가 없을 수
            있어요. 키는 {picked.where}에서 만들어요.
          </li>
          <li>
            <strong>본인 API 요금은 본인 계정에 부과돼요.</strong>
          </li>
        </ul>
        {own ? (
          <>
            <p className="settings-ai__key">
              연동됨 · {picked.label} 키 <span className="settings-ai__mask">••••{own.last4}</span>
              <span className="settings-ai__date"> ({own.createdAt.slice(0, 10)} 등록)</span>
            </p>
            <Button variant="secondary" onClick={() => setConfirmDelete(true)}>
              연동 해제
            </Button>
          </>
        ) : (
          <form onSubmit={register} noValidate>
            <ChoiceGroup legend="AI 공급자" name="ownKeyProvider" options={providerOptions} value={provider} onChange={setProvider} />
            <TextInput
              label={`${picked.label} API 키`}
              type="password"
              autoComplete="off"
              value={apiKey}
              onChange={(e) => setApiKey(e.target.value)}
              hint="서버에 암호화해 저장하고, 화면에는 끝 4자리만 보여요."
            />
            <Button type="submit" disabled={busy}>
              확인하고 연동하기
            </Button>
          </form>
        )}
      </details>
      <Status message={message} />

      <Dialog
        open={confirmDelete}
        title="AI 연동을 해제할까요?"
        onClose={() => setConfirmDelete(false)}
        actions={
          <>
            <Button variant="secondary" onClick={() => setConfirmDelete(false)}>
              취소
            </Button>
            <Button onClick={remove}>해제하고 키 지우기</Button>
          </>
        }
      >
        <p>저장한 키를 지워요. 이후 AI 기능은 무료 한도 안에서 쓸 수 있어요.</p>
      </Dialog>
    </Box>
  )
}

function HelpBox() {
  return (
    <Box title="도움말">
      <ul className="settings-links">
        <li>
          <Link to="/help/guide">사용 가이드 ›</Link>
        </li>
        <li>
          <Link to="/help/privacy">개인정보 처리방침 ›</Link>
        </li>
      </ul>
    </Box>
  )
}

export default function SettingsPage() {
  const { hash } = useLocation()
  useEffect(() => {
    if (hash) document.getElementById(hash.slice(1))?.scrollIntoView?.() // 메모 화면의 "AI 연동 설정"에서 오면 AI 연동 박스로
  }, [hash])

  return (
    <main className="dp-page">
      <h1 className="dp-title">설정</h1>
      <NicknameBox />
      <ThemeBox />
      <LearnerBox />
      <AiBox />
      <AccountBox />
      <HelpBox />
    </main>
  )
}
