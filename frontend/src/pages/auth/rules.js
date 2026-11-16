// 서버 AuthService 규칙과 같게 유지한다. 최종 검증은 서버가 한다.
export const LOGIN_ID_RULE = '영문 소문자로 시작, 영문 소문자·숫자 4~20자'
export const PASSWORD_RULE = '영문과 숫자를 모두 넣어 8~64자 (공백·한글 불가)'

export function validateLoginId(value) {
  return /^[a-z][a-z0-9]{3,19}$/.test(value.trim().toLowerCase()) ? null : `아이디는 ${LOGIN_ID_RULE}로 만들어 주세요.`
}

export function validatePassword(value) {
  return /^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{8,64}$/.test(value) ? null : `비밀번호는 ${PASSWORD_RULE}로 만들어 주세요.`
}

export function validateEmail(value) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.trim()) ? null : '이메일 형식이 아니에요.'
}
