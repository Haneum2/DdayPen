# AI 연동 설정과 실제 키로 확인하기

디데이펜의 AI 호출 경로와, 실제 API 키를 넣어 동작을 확인하는 절차다. 키는 **환경 변수로만** 넣고 저장소에 커밋하지 않는다.

## 1. 호출 경로

1. 사용자가 설정에서 등록한 **본인 키(Claude)**가 있으면 그 키로 부른다. 서비스 한도와 무관하다.
2. 없으면 **서비스 기본 AI(Gemini API 무료 티어)**를 부른다. 켜짐·키·월 예산·429 잠시 닫힘·서비스 전체 상한·사용자별 하루 한도를 모두 통과해야 한다. 보내기 전에 전화번호·이메일·주민등록번호 형태를 가린다.
3. 막히면 화면에 선택지(내일 다시 쓰기 / AI 없이 규칙으로 계속하기 / 본인 AI 연동하기)를 보여 주고, "AI 없이 규칙으로"를 누르면 규칙 기반 메모 분석이 돈다.

## 2. 환경 변수

`backend/.env`(커밋 금지) 또는 OS 환경 변수에 넣는다. 형식은 `backend/.env.example`.

| 이름 | 필요할 때 | 값 |
| --- | --- | --- |
| `DDAYPEN_AI_DEFAULT_API_KEY` | 서비스 기본 AI(무료 티어)를 쓸 때 | Google AI Studio에서 만든 Gemini API 키 |
| `DDAYPEN_AI_KEY_SECRET` | 사용자가 본인 키(Claude)를 등록할 때 | 아무 값이 아니라 **base64 32바이트**. 예: `openssl rand -base64 32`. 한 번 정하면 바꾸지 않는다(바꾸면 저장된 사용자 키를 풀 수 없음) |

둘 다 비워 두면 AI 없이 규칙 기반 기능(일정·규칙 메모 분석)만 동작한다.

## 3. 설정 값 (`backend/src/main/resources/application.properties`)

코드 수정 없이 바꾼다. 바꾼 뒤 백엔드를 다시 띄운다.

| 설정 | 기본값 | 바꿀 때 |
| --- | --- | --- |
| `ddaypen.ai.default.enabled` | `true` | `false`면 서비스 기본 AI를 통째로 끔(규칙만) |
| `ddaypen.ai.default.monthly-budget-krw` | `10000` | `0`이면 끈 것과 같음 |
| `ddaypen.ai.default.model` | `gemini-3.5-flash-lite` | 무료 티어가 있는 다른 모델로(가격표에서 "Free of charge" 확인). 2026-11-19 확인: `gemini-3.8-flash`는 짧은 요청도 60초 넘게 응답이 없었고 `gemini-3.5-flash`는 "요청 폭주(503)", flash-lite 계열은 2~4초 |
| `ddaypen.ai.default.timeout-seconds` / `max-retries` | 30 / 1 | 응답이 느리거나 5xx가 잦을 때 |
| `ddaypen.ai.default.cooldown-seconds` | 600 | 공급자 429 뒤 다시 부르지 않을 시간 |
| `ddaypen.ai.default.service-daily-limit` / `service-monthly-limit` | 1000 / 20000 | **AI Studio 프로젝트의 실제 무료 한도(RPD)보다 낮게** |
| `ddaypen.ai.daily-limit.memo-analysis` / `task-phrasing` | 20 / 10 | 사용자 한 명의 하루 횟수 |
| `ddaypen.ai.byok.model` | `claude-haiku-5-5` | 본인 키 사용자의 모델 |

규칙 메모 분석의 표현 사전은 `application.yml`의 `ddaypen.memo-rules.*`(강조·제외·추측 표현)다.

## 4. 실제 키로 확인하는 절차

### 서비스 기본 AI (Gemini 무료 티어)

