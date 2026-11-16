// 남은 일수 → "D-3" / "D-Day" / "D+2"
export function formatDday(days) {
  if (days === 0) return 'D-Day'
  return days > 0 ? `D-${days}` : `D+${-days}`
}

/** "2026-12-01" 형식을 기기 시간대의 날짜로 읽는다(UTC로 읽으면 하루 밀릴 수 있다). */
export function parseDate(dateString) {
  const [y, m, d] = dateString.split('-').map(Number)
  return new Date(y, m - 1, d)
}

/** 오늘부터 그 날짜까지 남은 일수. 오늘이면 0, 지났으면 음수. */
export function daysUntil(dateString, today = new Date()) {
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  return Math.round((parseDate(dateString) - start) / 86_400_000) // 서머타임 대비 round
}

/** 오늘 날짜를 "YYYY-MM-DD"로 (input type=date의 min 값) */
export function todayString(today = new Date()) {
  const p = (n) => String(n).padStart(2, '0')
  return `${today.getFullYear()}-${p(today.getMonth() + 1)}-${p(today.getDate())}`
}
