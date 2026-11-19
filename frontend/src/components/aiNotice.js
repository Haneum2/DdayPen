// 서비스 기본 AI(무료 티어) 안내 문구. 초안: 개인정보 처리방침 확정 때 함께 고친다(PRD 오픈 이슈).
// 설정의 "AI 연동" 박스와 메모 분석 화면이 같은 문구를 쓴다.
export const SERVICE_AI_NOTICE =
  '서비스 기본 AI(Google Gemini 무료 티어)에 보내는 내용은 공급자 정책에 따라 처리될 수 있어요. 제품 개선에 쓰이거나 사람이 검토할 수 있어요.'
// 서비스 기본 AI가 학교 API Gateway(개발·시연용)일 때
export const GATEWAY_AI_NOTICE =
  '서비스 기본 AI(학교 API Gateway, 시연용)에 보내는 내용은 게이트웨이와 연결된 AI 공급자의 정책에 따라 처리돼요.'
export const serviceAiNotice = (provider) => (provider === 'GATEWAY' ? GATEWAY_AI_NOTICE : SERVICE_AI_NOTICE)
export const MASKING_NOTICE = '전화번호·이메일·주민등록번호 형태는 가린 뒤 보내요.'
export const SENSITIVE_NOTICE = '민감한 내용이 있다면 규칙으로 분석하거나 "내 AI에 물어보기"를 쓰세요.'
// 내 AI에 물어보기: 프롬프트를 복사하기 전에 보여 준다(초안, 처리방침과 맞추는 것은 PRD 오픈 이슈)
export const MY_AI_NOTICE = '이 내용은 내가 고른 AI 서비스로 직접 전달됩니다. 민감한 개인정보는 지우세요.'
