# CLAUDE.md

이 파일은 이 저장소에서 작업할 때 Claude Code가 따를 지침이다. 상세 요구사항은 `docs/PRD.md`를 기준으로 한다.

## 프로젝트 개요

- **앱 이름:** 디데이펜 (DdayPen)
- **한 줄 설명:** 과목·시험 날짜·교수님/선생님 언급 내용을 입력하면 시험일까지의 일별 학습 일정을 만들고, 계획이 틀어지면 다시 조율해 주는 시험 대비 플래너(모바일 웹).
- **MVP 대상:** 대학생 기준으로 구현. 중·고등학생은 학습자 유형 선택의 확장 여지로만 남긴다.

### 핵심 기능 (PRD 섹션 4, P0)

| ID | 기능 | 요약 |
| --- | --- | --- |
| F1 | 학습자 프로필 | 학습자 유형 선택, 하루 공부 가능 시간 설정 |
| F2 | 과목 등록 | 과목명, 시험 형태, 난이도·학습량(지금까지 공부한 정도) |
| F3 | 시험 정보 입력 | 시험 날짜·시간, 범위, 비중 |
| F4 | 중요 정보 메모 | 교수님·선생님 언급 내용을 자유 텍스트로 여러 개 작성·수정 |
| F5 | AI 정보 분석 | 메모를 범위·중요도·출제 형태·주의사항으로 구조화, 사용자 확인·수정 |
| F6 | 일정 자동 생성 | 시험일·남은 일수·가용 시간·난이도·중요도로 일별 학습 항목 생성 |
| F7 | 일정 보기·체크 | 오늘 할 일 체크리스트(기본 화면), 달력 보조 보기, D-day |
| F8 | 일정 재조정 | 미완료·변경 정보를 반영해 남은 일정 재배치, 변경 전·후 비교 |

MVP 범위에는 계정·로그인(PRD 섹션 5)과 AI 연동(섹션 6)도 포함된다.

## 기술 스택

- **프론트엔드:** React, 모바일 우선 반응형 UI
- **백엔드:** Spring Boot + JPA, REST API
- **DB:** PostgreSQL

## 폴더 구조

```
backend/    Spring Boot 서버
frontend/   React 클라이언트
docs/       PRD 등 문서
```

## 구현 원칙

