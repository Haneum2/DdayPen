// 백엔드 REST API 공통 클라이언트. 개발 중에는 Vite 프록시가 /api 를 백엔드로 넘긴다.
// 로그인은 세션 쿠키(같은 출처라 fetch가 자동으로 보냄), 상태를 바꾸는 요청엔 CSRF 헤더를 붙인다.
const BASE = '/api'
const SAFE_METHODS = ['GET', 'HEAD', 'OPTIONS']

export class ApiError extends Error {
  constructor(status, data) {
    super(data?.message ?? `API ${status}`)
    this.status = status
    this.data = data
  }
}

function readCsrfCookie() {
  return document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/)?.[1]
}

async function csrfToken() {
  if (!readCsrfCookie()) await fetch(BASE + '/auth/csrf') // 응답과 함께 XSRF-TOKEN 쿠키가 생긴다
  return decodeURIComponent(readCsrfCookie() ?? '')
}

export async function api(path, { body, headers, method = 'GET', ...options } = {}) {
  const finalHeaders = { ...headers }
  if (body !== undefined) finalHeaders['Content-Type'] = 'application/json'
  if (!SAFE_METHODS.includes(method.toUpperCase())) finalHeaders['X-XSRF-TOKEN'] = await csrfToken()

  const res = await fetch(BASE + path, {
    ...options,
    method,
    headers: finalHeaders,
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const isJson = res.headers.get('content-type')?.includes('application/json')
  const text = await res.text() // 204처럼 본문이 없는 응답도 있다
  const data = !text ? null : isJson ? JSON.parse(text) : text
  if (!res.ok) throw new ApiError(res.status, data)
  return data
}
