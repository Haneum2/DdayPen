// 스타일 확인용 임시 화면: 공통 컴포넌트를 상태별로 모두 보여 준다.
import { useEffect, useState } from 'react'
import { api } from '../api/client.js'
import { DateField, TimeField } from '../components/pickers.jsx'
import { todayString } from '../components/dday.js'
import { Button, Checkbox, ChoiceGroup, DdayStamp, Mark, SubjectTag, TextInput } from '../components/ui.jsx'

const SUBJECTS = ['자료구조', '운영체제', '선형대수', '경제학원론', '영어회화', '데이터베이스']
const COLORS = ['paper', 'ink', 'ink-soft', 'pen-red', 'pen-blue', 'highlight']

function HealthStatus() {
  const [health, setHealth] = useState('확인 중…')
  useEffect(() => {
    api('/health')
      .then((data) => setHealth(`서버 ${data.status} · DB ${data.db}`))
      .catch((e) => setHealth(e.data?.db ? `서버 응답 · DB ${e.data.db}` : `서버 연결 실패 (${e.status ?? e.message})`))
  }, [])
  return <p>백엔드 상태: {health}</p>
}

export default function StylePage() {
  const [done, setDone] = useState(true)
  const [date, setDate] = useState('')
  const [time, setTime] = useState('10:30')
  const [choice, setChoice] = useState('MIXED')
  return (
    <main className="dp-page">
      <h1 className="dp-title">
        <Mark variant="underline">스타일</Mark> 확인
      </h1>
      <HealthStatus />

      <h2 className="dp-heading">글꼴</h2>
      <p style={{ fontFamily: 'var(--font-hand)', fontSize: 'var(--text-hand-lg)', margin: 0 }}>
        손글씨 Gaegu — 제목·라벨·강조
      </p>
      <p style={{ margin: 0 }}>기본 글꼴 — 학습 항목 본문, 시간 14:30, 숫자 0123456789, 90분</p>

      <h2 className="dp-heading">D-day</h2>
      <div style={{ display: 'flex', gap: 'var(--space-5)', flexWrap: 'wrap', padding: 'var(--space-2)' }}>
        <DdayStamp days={12} label="자료구조 기말" />
        <DdayStamp days={0} label="운영체제" />
        <DdayStamp days={-2} />
      </div>

      <h2 className="dp-heading">버튼</h2>
      <div style={{ display: 'flex', gap: 'var(--space-3)', flexWrap: 'wrap' }}>
        <Button>일정 만들기</Button>
        <Button variant="secondary">재조정</Button>
        <Button disabled>비활성</Button>
      </div>

      <h2 className="dp-heading">입력</h2>
      <TextInput label="과목명" placeholder="예: 자료구조" hint="강의계획서에 적힌 이름 그대로" />
      <TextInput label="시험 범위" defaultValue="3장~" error="끝 단원을 입력해 주세요" />
      <TextInput label="비활성 입력" defaultValue="수정 불가" disabled />

      <h2 className="dp-heading">선택지</h2>
      <ChoiceGroup
        legend="시험 형태"
        name="style-choice"
        options={[
          { value: 'MULTIPLE_CHOICE', label: '객관식' },
          { value: 'WRITTEN', label: '서술형' },
          { value: 'MIXED', label: '혼합' },
        ]}
        value={choice}
        onChange={setChoice}
      />

      <h2 className="dp-heading">날짜·시간 (바텀시트 + 휠)</h2>
      <DateField label="날짜" value={date} onChange={setDate} min={todayString()} clearable hint="오늘 이전은 고를 수 없어요" />
      <TimeField label="시간" value={time} onChange={setTime} clearable />

      <h2 className="dp-heading">체크박스</h2>
      <Checkbox label="3장 핵심 개념 정리 · 90분" checked={done} onChange={(e) => setDone(e.target.checked)} />
      <Checkbox label="5장 연습문제 1~10번 · 60분" />
      <Checkbox label="잠긴 항목 (비활성)" disabled />

      <h2 className="dp-heading">과목 태그</h2>
      <div style={{ display: 'flex', gap: 'var(--space-3)', flexWrap: 'wrap' }}>
        {SUBJECTS.map((name, i) => (
          <SubjectTag key={name} name={name} color={i + 1} />
        ))}
      </div>

      <h2 className="dp-heading">강조 표시</h2>
      <p>
        교수님이 <Mark>3장과 5장</Mark>은 꼭 나온다고 했고, <Mark variant="underline">서술형</Mark>으로 낸다고 함.{' '}
        <Mark variant="circle">시험 범위 변경</Mark> 주의.
      </p>

      <h2 className="dp-heading">색</h2>
      <div style={{ display: 'flex', gap: 'var(--space-2)', flexWrap: 'wrap', fontSize: 'var(--text-sm)' }}>
        {COLORS.map((c) => (
          <span key={c} style={{ textAlign: 'center' }}>
            <span
              style={{
                display: 'block',
                width: 48,
                height: 48,
                border: 'var(--border-ink)',
                borderRadius: 'var(--radius-hand)',
                background: `var(--color-${c})`,
              }}
            />
            {c}
          </span>
        ))}
      </div>
    </main>
  )
}