- 일정의 날짜·시간 배분(생성·재조정)은 **AI 없이 규칙 기반 로직**으로 처리한다. AI는 (1) 메모 해석·구조화, (2) 학습 항목 문구와 배치 이유 작성에만 쓴다. (PRD 섹션 6·9)
- 일정 배분 규칙은 **`docs/schedule-rules.md`(승인됨)**를 따른다. 규칙·계수를 바꾸면 이 문서를 먼저 고친다.
- 일정 엔진은 `backend/.../schedule/ScheduleEngine.java`(DB·AI 없는 순수 계산, 생성·재조정 공용). 조정 값은 `ScheduleRules`(기본값 = 문서 5장, `ddaypen.schedule.*`로 변경). 문서 4장 예시는 `ScheduleEngineTest`에 그대로 있다. 규칙을 바꾸면 테스트의 예시도 함께 고친다. 추가 복습(R14)은 종류 `REVIEW` + 이유 코드 `EXTRA_REVIEW`로 구분하고, 기본 배치가 끝난 뒤 남는 시간에만 넣는다(재조정 때 가장 먼저 줄어듦).
- AI 호출은 반드시 `ai/AiGateway.call(사용자, 기능, 요청)`을 거친다. 경로: 본인 키(등록 때 고른 Claude `AnthropicProvider`·Gemini `GeminiProvider`·GPT `OpenAiCompatibleProvider`(OPENAI)) → 서비스 기본 AI(`ddaypen.ai.default.provider`: Gemini 무료 티어 또는 학교 API Gateway `OpenAiCompatibleProvider`(GATEWAY, 개발·시연용). 끔·키나 모델 없음·월 예산 0·429/402/401 잠시 닫힘·서비스 전체 상한·사용자별 하루 한도 확인, 보내기 전 `PiiMasker`로 개인정보 형태 가림) → 막히면 선택지 응답(429/503 + `options`: `ASK_MY_AI`·`CONTINUE_WITHOUT_AI`·`RETRY_TOMORROW`)을 프론트 `components/AiLimitDialog.jsx`가 보여 주고 "내 AI에 물어보기"(기본)나 "AI 없이 규칙으로"로 이어 간다. 호출마다 `ai_usage_logs`에 기록(원문 없음, 게이트웨이는 응답 billing의 실제 비용·차감 크레딧). 수치는 모두 `ddaypen.ai.*` 설정 값(공급자별 모델·주소는 `ddaypen.ai.providers.*`). **기본 프로필은 서비스 기본 AI가 꺼져 있고 `demo` 프로필(`application-demo.properties`)에서만 게이트웨이로 켠다.** 테스트는 `AiTestSupport`의 모의 공급자(gemini·claude·gpt·gatewayAi)를 쓰고 실제 API를 부르지 않는다(HTTP 공급자는 `OpenAiCompatibleProviderTest`가 JDK 모의 서버로). 게이트웨이 잔액·모델 점검은 `node scripts/gateway-check.mjs credits|models`. 실제 키 확인 절차는 `docs/ai-setup.md`.
- 메모(`note/`): 메모마다 `POST /api/notes/{id}/analyze`(mode AI·RULE)로 분석해 메모에 저장(상태 NONE → ANALYZED → CONFIRMED, 같은 입력이면 재사용, 고치면 초기화). AI는 `AiMemoAnalyzer`가 결과를 검증(메모에 없는 근거·항목은 버림, 형식 오류 1회 재시도, 실패 시 기존 값 유지), 규칙은 `RuleMemoAnalyzer` 순수 계산. 프롬프트는 `resources/prompts/memo-analysis.*.txt`(코드에 문구를 두지 않음). 규칙 표현 사전은 `application.yml`의 `ddaypen.memo-rules.*`(한글이라 .properties가 아닌 YAML). **확인 전 결과는 범위 항목·일정에 반영하지 않는다**: `POST /api/notes/{id}/confirm`에서 서버가 반영한다(제안 그대로면 출처 AI·RULE·MY_AI, 사용자가 바꾼 값·직접 추가는 MANUAL, AI가 새로 만든 항목은 AI 또는 MY_AI).
- "내 AI에 물어보기"(`exchange/`): AiProvider가 아닌 별도 흐름. `POST /api/notes/{id}/exchange`(요청 ID + 프롬프트) → 사용자가 AI 채팅 앱에 붙여 넣음 → `POST /api/notes/{id}/exchange/import`(답 붙여 넣기). `ManualExchange`가 요청 ID(사용자·대상에 묶음, 만료, 성공 1회, 입력 지문)·분당 제한·JSON 추출(`PastedJson`)을 맡고, 작업별 프롬프트·스키마는 `ExchangeTask` 구현체(지금은 `note/MemoAnalysisTask`)가 맡는다. 프롬프트는 서비스 AI와 같은 파일 + `prompts/exchange-manual.txt`. 검증은 `MemoAnalysisValidator`(서비스 AI는 LENIENT, 붙여 넣은 답은 STRICT: 틀린 곳을 `problems`로 돌려줌, 근거 못 찾으면 `needsEvidenceCheck`). 서비스 AI 기록·한도·예산과 무관하고, 프롬프트·붙여 넣은 원문은 저장·로그하지 않는다. 수치는 `ddaypen.exchange.*`. AI 앱 열기 버튼은 `pages/notes/aiApps.js`(프리필 확인 결과 주석, PRD 오픈 이슈).
- 일정 API: `POST /api/schedule/preview`(저장 안 함) → `POST /api/schedule/accept`(`previewHash`로 같은 결과인지 서버가 다시 계산해 확인). 생성과 재조정(F8)은 같은 API·같은 엔진이다: 저장된 일정이 있으면 미리보기에 `revision`(사유·요약·바뀐 날만 변경 전·후)이 붙고, 수락할 때만 `ScheduleRevision`(스냅샷·기준 입력, 고치지 않음)을 한 줄 남긴다. 재조정 안내는 `GET /api/schedule/status`(마지막 수락 이후 못 한 항목·시험 날짜·범위·과목·공부 시간 변경). 순수 계산은 `schedule/Revisions`. 항목은 `GET /api/tasks`, 체크·고정은 `PATCH /api/tasks/{id}`. 범위 항목은 과목 저장 때 `exam.scopeItems`로, 또는 `PUT /api/subjects/{id}/scope-items`(목록 전체 교체, AI 분석 확정도 이 API).
- 일정 문구(단계 B, `schedule/TaskPhraser`): 미리보기 때 날짜가 있는 항목(최대 `ddaypen.ai.phrasing.max-tasks`)을 `AiGateway`(`TASK_PHRASING`)로 보내 학습 내용 문구(`detail`)와 배치 이유를 받는다. 근거는 범위 항목 중요도와 확인한 메모의 출제 형태(`NoteService.confirmedFormats`), 메모 원문은 보내지 않음. 프롬프트 `prompts/task-phrasing.*.txt`. 개수·ID·날짜·시간·과목이 하나라도 어긋나면 응답 전체를 버리고 1회 재시도, 그래도 안 되거나 한도·꺼짐·실패면 규칙 문구(`phrasing: RULE`, `phrasingCode`). 받은 문구는 `ScheduleService`가 사용자·previewHash로 메모리에 30분 보관하고 수락 때 그대로 저장한다(AI 재호출 없음). 일정 테스트는 `AiTestSupport`를 꼭 붙인다(테스트 프로필에 키가 있어 안 붙이면 실제 공급자를 부른다).
- 규칙 기반 일정 로직은 AI 호출과 분리한다. AI 한도 소진·장애 시에도 일정 생성·재조정은 동작해야 한다.
- AI 호출은 **서버에서만** 한다. 브라우저에 API 키(서비스 키·사용자 키)를 노출하지 않는다.
- AI 출력은 JSON으로 받아 서버에서 검증한 뒤 저장한다. 실패 시 1회 재시도, 그래도 실패하면 기존 일정을 유지하고 안내한다.
- AI는 메모에 없는 범위·출제 유형을 지어내지 않는다. 모호하면 "확실하지 않음"으로 표시한다.
- 사용자가 확인하지 않은 결과로 일정을 확정하지 않는다(미리보기 후 수락). 완료 항목, 지난 날짜 기록, 고정(잠금) 항목은 재조정에서 바꾸지 않는다.

