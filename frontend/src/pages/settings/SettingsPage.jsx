// 설정: 학습자 프로필(F1) + 로그아웃
import { useEffect, useState } from 'react'
import { useNavigate, useOutletContext } from 'react-router-dom'
import { api } from '../../api/client.js'
import { Button, ChoiceGroup, TextInput } from '../../components/ui.jsx'
import { useSession } from '../../layout/session.js'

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

// 화면은 시간(0.5 단위), 서버는 분
const toHours = (minutes) => (minutes == null ? '' : String(minutes / 60))
const toMinutes = (hours) => Math.round(Number(hours) * 60)

function validHours(value) {
  if (value === '') return false
  const n = Number(value)
  return Number.isFinite(n) && n >= 0 && n <= 24
}

export default function SettingsPage() {
  const { me } = useOutletContext()
  const navigate = useNavigate()
  const { setMe } = useSession()
  const [learnerType, setLearnerType] = useState('UNIVERSITY')
  const [hours, setHours] = useState(null)
  const [message, setMessage] = useState(null)
  const [submitted, setSubmitted] = useState(false) // 저장을 누른 뒤에만 칸별 오류 표시

  useEffect(() => {
    api('/profile').then((p) => {
      setLearnerType(p.learnerType)
      setHours(Object.fromEntries(DAYS.map(([key]) => [key, toHours(p.studyMinutes[key])])))
    })
  }, [])

  if (!hours) return <main className="dp-page">불러오는 중…</main>

  const invalidDays = DAYS.filter(([key]) => !validHours(hours[key])).map(([, label]) => label)

  async function save(e) {
    e.preventDefault()
    setSubmitted(true)
    if (invalidDays.length) return setMessage({ error: true, text: `${invalidDays.join('·')}요일 시간을 0~24 사이로 넣어 주세요.` })
    try {
      const studyMinutes = Object.fromEntries(DAYS.map(([key]) => [key, toMinutes(hours[key])]))
      await api('/profile', { method: 'PUT', body: { learnerType, studyMinutes } })
      setMessage({ text: '저장했어요.' })
    } catch (err) {
      setMessage({ error: true, text: err.data?.message ?? '잠시 후 다시 시도해 주세요.' })
    }
  }

  function copyMondayToWeekdays() {
    setHours({ ...hours, tue: hours.mon, wed: hours.mon, thu: hours.mon, fri: hours.mon })
  }

  async function logout() {
    await api('/auth/logout', { method: 'POST' })
    setMe(null)
    navigate('/login')
  }

  return (
    <main className="dp-page">
      <h1 className="dp-title">설정</h1>
      <p>{me.loginId}님</p>
      <form onSubmit={save} noValidate>
        <ChoiceGroup legend="학습자 유형" name="learnerType" options={LEARNER_TYPES} value={learnerType} onChange={setLearnerType} />

        <h2 className="dp-heading">요일별 공부 가능 시간</h2>
        <p style={{ color: 'var(--color-ink-soft)', fontSize: 'var(--text-sm)' }}>
          수업·아르바이트를 빼고 실제로 공부할 수 있는 시간(시간 단위, 0.5 = 30분). 일정은 이 시간 안에서 짜요.
        </p>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(88px, 1fr))', gap: '0 var(--space-3)' }}>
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
        <Button variant="secondary" onClick={copyMondayToWeekdays}>
          화~금을 월요일과 같게
        </Button>
        {message && (
          <p role={message.error ? 'alert' : 'status'} style={{ color: message.error ? 'var(--color-pen-red)' : undefined }}>
            {message.text}
          </p>
        )}
        <Button type="submit" style={{ width: '100%', marginTop: 'var(--space-4)' }}>
          저장
        </Button>
      </form>

      <h2 className="dp-heading">계정</h2>
      <Button variant="secondary" onClick={logout}>
        로그아웃
      </Button>
    </main>
  )
}
