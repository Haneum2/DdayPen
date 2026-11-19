// 학교 API Gateway 점검(화면 없음). 시연 전에 잔액과 모델을 확인한다.
//   node scripts/gateway-check.mjs credits   잔액(전체·월 할당·구매·조직 지급)
//   node scripts/gateway-check.mjs models    LLM 모델 목록과 단가(pricing 원본)
// 키는 환경 변수 DDAYPEN_AI_GATEWAY_API_KEY 또는 backend/.env 에서 읽고, 출력하지 않는다.
// 주소는 DDAYPEN_AI_GATEWAY_BASE_URL 로 바꿀 수 있다.
import { readFileSync } from 'node:fs'

function fromDotEnv(name) {
  try {
    const url = new URL('../backend/.env', import.meta.url)
    const line = readFileSync(url, 'utf8').split(/\r?\n/).find((l) => l.startsWith(name + '='))
    return line ? line.slice(name.length + 1).trim() : ''
  } catch {
    return ''
  }
}

const env = (name) => process.env[name] || fromDotEnv(name)
const key = env('DDAYPEN_AI_GATEWAY_API_KEY')
const base = (env('DDAYPEN_AI_GATEWAY_BASE_URL') || 'https://factchat-cloud.mindlogic.ai/v1/gateway').replace(/\/$/, '')
const what = process.argv[2]

if (!['credits', 'models'].includes(what)) {
  console.error('사용법: node scripts/gateway-check.mjs credits|models')
  process.exit(2)
}
if (!key) {
  console.error('DDAYPEN_AI_GATEWAY_API_KEY가 없어요(환경 변수 또는 backend/.env).')
  process.exit(2)
}

const res = await fetch(`${base}/${what === 'credits' ? 'credits/' : 'models/?type=llm'}`, {
  headers: { Authorization: `Bearer ${key}`, 'User-Agent': 'DdayPen-check/1.0' },
})
const text = await res.text()
if (!res.ok) {
  // 오류 본문(detail.code·message·data)에는 키가 들어 있지 않다
  console.error(`HTTP ${res.status}: ${text.slice(0, 500)}`)
  process.exit(1)
}
const body = JSON.parse(text)

if (what === 'credits') {
  for (const k of ['total', 'monthly_allocated', 'purchased', 'org_granted']) {
    const b = body[k]
    if (b) console.log(`${k.padEnd(18)} 남음 ${b.remaining} / ${b.quota} (사용 ${b.used})${b.renewal_date ? ` · 갱신 ${b.renewal_date}` : ''}`)
  }
} else {
  const meta = ['exchange_rate', 'exchange_rate_date', 'credit_conversion_rate', 'vat_included']
    .filter((k) => k in body)
    .map((k) => `${k}=${body[k]}`)
  if (meta.length) console.log(meta.join('  '))
  for (const m of body.data ?? []) {
    console.log(`${m.id}\t${m.owned_by}\t${JSON.stringify(m.pricing ?? null)}`)
  }
}
