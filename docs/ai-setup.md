# AI 연동 설정과 실제 키로 확인하기

디데이펜의 AI 호출 경로와, 실제 API 키를 넣어 동작을 확인하는 절차다. 키는 **환경 변수로만** 넣고 저장소에 커밋하지 않는다.

## 1. 호출 경로

1. 사용자가 설정에서 등록한 **본인 키(Claude·Gemini·GPT 중 하나)**가 있으면 그 공급자로 부른다. 서비스 한도와 무관하다.
2. 없으면 **서비스 기본 AI**를 부른다. 공급자는 설정(`ddaypen.ai.default.provider`)으로 고른다.
   - `GEMINI`: Gemini API 무료 티어
   - `GATEWAY`: 학교(국립목포대학교) API Gateway. **개발·시연용**이고, 공개 서비스에서 써도 되는지는 학교 확인이 필요하다(PRD 오픈 이슈).

   켜짐·키·모델·월 예산·잠시 닫힘·서비스 전체 상한·사용자별 하루 한도를 모두 통과해야 한다. 보내기 전에 전화번호·이메일·주민등록번호 형태를 가린다.
3. 막히면 화면에 선택지(**내 AI에 물어보기**(기본) / AI 없이 규칙으로 계속하기 / 내일 다시 쓰기)를 보여 준다. "AI 없이 규칙으로"를 누르면 규칙 기반 메모 분석이 돈다.

**프로필:** 기본 프로필(공개 배포)에서는 서비스 기본 AI가 **꺼져 있다**(`ddaypen.ai.default.enabled=false`). 켜는 곳은 시연 프로필 `demo`(`application-demo.properties`: 게이트웨이, 낮은 한도)다.

```
.\gradlew.bat bootRun --args="--spring.profiles.active=demo"
```

Gemini 무료 티어로 시연하려면 demo 프로필에서 `ddaypen.ai.default.provider`를 `GEMINI`로 바꾼다. 본인 키와 "내 AI에 물어보기"는 프로필과 무관하게 동작한다.

"내 AI에 물어보기"는 위 경로와 별개다. 서버는 AI를 부르지 않고 프롬프트만 만들어 주며, 사용자가 자기 AI 채팅 앱의 답을 붙여 넣는다(`exchange/ManualExchange`). 호출 기록·한도·예산과 무관하다. 확인 절차는 5장.

## 2. 환경 변수

`backend/.env`(커밋 금지) 또는 OS 환경 변수에 넣는다. 형식은 `backend/.env.example`.

| 이름 | 필요할 때 | 값 |
| --- | --- | --- |
| `DDAYPEN_AI_GATEWAY_API_KEY` | 서비스 기본 AI를 학교 게이트웨이로 쓸 때(demo) | 목포대 홈페이지 → 왼쪽 아래 **API Gateway** → **API 키 생성**. 키는 만들 때 한 번만 보이고, 크레딧은 키를 만든 계정에서 빠진다 |
| `DDAYPEN_AI_DEFAULT_API_KEY` | 서비스 기본 AI를 Gemini 무료 티어로 쓸 때 | Google AI Studio에서 만든 Gemini API 키 |
| `DDAYPEN_AI_KEY_SECRET` | 사용자가 본인 키를 등록할 때 | 아무 값이 아니라 **base64 32바이트**. 예: `openssl rand -base64 32`. 한 번 정하면 바꾸지 않는다(바꾸면 저장된 사용자 키를 풀 수 없음) |

모두 비워 두면 AI 없이 규칙 기반 기능(일정·규칙 메모 분석)만 동작한다.

## 3. 설정 값 (`application.properties`, 시연 값은 `application-demo.properties`)

코드 수정 없이 바꾼다. 바꾼 뒤 백엔드를 다시 띄운다.