## 보안 규칙

- 로그인 세션은 DB(Spring Session JDBC, Flyway V13)에 두고 마지막 사용부터 14일 유지한다. 쿠키 속성은 `auth/SecurityConfig.sessionCookie`(HttpOnly·SameSite=Lax, HTTPS 배포 때 `ddaypen.session.secure-cookie=true`). 비밀번호 재설정·계정 삭제 때 `auth/UserSessions.logoutAll`로 모든 기기 세션을 지운다(세션 사용자 이름 = 아이디, `AuthUser.getName()`). 테스트에서 로그인 세션은 `SESSION` 쿠키로 주고받는다(`MockHttpSession`은 안 씀).
- 미인증 계정은 가입 후 15일(`ddaypen.account.unverified-retention-days`) 뒤 `auth/AccountCleanup`이 매일 새벽 4시(한국 시간)에 지운다(만료 토큰도). 서버 한 대 기준.
- 비밀번호는 **해시로만** 저장한다. 원문 저장 금지. 규칙은 8~64자, 공백·한글 불가(ASCII 출력 문자, BCrypt 72바이트 한도).
- 사용자 AI API 키는 **암호화해 저장**하고(AES-256-GCM, `ai/AiKeyCipher`, 마스터 키 `DDAYPEN_AI_KEY_SECRET`), 화면에는 끝 4자리만 보여 주며, 로그에 남기지 않는다.
- 비밀 값(DB 비밀번호, 서비스 AI 키, 암호화 키, 메일 계정 등)은 **환경 변수로만** 다루고 저장소에 커밋하지 않는다. `.env` 류 파일은 커밋 금지.
- 메모 원문은 로그에 남기지 않고, AI에는 필요한 내용만 보낸다.

