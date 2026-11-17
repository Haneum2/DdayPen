import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, test, vi } from 'vitest'
import App from '../App.jsx'
import { todayString } from '../components/dday.js'

const json = (status, data) =>
  new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

/** routes: { '/auth/me': {...} } 처럼 /api 뒤 경로 → 응답. 없는 경로는 401 */
function stubApi(routes) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url) => {
      const key = Object.keys(routes).find((k) => url === `/api${k}`)
      return key ? json(200, routes[key]) : json(401, {})
    }),
  )
}

function renderAt(path) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
})

test('처음 온 비로그인 사용자: 스플래시 뒤 온보딩, 건너뛰면 로그인 화면이고 다음엔 다시 안 보인다', async () => {
  stubApi({})
  const { unmount } = renderAt('/')

  expect(screen.getByRole('status', { name: '디데이펜 시작 중' })).toBeInTheDocument() // 스플래시
  expect(await screen.findByRole('heading', { name: '시험만 알려 주세요' })).toBeInTheDocument()

  fireEvent.click(screen.getByRole('button', { name: '건너뛰기' }))
  expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  unmount()

  renderAt('/') // 다시 열기
  expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
})

test('온보딩을 끝까지 넘기면 시작하기로 가입 화면에 간다', async () => {
  stubApi({})
  renderAt('/')
  await screen.findByRole('heading', { name: '시험만 알려 주세요' })

  for (let i = 0; i < 3; i++) fireEvent.click(screen.getByRole('button', { name: '다음' }))
  expect(screen.queryByRole('button', { name: '건너뛰기' })).not.toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: '시작하기' }))

  expect(await screen.findByRole('heading', { name: '가입하기' })).toBeInTheDocument()
})

test('메일 인증 링크로 처음 들어오면 온보딩이 가로채지 않는다', async () => {
  stubApi({})
  renderAt('/verify-email?token=abc')
  expect(await screen.findByRole('heading', { name: '이메일 인증' })).toBeInTheDocument()
})

test('로그인한 사용자: 홈 요약, 하단 바 5칸, 톱니바퀴로 설정', async () => {
  const inThreeDays = new Date()
  inThreeDays.setDate(inThreeDays.getDate() + 3)
  stubApi({
    '/auth/me': { id: 1, loginId: 'student1' },
    '/profile': { learnerType: 'UNIVERSITY', studyMinutes: {} },
    '/subjects': [
      {
        id: 7,
        name: '자료구조',
        color: 2,
        examFormat: 'WRITTEN',
        difficulty: 4,
        studyAmount: 2,
        exam: { date: todayString(inThreeDays), time: '10:30:00', scope: '3~7장', weight: 'HIGH' },
      },
      { id: 8, name: '영어회화', color: 5, examFormat: 'OTHER', difficulty: 2, studyAmount: 4, exam: null },
    ],
  })
  renderAt('/')

  // 가장 가까운 시험 카드 → 그 과목으로
  const next = await screen.findByRole('link', { name: /가장 가까운 시험/ })
  expect(next).toHaveAttribute('href', '/subjects/7/edit')
  expect(within(next).getByRole('img', { name: 'D-3' })).toBeInTheDocument()

  // 각 카드 제목 옆 링크가 해당 탭으로
  expect(screen.getByRole('link', { name: '오늘 할 일 보기' })).toHaveAttribute('href', '/planner')
  expect(screen.getByRole('link', { name: '이번 주 보기' })).toHaveAttribute('href', '/calendar')
  expect(screen.getByRole('link', { name: '메모 보기' })).toHaveAttribute('href', '/notes')
  expect(screen.getByRole('link', { name: /영어회화/ })).toHaveAttribute('href', '/subjects/8/edit')

  // 하단 바 5칸, 홈이 선택됨
  const tabs = within(screen.getByRole('navigation', { name: '주요 화면' })).getAllByRole('link')
  expect(tabs.map((t) => t.textContent)).toEqual(['홈', '플래너', '캘린더', '과목', '메모'])
  expect(tabs[0]).toHaveClass('active')

  // 과목 카드의 "전체"를 누르면 과목 탭
  fireEvent.click(screen.getByRole('link', { name: '과목 전체' }))
  expect(await screen.findByRole('heading', { name: '과목' })).toBeInTheDocument()
  expect(within(screen.getByRole('navigation', { name: '주요 화면' })).getByRole('link', { name: '과목' })).toHaveClass('active')

  // 오른쪽 위 톱니바퀴
  fireEvent.click(screen.getByRole('link', { name: '설정' }))
  expect(await screen.findByRole('heading', { name: '설정' })).toBeInTheDocument()
})
