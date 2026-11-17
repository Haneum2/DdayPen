import { afterEach, expect, test, vi } from 'vitest'
import { api, ApiError } from './client.js'

const jsonResponse = (status, data) =>
  new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } })

afterEach(() => {
  vi.unstubAllGlobals()
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT'
})

test('GET은 /api 경로로 보내고 JSON을 돌려준다', async () => {
  const fetchMock = vi.fn().mockResolvedValue(jsonResponse(200, { status: 'UP' }))
  vi.stubGlobal('fetch', fetchMock)

  await expect(api('/health')).resolves.toEqual({ status: 'UP' })
  expect(fetchMock.mock.calls[0][0]).toBe('/api/health')
})

test('body는 JSON으로 직렬화하고 Content-Type과 CSRF 헤더를 붙인다', async () => {
  document.cookie = 'XSRF-TOKEN=abc%3D'
  const fetchMock = vi.fn().mockResolvedValue(jsonResponse(201, { id: 1 }))
  vi.stubGlobal('fetch', fetchMock)

  await api('/subjects', { method: 'POST', body: { name: '자료구조' } })
  const [, init] = fetchMock.mock.calls[0]
  expect(init.body).toBe('{"name":"자료구조"}')
  expect(init.headers['Content-Type']).toBe('application/json')
  expect(init.headers['X-XSRF-TOKEN']).toBe('abc=')
})

test('CSRF 쿠키가 없으면 먼저 /api/auth/csrf 를 불러 받는다', async () => {
  const fetchMock = vi.fn().mockImplementation(async (url) => {
    if (url === '/api/auth/csrf') document.cookie = 'XSRF-TOKEN=fresh'
    return jsonResponse(200, {})
  })
  vi.stubGlobal('fetch', fetchMock)

  await api('/auth/logout', { method: 'POST' })
  expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(['/api/auth/csrf', '/api/auth/logout'])
  expect(fetchMock.mock.calls[1][1].headers['X-XSRF-TOKEN']).toBe('fresh')
})

test('실패 응답은 상태 코드와 본문을 담은 ApiError로 던진다', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(503, { db: 'DOWN' })))

  const err = await api('/health').catch((e) => e)
  expect(err).toBeInstanceOf(ApiError)
  expect(err.status).toBe(503)
  expect(err.data).toEqual({ db: 'DOWN' })
})

test('JSON이 아닌 응답(프록시 오류 등)은 텍스트로 받는다', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('Bad Gateway', { status: 502 })))

  const err = await api('/health').catch((e) => e)
  expect(err.status).toBe(502)
  expect(err.data).toBe('Bad Gateway')
})

test('본문이 없는 응답(204)은 null', async () => {
  document.cookie = 'XSRF-TOKEN=t'
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 204, headers: { 'Content-Type': 'application/json' } })))
  await expect(api('/account', { method: 'DELETE', body: { password: 'x' } })).resolves.toBeNull()
})