| 설정 | 기본값 (demo) | 바꿀 때 |
| --- | --- | --- |
| `ddaypen.ai.default.enabled` | `false` (`true`) | 서비스 기본 AI를 켜고 끈다. 꺼져 있으면 규칙만 동작 |
| `ddaypen.ai.default.provider` | `GEMINI` (`GATEWAY`) | 서비스 기본 AI 공급자 |
| `ddaypen.ai.default.monthly-budget-krw` | `10000` (`3000`) | 이번 달 비용 상한(원). 게이트웨이는 응답의 **실제 비용**(`billing.cost_krw`) 합계로, Gemini는 단가 추정(무료 티어는 0)으로 센다. `0`이면 끈 것과 같음 |
| `ddaypen.ai.default.service-daily-limit` / `service-monthly-limit` | 1000 / 20000 (50 / 500) | 서비스 전체 호출 상한. 공급자 한도보다 낮게 |
| `ddaypen.ai.daily-limit.memo-analysis` / `task-phrasing` | 20 / 10 (10 / 10) | 사용자 한 명의 하루 횟수 |
| `ddaypen.ai.default.input-usd-per-mtok` / `output-usd-per-mtok` / `usd-krw` | 0 / 0 / 1400 (0.10 / 0.50 / 1450) | 응답에 billing이 없을 때 비용 추정에 쓰는 단가와 환율. demo는 게이트웨이 모델의 정가 |
| `ddaypen.ai.default.cooldown-seconds` | 600 | 공급자가 429·402·401을 준 뒤 다시 부르지 않을 시간 |
| `ddaypen.ai.providers.gateway.model` / `reasoning-effort` | `gpt-6-luna` / `none` | 게이트웨이 모델(2026-11-19 후보 11개 비교 후 선택, 100만 토큰당 입력 $0.10, 출력 $0.50). 추론 모델이라 `none`이 꼭 필요하다(빼면 생각 토큰으로 비싸고 느려짐). 바꿀 때는 `node scripts/gateway-check.mjs models`로 단가를 본다. **모델을 비우면 게이트웨이는 꺼진 것과 같다** |
| `ddaypen.ai.providers.gateway.base-url` | `https://factchat-cloud.mindlogic.ai/v1/gateway` | 게이트웨이 주소 |
| `ddaypen.ai.providers.gemini.model` | `gemini-3.5-flash-lite` | 무료 티어가 있는 다른 모델로 바꿀 때(가격표에서 "Free of charge" 확인). 2026-11-19 확인: `gemini-3.8-flash`는 짧은 요청도 60초 넘게 응답이 없었고, `gemini-3.5-flash`는 "요청 폭주(503)"였고, flash-lite 계열은 2~4초. 본인 Gemini 키도 이 모델을 쓴다 |
| `ddaypen.ai.providers.anthropic.model` | `claude-haiku-5-5` | 본인 Claude 키의 모델 |
| `ddaypen.ai.providers.openai.model` / `reasoning-effort` | `gpt-6-luna` / `none` | 본인 GPT 키의 모델. gpt-6-luna는 2026-11-19 OpenAI 문서 기준 가장 저렴한 모델(100만 토큰당 입력 $0.10, 출력 $0.50) |
| `ddaypen.ai.providers.*.timeout-seconds` / `max-retries` | 공급자별 | 응답이 느리거나 5xx가 잦을 때 게이트웨이는 60초 / 1회(일정 문구가 약 40개 항목에 17.5초 걸려 늘림). 시간 초과도 1회 다시 부르므로 최악은 약 2분 |

규칙 메모 분석의 표현 사전은 `application.yml`의 `ddaypen.memo-rules.*`(강조·제외·추측 표현)다.

## 4. 실제 키로 확인하는 절차

### 서비스 기본 AI: 학교 API Gateway (demo)

게이트웨이 문서: https://docs.mindlogic.ai/docs/mokpo/api-gateway/getting-started/overview

1. `backend/.env`에 `DDAYPEN_AI_GATEWAY_API_KEY=...`를 넣는다. 키를 화면·채팅·커밋에 남기지 않는다.
2. **잔액 확인**(시연 전에도 매번):
   ```
   node scripts/gateway-check.mjs credits
   ```
   `total`·`monthly_allocated`의 남은 크레딧과 갱신일이 나온다. 키는 출력하지 않는다. 401이 나오면 키가 비활성·해지된 것이니 게이트웨이 콘솔에서 확인한다.
