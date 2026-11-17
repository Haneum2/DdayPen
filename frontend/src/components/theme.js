// 화면 모드: 라이트 · 다크 · 기기 설정 따름. 이 기기의 브라우저 저장소에만 저장한다.
// index.html의 작은 스크립트가 첫 화면이 그려지기 전에 같은 값을 적용한다(깜빡임 방지).
const KEY = 'ddaypen.theme'

export const THEMES = [
  { value: 'light', label: '라이트' },
  { value: 'dark', label: '다크' },
  { value: 'system', label: '기기 설정 따름' },
]

export function getTheme() {
  try {
    const t = localStorage.getItem(KEY)
    return t === 'light' || t === 'dark' ? t : 'system'
  } catch {
    return 'system'
  }
}

export function setTheme(theme) {
  try {
    localStorage.setItem(KEY, theme)
  } catch {
    // 저장 못 하면 이번 화면에만 적용된다
  }
  const root = document.documentElement
  if (theme === 'system') delete root.dataset.theme
  else root.dataset.theme = theme
}
