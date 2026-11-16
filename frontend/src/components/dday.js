// 남은 일수 → "D-3" / "D-Day" / "D+2"
export function formatDday(days) {
  if (days === 0) return 'D-Day'
  return days > 0 ? `D-${days}` : `D+${-days}`
}
