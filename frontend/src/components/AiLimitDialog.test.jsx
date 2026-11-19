import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { expect, test, vi } from 'vitest'
import { ApiError } from '../api/client.js'
import AiLimitDialog from './AiLimitDialog.jsx'
import { aiLimitOf } from './aiLimit.js'

const LIMIT = {
  code: 'AI_DAILY_LIMIT',
  message: '오늘 쓸 수 있는 무료 AI 횟수를 다 썼어요.',
  options: ['RETRY_TOMORROW', 'ASK_MY_AI', 'CONTINUE_WITHOUT_AI'],
}

test('aiLimitOf: 선택지가 담긴 오류만 한도 안내 대상', () => {
  expect(aiLimitOf(new ApiError(429, LIMIT))).toEqual(LIMIT)
  expect(aiLimitOf(new ApiError(500, { message: '서버 오류' }))).toBeNull()
  expect(aiLimitOf(null)).toBeNull()
})

function renderDialog(props) {
  return render(
    <MemoryRouter initialEntries={['/notes']}>
      <Routes>
        <Route path="/notes" element={<AiLimitDialog limit={LIMIT} {...props} />} />
        <Route path="/settings" element={<h1>설정 화면</h1>} />
      </Routes>
    </MemoryRouter>,
  )
}

test('한도 소진: 선택지 세 가지를 보여 주고 각각 동작한다', () => {
  const onClose = vi.fn()
  const onContinue = vi.fn()
  const onAsk = vi.fn()
  renderDialog({ onClose, onContinueWithoutAi: onContinue, onAskMyAi: onAsk })
  // 기본 선택(첫 버튼)은 내 AI에 물어보기
  expect(screen.getAllByRole('button')[0]).toHaveTextContent('내 AI에 물어보기')

  expect(screen.getByRole('dialog', { name: '오늘 무료 AI를 다 썼어요' })).toHaveTextContent('일정 만들기와 재조정은 AI 없이도 그대로 돼요.')
  fireEvent.click(screen.getByRole('button', { name: '내일 다시 쓰기' }))
  expect(onClose).toHaveBeenCalledTimes(1)

  fireEvent.click(screen.getByRole('button', { name: 'AI 없이 규칙으로 계속하기' }))
  expect(onContinue).toHaveBeenCalledTimes(1)

  fireEvent.click(screen.getByRole('button', { name: '내 AI에 물어보기' }))
  expect(onAsk).toHaveBeenCalledTimes(1)
  expect(screen.queryByRole('button', { name: '본인 AI 연동하기' })).not.toBeInTheDocument()
})

test('본인 키 문제면 원인에 맞는 제목과 설정으로 가는 버튼을 보여 준다', () => {
  render(
    <AiLimitDialog
      limit={{ code: 'AI_KEY_UNREADABLE', message: '등록한 API 키를 읽지 못했어요. 설정에서 키를 지우고 다시 등록해 주세요.', options: ['CONTINUE_WITHOUT_AI'] }}
      onClose={() => {}}
    />,
  )
  // "무료 AI를 쓸 수 없어요"로 뭉뚱그리지 않는다(점검 2026-11-19)
  expect(screen.getByRole('dialog', { name: '등록한 API 키를 읽지 못했어요' })).toBeInTheDocument()
  expect(screen.getByRole('link', { name: '설정에서 키 확인' })).toHaveAttribute('href', '/settings#ai')
  expect(screen.getByRole('button', { name: 'AI 없이 규칙으로 계속하기' })).toBeInTheDocument()
})

test('AI 형식 오류는 형식 오류 제목, 설정 버튼은 없다', () => {
  render(<AiLimitDialog limit={{ code: 'AI_BAD_OUTPUT', message: 'x', options: ['CONTINUE_WITHOUT_AI'] }} onClose={() => {}} />)
  expect(screen.getByRole('dialog', { name: 'AI 결과를 읽지 못했어요' })).toBeInTheDocument()
  expect(screen.queryByRole('link', { name: '설정에서 키 확인' })).not.toBeInTheDocument()
})
