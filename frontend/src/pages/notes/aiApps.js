// "내 AI에 물어보기"의 AI 앱 열기 버튼. 주소로 프롬프트를 미리 채우는지는 2026-11-19에 확인했다(docs/PRD.md 오픈 이슈).
// - Claude: claude.ai/new?q= 로 입력칸이 채워지고 자동 전송은 하지 않음(한글 4,000자까지 실제로 확인).
//   Anthropic 도움말은 데스크톱 앱 링크(claude://claude.ai/new?q=)만 문서화하고 q는 약 14,000자에서 잘린다고 적어 둠.
// - ChatGPT: chatgpt.com/?q= 는 공식 문서가 없고, 확인했을 때 채우는 데서 그치지 않고 바로 전송됨 → 쓰지 않음(복사 후 첫 화면).
// - Gemini: gemini.google.com/app?q= 는 공식 문서가 없고 입력칸이 비어 있었음 → 복사 후 첫 화면.

/** 이 길이를 넘으면 주소로 채우지 않고 복사 방식으로 바꾼다(문서상 한도 약 14,000자보다 넉넉히 작게) */
export const PREFILL_MAX = 8000

export const AI_APPS = [
  { id: 'chatgpt', name: 'ChatGPT', home: 'https://chatgpt.com/' },
  { id: 'claude', name: 'Claude', home: 'https://claude.ai/new', prefill: (p) => `https://claude.ai/new?q=${encodeURIComponent(p)}` },
  { id: 'gemini', name: 'Gemini', home: 'https://gemini.google.com/app' },
]

/** 열 주소와, 주소로 채웠는지(아니면 복사해서 붙여 넣어야 함) */
export function openTarget(app, prompt) {
  if (app.prefill && prompt.length <= PREFILL_MAX) return { url: app.prefill(prompt), prefilled: true }
  return { url: app.home, prefilled: false }
}