3. **모델 고르기:**
   ```
   node scripts/gateway-check.mjs models
   ```
   모델 이름·공급자·`pricing`(원본)이 나온다. 추론 모델(GPT-5 계열 등)은 `max_tokens`가 작으면 빈 응답을 주므로 추론 없는 가벼운 모델을 고르고, `ddaypen.ai.providers.gateway.model`에 넣는다.
4. demo 프로필로 띄운다: `.\gradlew.bat bootRun --args="--spring.profiles.active=demo"`. 설정 → AI 연동에 "학교 API Gateway, 시연용" 안내가 보이고, "지금은 무료 AI를 쓸 수 없어요"는 **없어야** 한다.
5. **호출 1회:** 메모 탭에서 개인정보 없는 메모로 **서비스 AI로 분석**을 한 번 누른다(아래 Gemini 절차 4~5와 같다).
6. 기록과 실제 비용을 본다:
   ```sql
   select feature, provider, model, input_tokens, output_tokens, duration_ms, success, error_code,
          cost_krw, cost_usd, deducted_credit
   from ai_usage_logs order by id desc limit 5;
   ```
   `SERVICE | GATEWAY | <모델>`과 `cost_krw`·`deducted_credit`가 찍히면 된다. 계정에 크레딧 환산율이 없으면 billing이 오지 않는다. 그때는 `cost_usd`·`deducted_credit`가 비고, `cost_krw`는 추정 값(단가 0이면 0)이다.
7. 2번을 다시 실행해 남은 크레딧이 줄었는지 본다.

**2026-11-19 실제 키로 확인한 것** (처음 고른 `claude-haiku-5-5`로 직접 호출 4회)

- `POST /chat/completions/` 200, 1.8~2.8초. 응답 필드는 OpenAI 형식(`choices[0].message.content`, `usage.prompt_tokens`·`completion_tokens`)이다.
- **이 계정은 응답에 `billing`이 오지 않는다**(모델 목록에도 환율·크레딧 환산율 칸이 없음). 그래서 호출 기록의 `cost_usd`·`deducted_credit`는 비고, `cost_krw`는 demo의 단가(0.10/0.50, 1달러 1,450원)로 추정한다.
- 크레딧은 **정가 0.001달러당 1크레딧**으로 빠졌다(4회 정가 합계 0.000723달러 → 0.72크레딧). 월 할당 4,000크레딧은 약 4달러, 대략 5,800원어치다. demo 월 예산 3,000원은 그 절반쯤이다.
- `claude-haiku-5-5`는 답하기 전에 **보이지 않는 생각 토큰**을 쓴다. 짧은 JSON 답에도 출력이 300~400토큰이었고, `max_tokens: 200`으로 부르면 200토큰을 다 쓰고 **빈 답**이 왔다. `reasoning_effort`(none·low)를 보내도 줄지 않았다. 우리 요청의 출력 상한(메모 분석 4,096, 일정 문구 8,192)은 충분하다. 줄이면 빈 답이 올 수 있다.

**모델 비교와 선택** (같은 메모 분석 프롬프트로 1회씩, 1회 크레딧)

| 모델 | 크레딧 | 시간 | 결과 |
| --- | --- | --- | --- |
| `google/gemma-3-27b-it` | 0.09 | 9.9초 | 정확, 느림 |
| `solar-mini4` | 0.12 | 2.1초 | 메모에 없는 항목을 근거 없이 넣음 |
| **`gpt-6-luna`** (`reasoning-effort=none`) | **0.14** | **3.4초** | **가장 정확**("아마 객관식"을 중요도·출제 형태 모두 확실하지 않음으로) |
| `solar-pro3` | 0.18 | 1.4초 | 새 항목을 다른 범위 항목에 잘못 연결 |
| `google/gemma-4-31B-it` | 0.23 | 9.0초 | 정확 |
| `grok-4-1-fast` | 0.27 | 14.3초 | 정확, 느림 |
| `gemini-3.1-flash-lite` | 0.43 | 2.0초 | 정확 |
| `gemini-3.5-flash-lite` | 0.57 | 1.3초 | 정확, 가장 빠름 |
| `claude-haiku-5-5` | 0.64 | 5.4초 | 정확, 생각 토큰으로 출력 약 1,000토큰 |
| `glm-5.3-flash` | 2.14 | 47초 | 정확, 너무 느림 |
| `qwen3.8-flash` | – | 60초+ | 응답 없음 |

