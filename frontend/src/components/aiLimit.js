// AI 한도 응답 판별. 서버는 한도·예산 소진·사용 불가 때 { code, message, options }를 보낸다(AiLimitDialog가 보여 줌).

/** api()가 던진 오류가 AI 한도 안내 대상이면 서버 응답 본문을, 아니면 null */
export const aiLimitOf = (error) => (Array.isArray(error?.data?.options) ? error.data : null)
