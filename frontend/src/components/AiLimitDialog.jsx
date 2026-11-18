// 무료 AI 한도 소진·월 예산 소진·사용 불가 때 세 가지 선택지를 보여 주는 팝업(PRD 섹션 6).
// 서버는 429/503 응답에 { code, message, options: [RETRY_TOMORROW, ASK_MY_AI, CONTINUE_WITHOUT_AI] }를 담는다.
// 기본 선택은 "내 AI에 물어보기"(AI 채팅 앱에 프롬프트를 붙여 넣는 방식). API 키 등록은 설정의 AI 연동 > 고급에 있다.
import { Dialog } from './pickers.jsx'
import { Button } from './ui.jsx'

const TITLES = {
  AI_DAILY_LIMIT: '오늘 무료 AI를 다 썼어요',
  AI_BUDGET_EXHAUSTED: '이번 달 무료 AI가 소진됐어요',
  AI_UNAVAILABLE: '지금은 무료 AI를 쓸 수 없어요',
}

/** limit: aiLimit.js의 aiLimitOf(error) 결과. onAskMyAi: 내 AI에 물어보기 화면 열기. onContinueWithoutAi: 규칙으로 계속할 때 할 일 */
export default function AiLimitDialog({ limit, onClose, onAskMyAi, onContinueWithoutAi }) {
  const has = (option) => limit?.options.includes(option)
  return (
    <Dialog
      open={Boolean(limit)}
      title={TITLES[limit?.code] ?? '무료 AI를 쓸 수 없어요'}
      onClose={onClose}
      actions={
        <div className="dp-ai-limit__actions">
          {has('ASK_MY_AI') && onAskMyAi && (
            <Button
              onClick={() => {
                onAskMyAi()
                onClose()
              }}
            >
              내 AI에 물어보기
            </Button>
          )}
          {has('CONTINUE_WITHOUT_AI') && (
            <Button
              variant="secondary"
              onClick={() => {
                onContinueWithoutAi?.()
                onClose()
              }}
            >
              AI 없이 규칙으로 계속하기
            </Button>
          )}
          {has('RETRY_TOMORROW') && (
            <Button variant="secondary" onClick={onClose}>
              내일 다시 쓰기
            </Button>
          )}
        </div>
      }
    >
      <p>{limit?.message}</p>
      <p className="dp-ai-limit__note">일정 만들기와 재조정은 AI 없이도 그대로 돼요.</p>
    </Dialog>
  )
}
