// 과목 폼: 선택지, 빈 폼, 서버 응답 ↔ 폼 변환, 검증 (서버도 같은 규칙으로 다시 검사한다)
export const EXAM_FORMATS = [
  { value: 'MULTIPLE_CHOICE', label: '객관식' },
  { value: 'WRITTEN', label: '서술형' },
  { value: 'MIXED', label: '혼합' },
  { value: 'OTHER', label: '기타' },
]
export const WEIGHTS = [
  { value: 'LOW', label: '낮음' },
  { value: 'NORMAL', label: '보통' },
  { value: 'HIGH', label: '높음' },
]
export const COLORS = [
  { value: 1, label: '분홍' },
  { value: 2, label: '주황' },
  { value: 3, label: '노랑' },
  { value: 4, label: '초록' },
  { value: 5, label: '파랑' },
  { value: 6, label: '보라' },
]
export const LEVELS = [1, 2, 3, 4, 5].map((n) => ({ value: n, label: String(n) }))

export const labelOf = (list, value) => list.find((o) => o.value === value)?.label ?? ''

export const emptyForm = () => ({
  name: '',
  color: null,
  examFormat: 'MIXED',
  difficulty: 3,
  confidence: 3,
  examDate: '',
  examTime: '',
  scope: '',
  weight: 'NORMAL',
})

export function fromSubject(s) {
  return {
    name: s.name,
    color: s.color,
    examFormat: s.examFormat,
    difficulty: s.difficulty,
    confidence: s.confidence,
    examDate: s.exam?.date ?? '',
    examTime: s.exam?.time?.slice(0, 5) ?? '',
    scope: s.exam?.scope ?? '',
    weight: s.exam?.weight ?? 'NORMAL',
  }
}

/** 시험 날짜가 비어 있으면 시험 정보 없이 저장한다. */
export function toRequest(f) {
  return {
    name: f.name.trim(),
    color: f.color,
    examFormat: f.examFormat,
    difficulty: f.difficulty,
    confidence: f.confidence,
    exam: f.examDate
      ? { date: f.examDate, time: f.examTime || null, scope: f.scope.trim() || null, weight: f.weight }
      : null,
  }
}

/**
 * originalDate: 수정 중인 과목의 기존 시험 날짜. 날짜를 바꾸지 않았다면 지난 날짜여도 통과(서버와 같은 규칙).
 * today: "YYYY-MM-DD"
 */
export function validate(f, { today, originalDate = '' }) {
  const errors = {}
  if (!f.name.trim()) errors.name = '과목명을 입력해 주세요.'
  else if (f.name.trim().length > 30) errors.name = '과목명은 30자까지 쓸 수 있어요.'
  if (!f.examDate && (f.scope.trim() || f.examTime)) errors.examDate = '시험 날짜를 입력해 주세요.'
  // "YYYY-MM-DD"끼리는 문자열 비교가 날짜 비교와 같다
  if (f.examDate && f.examDate !== originalDate && f.examDate < today) {
    errors.examDate = '시험 날짜는 오늘이나 그 이후여야 해요.'
  }
  if (f.scope.length > 500) errors.scope = '시험 범위는 500자까지 쓸 수 있어요.'
  return errors
}