## 디자인 원칙 (PRD 섹션 7)

- 손으로 쓴 노트·플래너 느낌의 **핸드레터링 스타일**.
- 손글씨 웹폰트는 **제목·버튼 라벨·D-day·강조**에만 쓴다. 학습 항목 본문·시간·숫자는 **읽기 쉬운 기본 글꼴**을 쓴다.
- 과목 구분은 색 + 과목명을 함께 표시한다(색에만 의존 금지).
- 밑줄·동그라미·체크 표시는 SVG 또는 CSS로 구현한다.
- **날짜·시간 입력은 `DateField`·`TimeField`(바텀시트 + 휠 피커)로 통일한다.** 브라우저 기본 `<input type="date|time">`은 쓰지 않는다. 시간은 오전/오후·시·분(5분 단위), 년은 올해부터 `YEARS_AHEAD`(10)년 뒤까지.
- 핸드레터링 효과가 가독성을 해치면 가독성을 우선한다. 터치 영역은 충분히 크게 유지한다.

## 작업 방식

- 단계별로 진행한다(PRD 섹션 11 개발 단계 참고). 각 단계는 **계획을 먼저 보여 주고 사용자 확인을 받은 뒤** 구현한다.
- **한 번에 여러 단계를 진행하지 않는다.**
- 단계가 끝나면 **테스트를 실행해 결과를 보고**한다.
- **단계마다 커밋**한다.

## 빌드·실행·테스트 명령어

사전 요구: JDK 17, Node 20 이상, PostgreSQL(로컬 5432). Windows에서는 `./gradlew` 대신 `.\gradlew.bat`.

### 백엔드 (`backend/`, Spring Boot 4 · Gradle)

- 빌드: `./gradlew build`
- 실행: `./gradlew bootRun` → http://localhost:8080/api/health (서비스 기본 AI 꺼짐). 시연(게이트웨이 AI 켬): `./gradlew bootRun --args="--spring.profiles.active=demo"`
- 테스트: `./gradlew test` (PostgreSQL 없이 H2 메모리 DB로 동작, `test` 프로필)
- DB 스키마: Flyway (`src/main/resources/db/migration`). 엔티티를 바꾸면 새 `V<n>__*.sql`을 추가한다(`ddl-auto=validate`).
- 개발 환경 메일: 실제로 보내지 않고 백엔드 로그에 인증·재설정 링크를 출력한다(`LoggingEmailSender`, `ddaypen.mail.provider=log` 기본, prod에서 log면 시작 실패).

### 프론트엔드 (`frontend/`, Vite · React)

- 설치: `npm install`
- 실행: `npm run dev` → http://localhost:5173 (스타일 확인: `/style`). `/api` 요청은 Vite 프록시가 백엔드(8080)로 넘긴다.
- 빌드: `npm run build`
- 테스트: `npm test` (Vitest)
- 린트: `npm run lint`

### 배포 (Render 웹 + Neon DB, `docs/deploy.md`)