1. Google AI Studio에서 API 키를 만들고, 그 프로젝트의 **무료 한도(분당·일일 요청 수)**를 확인한다. 공개 문서에는 모델별 무료 값이 없고 프로젝트 화면에 나온다. 필요하면 `service-daily-limit`을 그보다 낮게 고친다.
2. `backend/.env`에 `DDAYPEN_AI_DEFAULT_API_KEY=...`를 넣고 백엔드를 다시 띄운다(`.\gradlew.bat bootRun`).
3. 로그인 → 설정 → **AI 연동** 박스에 "지금은 무료 AI를 쓸 수 없어요"가 **없어야** 한다. (API로는 `GET /api/ai/status`의 `serviceAvailable: true`)
4. 과목에 범위 항목(예: 3장, 4장)을 나눈 뒤 → **메모** 탭에서 "3장은 서술형으로 꼭 나온다고 하심. 6장 해시도 시험에 나옴. 계산기는 못 씀." 같은 메모를 쓰고, 그 메모의 **AI로 분석**을 누른다.
5. 확인 화면에 3장 → 높음·서술형·근거 문장, 새 항목 제안 "6장 해시", 주의사항 "계산기"가 나오면 성공. 이때는 아직 과목의 범위 항목이 바뀌지 않아야 한다. **확인하고 반영**을 누르면 과목 화면의 3장 옆에 "(AI 분석)"이, 새로 생긴 6장에도 "(AI 분석)"이 붙는다.
6. 호출 기록을 본다(원문은 없어야 한다):
   ```sql
   select feature, key_source, provider, model, input_tokens, output_tokens, duration_ms, success, error_code
   from ai_usage_logs order by id desc limit 5;
   ```
   `SERVICE | GEMINI | gemini-3.5-flash-lite`와 토큰 수가 찍히면 된다. 백엔드 로그에는 `ai call feature=MEMO_ANALYSIS ...` 한 줄만 있고 메모 원문은 없어야 한다.
7. 한국어 품질: 강조·제외·애매한 표현이 섞인 메모 몇 개로 AI 분석과 규칙 분석을 비교한다.
8. 개인정보 가리기: "3장 꼭 나옴, 조교 010-0000-0000"처럼 가짜 번호를 넣은 메모로 AI 분석을 하면, AI가 옮긴 근거 문장에 번호 대신 `[전화번호]`가 보인다(공급자는 가린 내용만 받았다는 뜻). 규칙 분석은 외부로 보내지 않으므로 원문 그대로 보인다. 자동 테스트 `AiApiTest`·`PiiMaskerTest`로도 확인한다.

### 한도·스위치 동작

- 서비스 전체 상한: `ddaypen.ai.default.service-daily-limit=1`로 두고 다시 띄운 뒤 두 번 분석하면, 두 번째에 "오늘은 무료 AI를 찾는 사람이 많아 다 썼어요" 팝업과 선택지가 나온다.
- 끄기: `ddaypen.ai.default.enabled=false`로 두면 AI로 분석을 누를 때 "지금은 무료 AI를 쓸 수 없어요" 팝업(선택지 2개)이 나오고, "AI 없이 규칙으로 계속하기"로 끝까지 된다.
- 공급자 429: 실제 무료 한도를 넘겨야 나오므로 직접 재현하기 어렵다. 자동 테스트(`AiApiTest`의 429 테스트)로 확인했고, 실제로 나면 기록에 `error_code = RATE_LIMIT`가 남고 `cooldown-seconds` 동안 서비스 기본 AI가 닫힌다.

### 본인 키 (Claude)

1. `DDAYPEN_AI_KEY_SECRET`을 넣고 다시 띄운다.
2. 설정 → AI 연동에 Claude API 키를 넣고 **확인하고 연동하기**. 끝 4자리만 보이면 성공(등록 때 모델 조회 API로 확인, 토큰 비용 없음).
3. 메모 탭 버튼이 **본인 AI로 분석**으로 바뀌고, 기록에 `USER | ANTHROPIC`이 찍힌다. 서비스 상한·끔과 무관하게 동작해야 한다.