`gpt-6-luna`를 골랐다. 일정 문구 30개 항목도 서버 검증(개수·ID·길이·날짜)을 통과했다(10.4초, 0.94크레딧). 메모 하나로 1회씩 본 결과라, 실제 메모로 품질을 계속 본다.

오류가 났을 때(게이트웨이 문서의 오류 가이드 기준):

| 게이트웨이 응답 | 기록 `error_code` | 화면 |
| --- | --- | --- |
| 401 (키 없음·무효·해지·비활성·관리자 비활성·보류) | `AUTH` | 서비스 AI를 `cooldown-seconds` 동안 닫고 "지금은 무료 AI를 쓸 수 없어요"(내 AI에 물어보기·AI 없이). 백엔드 로그에 `service AI key rejected` |
| 402 (크레딧 소진, `6004`, 잔액 < 예상액 `6010`) | `CREDIT` | 닫고 "이번 달 무료 AI 사용량이 모두 소진됐어요"와 한도 선택지 세 개. `6010`은 `max_tokens`까지 예상액에 들어간다 |
| 429 (60초에 120건, 크레딧 예약 `6005`) | `RATE_LIMIT` | 닫고 "무료 AI 사용량이 잠시 가득 찼어요"와 한도 선택지 |
| 500·502·503·504 | `SERVER` | `max-retries`만큼 다시 부른 뒤 "AI 응답을 받지 못했어요" |

### 호출 기록 요약 (기능별 평균 토큰·시간·비용)

"유료였다면 얼마"를 실제 값으로 본다. 화면은 없다.

```
psql -h localhost -U ddaypen -d ddaypen -c "
select feature, key_source, provider, model,
       count(*) as calls,
       round(avg(case when success then 1 else 0 end) * 100) as success_pct,
       round(avg(input_tokens)) as avg_in, round(avg(output_tokens)) as avg_out,
       round(avg(duration_ms)) as avg_ms,
       round(avg(cost_krw), 4) as avg_krw, round(sum(cost_krw), 4) as sum_krw,
       round(sum(deducted_credit), 4) as sum_credit
from ai_usage_logs
where created_at >= date_trunc('month', now())
group by feature, key_source, provider, model
order by feature, key_source, provider;"
```

본인 키 호출(`USER`)은 요금이 사용자 계정에 부과되므로 `cost_krw`가 0으로 남는다.

### 서비스 기본 AI: Gemini 무료 티어