- 한 서버로 서비스: `Dockerfile`이 프론트를 빌드해 `bootJar -PwithFrontend`로 jar의 `static/`에 넣는다. 화면 주소는 `web/SpaConfig`가 `index.html`로, 보안 설정은 `/api/**`만 로그인 필요(그 밖은 프론트 파일). 같은 주소라 CORS 설정 없음.
- `prod` 프로필(`application-prod.properties`): 포트 `${PORT:10000}`, 프록시 헤더 인식, Secure 쿠키, 서비스 AI 끔·월 예산 0. DB는 Neon 무료 PostgreSQL(만료 없음, 쉬면 잠듦이라 `hikari.minimum-idle=0`): `DATABASE_URL`(postgres://·postgresql://)을 시작할 때 JDBC로 바꾼다(`web/DatabaseUrl`, `DDAYPEN_DB_URL`이 있으면 그것이 우선).
- 메일(`mail/`): `ddaypen.mail.provider`(`DDAYPEN_MAIL_PROVIDER`)로 `LoggingEmailSender`(log)·`DisabledEmailSender`(disabled, prod 기본, 토큰 안 남김)·`BrevoEmailSender`(brevo, Brevo HTTPS API, 키 `DDAYPEN_BREVO_API_KEY`·발신 `DDAYPEN_MAIL_FROM`)를 고른다(설정 검사는 `MailProperties`). `AuthService.deliver`는 발송 실패·하루 상한이면 WARN(종류·이유만)만 남기고 가입·요청은 성공(재발송으로 복구). `MailRateLimiter`: 가입·인증 재발송·재설정 요청을 이메일당·IP당 1시간 횟수로 막고(429 `MAIL_RATE_LIMITED`), 발송은 최근 24시간 상한(Brevo 무료 하루 300통 보호). 수치는 `ddaypen.mail.*`, 테스트 프로필은 한도를 크게 둔다. 시연 기간에는 `ddaypen.auth.skip-email-verification=true`(Render 환경 변수 `DDAYPEN_AUTH_SKIP_EMAIL_VERIFICATION`)로 가입 즉시 인증, 미인증 계정은 로그인하며 인증(기본 꺼짐, 시연 뒤 끄기).
- `render.yaml`: 무료 웹(Docker, 오리건, `/api/health`)만. 싱가포르 서버 IP는 Gemini가 지역 오류(400 FAILED_PRECONDITION)로 거절해 옮겼다(`docs/deploy.md` 5.3). `DATABASE_URL`은 `sync: false`(Neon 연결 문자열을 Render 화면에서 직접 넣음), `DDAYPEN_AI_KEY_SECRET`은 Render가 생성. 마이그레이션은 추가만(롤백해도 DB는 안 되돌아감).

### 환경 변수

백엔드는 OS 환경 변수 또는 `backend/.env`(커밋 금지)를 읽는다. 형식은 `backend/.env.example` 참고.

| 이름 | 설명 |
| --- | --- |
| `DDAYPEN_DB_URL` | JDBC URL (예: `jdbc:postgresql://localhost:5432/ddaypen`) |
| `DDAYPEN_DB_USERNAME` | DB 사용자 |
| `DDAYPEN_DB_PASSWORD` | DB 비밀번호 |
| `DDAYPEN_APP_BASE_URL` | 인증·재설정 메일 링크의 프론트 주소 (기본 `http://localhost:5173`) |
| `DDAYPEN_MAIL_PROVIDER` | 메일 발송 방식 `log`(기본)·`disabled`(prod 기본)·`brevo` |
| `DDAYPEN_BREVO_API_KEY` / `DDAYPEN_MAIL_FROM` | Brevo API 키와 Brevo에서 인증한 발신 주소(brevo일 때 필수) |
| `DDAYPEN_AI_DEFAULT_API_KEY` | 서비스 기본 AI(Gemini API 무료 티어) 키. 비우면 무료 AI 없이 규칙 기반 기능만 동작 |
| `DDAYPEN_AI_GATEWAY_API_KEY` | 학교(국립목포대학교) API Gateway 키. `demo` 프로필에서 서비스 기본 AI로 쓴다(개발·시연용, 공개 배포에 넣지 않음) |
| `DDAYPEN_AI_KEY_SECRET` | 사용자 AI 키 암호화용 AES-256 키(base64 32바이트, 예: `openssl rand -base64 32`). 바꾸면 저장된 키를 풀 수 없음 |

## 권한 규칙

- 사용자 데이터 API는 로그인한 사용자 id(`@AuthenticationPrincipal AuthUser`)로만 조회한다. 리포지토리 조회에 항상 userId 조건을 걸고, 남의 데이터는 404로 응답한다(존재 여부를 드러내지 않음).
- "오늘" 기준은 한국 시간(`SubjectService.ZONE`).

## 프론트 디자인 구조

- 디자인 토큰: `frontend/src/styles/tokens.css` (색·글꼴·간격). 새 색·간격은 여기에 추가하고 컴포넌트에서 값을 직접 쓰지 않는다.
- 공통 컴포넌트: `frontend/src/components/ui.jsx` (Button, TextInput(multiline, 비밀번호면 보기 버튼), ChoiceGroup, Checkbox, SubjectTag, Mark, DdayStamp). 팝업·날짜·시간 입력은 `components/pickers.jsx`(Dialog 가운데 팝업, BottomSheet, WheelPicker, DateField, TimeField), 계산은 `components/datetime.js`·`components/dday.js`.
- 색은 토큰만 쓴다(`--color-surface`·`--color-shadow` 포함). 라이트·다크 두 세트가 `tokens.css`에 있고, 화면 모드는 `components/theme.js`(라이트·다크·기기 설정 따름, 기기 저장)로 바꾼다.
- 확인·선택 팝업은 `Dialog`(가운데), 날짜·시간은 `BottomSheet`(아래)를 쓴다. 브라우저 기본 `alert`/`confirm`은 쓰지 않는다.
- 앱 시작: `layout/Launch.jsx`가 스플래시(로고, 매번 약 1.3초)를 보여 주는 동안 로그인 상태를 확인하고, 처음 온 비로그인 사용자는 온보딩(`/welcome`, 4장)으로 보낸다. 로그인 상태는 `layout/session.js`의 `useSession()`으로 읽는다.
- 로그인 후 화면은 `layout/AppShell.jsx` 안에 라우트로 넣는다. **하단 바 5칸: 홈(요약) · 플래너(할 일 목록, F7·F8) · 캘린더(주간·월간 달력) · 과목 · 메모**, 설정은 상단 오른쪽 톱니바퀴. PRD 섹션 8의 하단 탭 4개(오늘·일정·과목·메모)를 사용자 결정(2026-11-18)으로 바꾼 것이다.
- 플래너(`pages/planner/PlannerPages.jsx`: 오늘·날짜별·과목별, 일정 미리보기 `/planner/new`)와 캘린더(`pages/calendar/CalendarPage.jsx`)는 `pages/planner/tasks.js`의 `useTasks()`(불러오기·체크·고정)와 `TaskList`·`ProgressBar`를 같이 쓴다. 홈·과목 탭의 진도율도 같다.
- 로고는 `components/Logo.jsx`(임시, 글자는 실제 텍스트로 한 자씩 떠오름), 아이콘은 `components/icons.jsx`.
- 설정 화면은 박스 6개: 닉네임(맨 위) · 테마 · 학습자 설정(유형은 팝업 선택, 요일별 공부 시간) · AI 연동(`#ai`, 서비스 무료 AI·내 AI에 물어보기 안내, 접어 둔 "고급"에 본인 키(Claude·Gemini·GPT 선택) 등록·해제와 요금 안내) · 계정(아이디·이메일 표시, 로그아웃, 계정 삭제) · 도움말(사용 가이드 `/help/guide`, 개인정보 처리방침 초안 `/help/privacy`).
- 손글씨 폰트: Gaegu (SIL OFL 1.1, Google Fonts)
- 스타일 확인 화면: `/style`
