import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, test, vi } from 'vitest'
import App from '../../App.jsx'

const json = (status, data) =>
  new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

function stubApi(routes) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url) => {
      const key = Object.keys(routes).find((k) => url === `/api${k}`)
      return key ? json(200, routes[key]) : json(401, {})
    }),
  )
}

afterEach(() => vi.unstubAllGlobals())

const renderAt = (...entries) =>
  render(
    <MemoryRouter initialEntries={entries} initialIndex={entries.length - 1}>
      <App />
    </MemoryRouter>,
  )

test('주소로 바로 연 개인정보 처리방침: 돌아가기는 비로그인이면 로그인 화면으로', async () => {
  stubApi({})
  renderAt('/help/privacy')
  fireEvent.click(await screen.findByRole('button', { name: '← 돌아가기' }))
  expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
})

test('주소로 바로 연 사용 가이드: 돌아가기는 로그인 상태면 설정으로', async () => {
  stubApi({
    '/auth/me': { id: 1, loginId: 'student1', nickname: '공부왕' },
    '/account': { loginId: 'student1', email: 's1@example.com', nickname: '공부왕' },
    '/profile': { learnerType: 'UNIVERSITY', studyMinutes: {} },
  })
  renderAt('/help/guide')
  fireEvent.click(await screen.findByRole('button', { name: '← 돌아가기' }))
  expect(await screen.findByRole('heading', { name: '설정' })).toBeInTheDocument()
})

test('가입 화면에서 링크로 들어왔으면 돌아가기는 가입 화면으로', async () => {
  stubApi({})
  localStorage.setItem('ddaypen.onboarded', '1')
  renderAt('/signup')
  fireEvent.click(await screen.findByRole('link', { name: '개인정보 처리방침' }))
  fireEvent.click(await screen.findByRole('button', { name: '← 돌아가기' }))
  expect(await screen.findByRole('heading', { name: '가입하기' })).toBeInTheDocument()
  localStorage.clear()
})