1. Google AI Studio에서 API 키를 만들고, 그 프로젝트의 **무료 한도(분당·일일 요청 수)**를 확인한다. 공개 문서에는 모델별 무료 값이 없고 프로젝트 화면에 나온다. 필요하면 `service-daily-limit`을 그보다 낮게 고친다.
2. `backend/.env`에 `DDAYPEN_AI_DEFAULT_API_KEY=...`를 넣는다. demo 프로필의 `ddaypen.ai.default.provider`를 `GEMINI`로 바꾸고 demo로 띄운다.
3. 로그인 → 설정 → **AI 연동** 박스에 "지금은 무료 AI를 쓸 수 없어요"가 **없어야** 한다. (API로는 `GET /api/ai/status`의 `serviceAvailable: true`)
4. 과목에 범위 항목(예: 3장, 4장)을 나눈 뒤 → **메모** 탭에서 "3장은 서술형으로 꼭 나온다고 하심. 6장 해시도 시험에 나옴. 계산기는 못 씀." 같은 메모를 쓰고, 그 메모의 **서비스 AI로 분석**을 누른다.
5. 확인 화면에 3장 → 높음·서술형·근거 문장, 새 항목 제안 "6장 해시", 주의사항 "계산기"가 나오면 성공. 이때는 아직 과목의 범위 항목이 바뀌지 않아야 한다. **확인하고 반영**을 누르면 과목 화면의 3장 옆에 "(AI 분석)"이, 새로 생긴 6장에도 "(AI 분석)"이 붙는다.
6. 호출 기록을 본다. 원문은 없어야 한다. 쿼리는 위 게이트웨이 6번과 같다. `SERVICE | GEMINI | gemini-3.5-flash-lite`와 토큰 수가 찍히면 된다. 백엔드 로그에는 `ai call feature=MEMO_ANALYSIS ...` 한 줄만 있고 메모 원문은 없어야 한다.
7. 한국어 품질: 강조·제외·애매한 표현이 섞인 메모 몇 개로 AI 분석과 규칙 분석을 비교한다.
8. 개인정보 가리기: "3장 꼭 나옴, 조교 010-0000-0000"처럼 가짜 번호를 넣은 메모로 AI 분석을 하면, AI가 옮긴 근거 문장에 번호 대신 `[전화번호]`가 보인다. 공급자가 가린 내용만 받았다는 뜻이다. 규칙 분석은 외부로 보내지 않으므로 원문 그대로 보인다. 자동 테스트 `AiApiTest`·`PiiMaskerTest`로도 확인한다.

### 한도·스위치 동작

- 서비스 전체 상한: `ddaypen.ai.default.service-daily-limit=1`로 두고 다시 띄운 뒤 두 번 분석하면, 두 번째에 "오늘은 무료 AI를 찾는 사람이 많아 다 썼어요" 팝업과 선택지가 나온다.
- 끄기: 기본 프로필(그냥 `bootRun`)로 띄우면 AI로 분석을 누를 때 "지금은 무료 AI를 쓸 수 없어요" 팝업(선택지 2개)이 나오고, "AI 없이 규칙으로 계속하기"로 끝까지 된다.
- 공급자 429·402·401: 실제로 재현하기 어려워 자동 테스트(`AiApiTest`, `AiGatewayProviderTest`, 모의 HTTP 서버를 쓰는 `OpenAiCompatibleProviderTest`)로 확인했다. 실제로 나면 기록에 `error_code`가 남고 `cooldown-seconds` 동안 서비스 기본 AI가 닫힌다.

### 본인 키 (Claude · Gemini · GPT)

1. `DDAYPEN_AI_KEY_SECRET`을 넣고 다시 띄운다.
2. 설정 → AI 연동 → **고급: 본인 API 키 연결**을 펼쳐 **AI 공급자**(Claude·Gemini·GPT)를 고르고, 키를 넣은 뒤 **확인하고 연동하기**를 누른다. 끝 4자리만 보이면 성공이다. 등록할 때 모델 조회 API로 확인하므로 토큰 비용은 없다.
   - 키를 만드는 곳: Claude는 Anthropic Console(console.anthropic.com), Gemini는 Google AI Studio(aistudio.google.com), GPT는 OpenAI Platform(platform.openai.com)
   - 키 앞부분이 고른 공급자와 다르면(예: `sk-ant-`인데 GPT 선택) 확인 호출 전에 "Claude 키처럼 보여요"라고 알린다.
3. 메모 탭 버튼이 **본인 키 AI로 분석**으로 바뀌고, 기록에 `USER | ANTHROPIC`(또는 `GEMINI`·`OPENAI`)가 찍힌다. 서비스 상한·끔과 무관하게 동작해야 한다.

### 개인정보: 게이트웨이 Guard와의 연계(제안, 구현 안 함)

