// 로그인 상태를 앱 전체가 함께 쓴다. 값은 Launch가 채운다.
import { createContext, useContext } from 'react'

/** me: undefined = 확인 중, null = 비로그인, { id, loginId } = 로그인 */
export const SessionContext = createContext({ me: undefined, setMe: () => {}, refresh: async () => {} })

export const useSession = () => useContext(SessionContext)

// 온보딩을 본 기기인지. 브라우저 저장소가 막혀 있어도 앱은 동작해야 하므로 실패는 "안 봄"으로 본다.
const ONBOARDED_KEY = 'ddaypen.onboarded'

export function hasOnboarded() {
  try {
    return localStorage.getItem(ONBOARDED_KEY) === '1'
  } catch {
    return false
  }
}

export function markOnboarded() {
  try {
    localStorage.setItem(ONBOARDED_KEY, '1')
  } catch {
    // 저장 못 하면 다음에 온보딩을 한 번 더 볼 뿐이다
  }
}