게이트웨이에는 개인정보 탐지·마스킹 API(`POST /v1/gateway/guard/`)가 있다. 전화·이메일·주민번호·카드·여권·운전면허·차량번호·생년월일 8가지를 찾는다. 이름·주소는 대상이 아니고, 항목 1개당 1건으로 과금된다.

- **제안: 지금처럼 서버의 `PiiMasker`를 먼저 돌리는 방식을 유지한다.** Guard를 따로 부르면 호출이 하나 늘어 크레딧과 시간이 들고, 원문이 게이트웨이를 한 번 더 지나간다.
- Guard가 더 잡는 형태(카드·여권·운전면허·차량번호·생년월일)는 `PiiMasker` 정규식에 더하는 편이 비용이 들지 않는다.
- 꼭 쓰고 싶다면 demo 전용 설정으로 둔다. `PiiMasker` 뒤에 `mode=detect`로 불러 **남은 개인정보가 걸렸을 때만** 기록·경고하는 정도가 적당하다. 보내기를 막을지는 그때 정한다.

## 5. "내 AI에 물어보기" 실제 AI 앱에서 확인하기

API 키 없이, 평소 쓰는 AI 채팅 앱으로 확인한다. 개인정보가 없는 예시 메모를 쓴다.

1. 과목에 범위 항목(예: 3장, 4장)을 나누고, 메모 탭에 "3장은 서술형으로 꼭 나온다고 하심. 4장은 아마 객관식일 것 같음. 계산기는 못 씀. 조교 010-0000-0000" 같은 메모를 쓴다.
2. 그 메모의 **내 AI에 물어보기**를 누른다. 개인정보 안내가 먼저 보이고, 프롬프트 글상자에 범위 항목 ID 목록·요청 ID(`DP-…`)가 있고 전화번호는 `[전화번호]`로 가려져 있어야 한다.
3. 앱마다 확인한다(ChatGPT·Claude·Gemini 각각):
   - **Claude 열기**: 새 탭의 claude.ai 입력칸에 프롬프트가 채워지고, 보내기는 직접 눌러야 한다.
   - **ChatGPT 열기**, **Gemini 열기**: "프롬프트를 복사했어요" 안내가 뜨고 첫 화면이 열린다. 입력칸에 붙여 넣고 보낸다.
   - 휴대폰에서도 해 본다. 클립보드가 막히면 "길게 눌러 전체 선택한 뒤 복사" 안내가 떠야 하고, 앱이 설치돼 있으면 링크가 앱으로 열리는지 본다(오픈 이슈에 결과를 적는다).
4. AI 답의 **코드 블록 전체**를 복사해 3단계 칸에 붙이고 **가져오기**. 확인 화면 제목이 "내 AI 답"이고, 3장 높음·서술형, 4장 확실하지 않음과 근거 문장이 보여야 한다. 아직 과목의 범위 항목은 그대로여야 한다.
5. 오류 안내 확인:
   - 답의 앞뒤 설명까지 통째로 복사해 붙여도 가져와지는지.
   - 아무 글("안녕")이나 코드 블록 일부만 붙이면 "코드 블록 전체를 복사해 주세요" 팁이 나오는지.
   - JSON의 `"importance"`를 `"VERY_HIGH"`로 고쳐 붙이면 `items[0].importance` 줄이 나오는지.
   - 같은 답을 확인 후 다시 붙이면 "이미 가져온 답이에요", 메모를 고친 뒤 붙이면 "메모나 범위 항목이 바뀌었어요"가 나오는지.
6. **확인하고 반영** 후 과목 화면의 항목 옆에 "(내 AI)"가 붙는지 본다.
7. 서비스 한도가 줄지 않았는지: 설정 → AI 연동의 "무료 AI 오늘 사용"이 그대로이고, `select count(*) from ai_usage_logs`도 늘지 않아야 한다.
8. 한도 팝업: 기본 프로필(서비스 AI 꺼짐)로 다시 띄우면 메모에 "서비스 AI로 분석" 버튼이 없고, 다른 화면에서 한도 팝업이 나오면 첫 버튼이 "내 AI에 물어보기"다.
