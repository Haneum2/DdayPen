# CLAUDE.md: 디데이펜 (DdayPen)

> **인공지능활용실습 · 2026학년도 2학기 개인 텀프로젝트**
>
> 이 파일은 두 가지 역할을 합니다.
> 1. **교수님께 제출하는 프로젝트 정리 문서**입니다. 텀프로젝트 공고 "03 수행 방법"의 순서(문제 정의 → 요구사항·핵심 기능 → AI 활용 계획 → 구현 → 테스트 및 오류 수정 → 결과 개선 → 기록·발표)로 정리했습니다(1~7장).
> 2. **AI 코딩 도구(Claude Code)가 작업을 시작할 때마다 읽는 작업 지침**입니다. 개발 내내 AI에게 지킬 규칙을 이 파일로 전달했고, 그 원문은 [부록](#부록-claude-code-작업-지침)에 그대로 남겼습니다.

| 항목 | 내용 |
| --- | --- |
| 결과물 | 모바일 웹앱 https://ddaypen-h628.onrender.com (무료 서버라 15분 동안 접속이 없으면 잠들고, 그 뒤 첫 접속은 1분 정도 걸릴 수 있음) |
| 개발 기간 | 2026-11-17 ~ 2026-12-05 (커밋 44개 이상, 단계마다 커밋) |
| 소스 코드 | https://github.com/Haneum2/DdayPen (공개 저장소) |
| AI 협업 기록 | `docs/ai-log.md` (프롬프트·AI 응답·내 판단·결과를 날짜순으로) |
| 상세 문서 | `docs/PRD.md`(요구사항·변경 이력 v1~v2.16), `docs/schedule-rules.md`(일정 배분 규칙), `docs/ai-setup.md`(AI 키 확인 절차), `docs/deploy.md`(배포 절차) |

---

## 1. 문제 정의

### 해결하려는 문제

시험 기간에 학생은 "무엇을, 언제, 얼마나 공부할지"를 혼자 정해야 합니다. 그런데 판단에 필요한 정보는 여러 곳에 흩어져 있습니다.

- **정보가 흩어져 있다.** 시험 범위와 강조점이 수업 중 구두 안내, 강의자료, 단톡방에 나뉘어 있어 놓치기 쉽습니다.
- **일반 할 일 앱은 시험을 모른다.** 과목별 시험 날짜, 범위, 중요도, 난이도를 반영해 우선순위를 정해 주지 않습니다.
- **계획이 한 번 틀어지면 끝난다.** 하루를 못 지키면 계획 전체를 버리기 쉽고, 남은 일정을 다시 짜는 일이 부담입니다.

### 대상 사용자

- **대학생**(1차 대상이자 첫 테스트 사용자는 개발자 본인). 과목마다 시험 날짜가 다르고, 교수님이 수업 중 말로 알려 주는 범위·강조점이 중요합니다.
- 중·고등학생은 "학습자 유형" 선택으로 확장할 수 있게만 남겨 두었습니다.

**대표 상황:** 기말 3주 전, 과목 4개와 시험 날짜를 등록하고 "교수님이 3장과 5장은 꼭 나온다고 했다"는 메모를 남기면 일별 학습 계획이 만들어집니다. 아파서 하루를 못 지키면 "재조정"으로 남은 날에 다시 나눕니다.

### 핵심 가치

과목, 시험 날짜, 교수님이 말한 중요 정보만 입력하면 **현실적인 일정이 만들어지고, 계획이 어긋나면 다시 조율됩니다.**

---

## 2. 요구사항·핵심 기능

PRD 섹션 4의 MVP 기능입니다(✅ 구현, 🔶 부분 구현, ⬜ 미구현). 기능 8개를 **입력 → AI 분석 → 일정 생성 → 실행 → 재조정**의 한 줄 흐름으로 묶었습니다.

| ID | 기능 | 내용 | 상태 |
| --- | --- | --- | --- |
| F1 | 학습자 프로필 | 학습자 유형, **요일별** 공부 가능 시간 | ✅ |
| F2 | 과목 등록 | 과목명·색·시험 형태·난이도 1~5·학습량 1~5 | ✅ |
| F3 | 시험 정보 | 날짜·시간·범위·비중, 범위를 항목(중요도·분량)으로 나눔 | ✅ |
| F4 | 중요 정보 메모 | 교수님 언급 내용을 자유 텍스트로 여러 개 | ✅ |
| F5 | **AI 메모 분석** | 메모를 범위·중요도·출제 형태·주의사항으로 구조화, 근거 문장 표시, **사용자가 확인한 뒤에만 반영** | 🔶 (구현 완료, 여러 실제 메모로 품질 다듬기는 남음) |
| F6 | **일정 자동 생성** | 규칙 엔진이 날짜·시간을 배분하고, AI가 항목별 학습 문구와 배치 이유를 씀. 미리보기 → 수락 | ✅ |
| F7 | 일정 보기·체크 | 오늘 할 일, 날짜별·과목별 목록, 주간·월간 달력, D-day | ✅ |
| F8 | **일정 재조정** | 못 한 항목·시험 날짜·범위 변경을 감지해 남은 일정을 다시 배치, 바뀐 날만 변경 전·후 비교 | ✅ |

이 밖에 계정(가입·이메일 인증·로그인·비밀번호 재설정), AI 연동(서비스 무료 AI·본인 키·"내 AI에 물어보기"), 배포를 함께 구현했습니다.

**인수 조건(지켜야 할 규칙):** 사용자가 확인하지 않은 AI 결과로 일정을 확정하지 않습니다. 완료한 항목, 지난 날짜, 사용자가 고정한 항목은 재조정에서 바꾸지 않습니다. 시간이 부족하면 몰래 줄이지 않고 부족한 시간과 뺄 후보를 보여 줍니다.

---

## 3. AI 활용 계획

AI를 **두 곳**에서 썼습니다. 하나는 개발 도구, 다른 하나는 앱 안의 기능입니다.

### 3.1 개발 도구: Claude Code

| 사용 단계 | 사용 방법 |
| --- | --- |
| 기획 | PRD를 읽혀 요약하게 하고, 서로 충돌하거나 빠진 부분을 찾게 함 → PRD v2로 정리 |
| 설계 | 코드를 쓰기 전에 **설계 문서만** 먼저 만들게 함(예: 일정 배분 규칙 `docs/schedule-rules.md`) → 직접 검토·수정 후 승인 |
| 구현 | 단계마다 "계획을 먼저 보여 주고 내 확인을 받은 뒤 구현"하게 함 |
| 검증 | 테스트 작성·실행 결과를 보고하게 하고, 내가 정한 **완료 기준 체크리스트**로 충족 여부를 평가하게 함 |
| 오류 수정 | 오류 화면·서버 로그를 붙여 넣고 원인부터 설명하게 한 뒤 수정 |
| 배포 | 배포 설정과 절차 문서를 쓰게 하고, 실제 배포·키 입력은 내가 직접 함 |

**프롬프트 전략**

1. **규칙을 파일로 고정한다.** 매번 같은 말을 반복하지 않도록 기술 스택·보안 규칙·작업 방식을 이 CLAUDE.md에 적어 두고, 모든 요청을 "CLAUDE.md와 docs/PRD.md의 섹션 N을 읽고 시작해"로 시작했습니다.
2. **계획 → 확인 → 구현.** "계획을 먼저 보여 주고 내 확인을 받은 뒤 구현해"를 매번 넣어, AI가 혼자 범위를 넓히지 못하게 했습니다.
3. **추측 금지, 공식 문서 확인.** 외부 API는 "공식 문서를 직접 확인해서 호출 방식을 맞춰. 추측하지 말고, 확실하지 않으면 내게 물어봐"라고 요청했습니다.
4. **선택은 내가 한다.** 공급자·로그인 방식·암호화 방식처럼 갈림길이 있으면 "장단점을 비교해 추천하고 내 선택을 받아"라고 요청했습니다.
5. **완료 기준을 먼저 쓴다.** 기능마다 체크리스트를 만들어 "완료 기준에 충족하는지만 평가해 줘"로 검증했습니다.

**실제 프롬프트 예시** (원문 일부)

> 일정 배분 규칙 설계 (2026-11-17)
> "이번에는 코드를 쓰지 말고 일정 배분 규칙 설계 문서만 만들어줘. … 각 규칙마다 이유와 수치 예시를 넣고, 내가 바꿀 수 있는 값(가중치 등)은 따로 표로 정리해. 결과는 docs/schedule-rules.md로 만들고 내가 승인하기 전까지 구현하지 마."

> 오류 원인 분석 (2026-11-17)
> "일정 엔진의 배치 방식에 문제가 있어. 시험일까지 12일 이상 남았는데 학습 과제가 등록일 기준 앞쪽 날짜에 몰리고 뒤쪽이 비어 있어. 1. 먼저 현재 엔진이 날짜를 어떻게 배치하는지 코드와 docs/schedule-rules.md를 확인하고, 앞쪽 몰림의 원인을 설명해 줘. …"

> 완료 기준 평가 (2026-11-17)
> "완료 기준에 충족하는지만 평가해 줘 [ ] 시험까지 60일이고 하루 공부 시간이 충분한 과목에서 일정 중간이 비지 않고 … [ ] 엔진 테스트가 모두 통과하고, 엔진 코드에 DB·AI 의존성이 없다."

> 공급자 비교 (2026-11-18)
> "무료 티어가 있는 Gemini API와 Groq를 공식 문서로 비교해. 무료 한도, 카드 등록 필요 여부, 무료 티어에서 요청 데이터를 학습에 쓰는지 … 표로 정리하고 하나를 추천해. … 내가 고르기 전에는 구현하지 마."

### 3.2 앱 안의 AI 기능

**설계 원칙: 날짜·시간 계산은 AI에 맡기지 않는다.**

| 맡는 일 | 담당 | 이유 |
| --- | --- | --- |
| 일정의 날짜·시간 배분(생성·재조정) | **규칙 엔진**(AI 없음) | 같은 입력이면 같은 결과(재현성), 하루 시간 상한을 정확히 지킴, AI 한도·장애에도 일정 기능은 동작 |
| 메모 해석·구조화(F5) | AI | 자유 텍스트 이해는 규칙으로 어려움 |
| 학습 문구·배치 이유(F6) | AI | 메모 근거를 자연스러운 문장으로 설명 |

**AI가 틀릴 때를 대비한 장치**

- AI 출력은 **JSON으로 받아 서버가 검증**합니다. 메모에 없는 근거나 항목, 날짜·시간·항목 수를 바꾼 응답은 버리고, 1회 재시도 후에도 실패하면 규칙 문구를 씁니다.
- 모호하면 "확실하지 않음"으로 표시하고, **사용자가 확인한 결과만** 일정에 반영합니다.
- 보내기 전에 개인정보 형태(전화번호·이메일 등)를 가리고, 메모 원문은 로그에 남기지 않습니다.

**사용하는 AI (호출 순서)**

1. 사용자 본인 API 키(Claude·Gemini·GPT 중 선택, 암호화 저장)
2. 서비스 무료 AI: Gemini API 무료 티어(`gemini-3.5-flash-lite`). 시연 때는 학교 API Gateway(`gpt-6-luna`)
3. 한도가 끝나면 선택지: **"내 AI에 물어보기"**(프롬프트를 복사해 ChatGPT·Claude·Gemini 앱에 붙여 넣고 답을 다시 붙여 넣는 방식, 서비스 비용 0) 또는 **AI 없이 규칙으로**

---

## 4. 구현

### 개발 환경

| 구분 | 사용 기술 |
| --- | --- |
| 프론트엔드 | React(Vite), 모바일 우선 반응형, 손글씨 폰트 Gaegu(SIL OFL) |
| 백엔드 | Spring Boot 4 + JPA, REST API, Flyway(DB 스키마 관리) |
| DB | PostgreSQL 17 (배포: Neon 무료) |
| 배포 | Render 무료 웹 서비스(Docker, 미국 오리건), 메일 발송 Brevo |
| AI | Claude Code(개발), Gemini API·학교 API Gateway·Claude·GPT(앱 기능) |

### 단계별 진행 (PRD 섹션 11)

| 단계 | 날짜 | 내용 | 주요 커밋 |
| --- | --- | --- | --- |
| 0. 기획 | 11-17 | PRD 요약·충돌 점검, CLAUDE.md 작성 | `3bc0722` |
| 1. 기반 | 11-17~18 | 프로젝트 세팅, 핸드레터링 디자인, 계정·로그인, 과목·시험(F1~F3), 날짜·시간 휠 피커 | `3bc0722` `335175d` `c34b27e` |
| 2. 규칙 일정 | 11-18 | 배분 규칙 설계 → 승인 → 일정 엔진·플래너·캘린더(F6 기본, F7) | `f0cffb7` `e1f7a44` `6cc1720` |
| 3. AI 분석 | 11-19 | AI 연동 계층, 메모(F4)·메모 분석(F5), 내 AI에 물어보기, 학교 게이트웨이 | `9f20465` `70b02aa` `66666cc` `3b6db29` |
| 4. AI 문구 | 11-19 | 항목별 학습 문구·배치 이유(F6 완성) | `6c00fad` |
| 5. 재조정 | 11-19 | 변경 감지·변경 전후 비교·이력(F8) | `c2e6864` |
| 6. 마무리 | 11-19~12-02 | 보안 점검, 세션 DB 저장, 배포, DB·메일·서버 지역 이전 | `048ad33` `42e159f` `63e5827` `04442d8` `7d3463f` |

### AI가 만든 결과를 직접 검토하고 바꾼 예

| 단계 | AI 제안 | 내 검토·판단 | 결과 |
| --- | --- | --- | --- |
| 일정 규칙 설계 | 하루 기준 시각, 입력 요소 "자신감(1~5)" | "자신감"은 뜻이 모호함 → **"학습량(지금까지 공부한 정도)"**으로 바꾸고 기준 시각은 22시로 | `e1f7a44` |
| 화면 구성 | PRD의 하단 탭 4개(오늘·일정·과목·메모) | 직접 써 보니 부족 → **하단 바 5칸**(홈·플래너·캘린더·과목·메모), 설정은 톱니바퀴, 스플래시·온보딩 추가 | `3d4096d` |
| 입력 UI | 브라우저 기본 날짜 입력 | 휴대폰에서 불편 → **바텀시트 + 휠 피커**로 통일 | `c34b27e` |
| 서비스 AI | 처음엔 Claude API(유료) | "돈을 쓰지 않는 방법"을 물어 **Gemini 무료 티어**로 바꾸고, 꺼져도 규칙으로 동작하게 | `ed08225` |
| 본인 키 | API 키 등록 방식 | 학생이 API 키를 만들기는 현실적으로 어려움 → **"내 AI에 물어보기"**(복사·붙여 넣기) 추가 | `66666cc` |
| 시연 모델 | 학교 게이트웨이 모델 후보 11개 표 | 비용·품질 비교로 `claude-haiku-5-5` → `gpt-6-luna`로 최종 선택 | `78370f9` `d24e7ac` |

---

## 5. 테스트 및 오류 수정

### 검증 방법

- **자동 테스트:** 백엔드 212개(JUnit, H2 메모리 DB), 프론트 90개(Vitest). 모두 통과(2026-12-02 기준).
- **문서와 코드 일치:** `docs/schedule-rules.md` 4장의 계산 예시를 `ScheduleEngineTest`에 그대로 넣어, 규칙을 바꾸면 테스트도 같이 바뀌게 했습니다.
- **AI는 모의 공급자로 테스트:** 정상 응답, 날짜 변조 시도, 한도 소진, 형식 오류를 실제 API 없이 확인합니다. 실제 키 품질 확인은 `docs/ai-setup.md` 절차로 따로 했습니다.
- **완료 기준 체크리스트:** 단계마다 직접 쓴 기준으로 AI에게 충족 여부를 평가시키고, 화면은 직접 써 보며 확인했습니다.
- **배포 후 확인:** 상태 확인 API(`/api/health` → `{"status":"UP","db":"UP"}`), 가입 인증 메일 수신, 메모 AI 분석 성공 로그.

### 주요 오류와 해결 과정

| 증상 | 원인 분석 | 해결 | 커밋 |
| --- | --- | --- | --- |
| 시험이 30일 뒤인데 공부가 앞쪽에 몰림 | 남은 기간을 나누는 기준이 없었고, 한 과목이 부족할 때 다른 과목까지 앞날로 당기는 2차 배정이 있었음 | 남은 기간을 **학습·복습·여유·총정리 구간(55·25·10·10%)**으로 나눠 고르게 배분 | `7bec9c0` |
| 시험이 두 달 남으면 중간이 빔 | 필요한 시간보다 쓸 수 있는 시간이 훨씬 많음 | 여유가 클 때만 **1·3·7·14일 간격 추가 복습**(재조정 때 가장 먼저 줄어듦) | `5d22a6e` |
| 하루 30분으로 설정하면 일정이 안 생김 | 여유를 남기고 나면 하루 가용이 20분이라, 최소 단위(30분) 항목을 하나도 시작하지 못함 | 하루 가용이 30분 미만이면 그 가용을 최소 단위로 | `5d22a6e` |
| 메모 목록이 500 오류 | 새 필드(`needsEvidenceCheck`)가 없는 예전 분석 결과를 읽지 못함 | 없는 필드는 기본값으로 읽기 | `738db09` |
| AI 일정 미리보기에서 "일정을 계산하지 못했어요" | AI 호출(수 초)이 **읽기 전용 DB 트랜잭션 안**에서 실행됨 | AI 호출을 트랜잭션 밖으로 분리 | `3d55ffa` |
| 첫 배포 빌드 실패(Permission denied) | Windows에서 커밋한 `gradlew`에 실행 권한이 없음 | 실행 권한 추가 + `sh ./gradlew` | `f37d05d` |
| 배포 DB가 30일 뒤 만료 예정 | Render 무료 PostgreSQL의 정책 | **Neon 무료 PostgreSQL**(만료 없음)로 옮기고 행 수 비교로 검증 | `63e5827` |
| 배포 서버에서 인증 메일을 보낼 수 없음 | Render 무료 서버가 SMTP 포트를 막음 | **Brevo HTTPS API**로 발송, 실패해도 가입은 성공(재발송으로 복구), 요청 횟수 제한 | `04442d8` |
| 배포 후 메모 AI가 "AI 응답을 받지 못했어요" | AI의 첫 추측은 "키 문제"였으나 **로그에 근거가 없었음** → 거절 이유를 로그에 남기게 고쳐 다시 확인 → `400 FAILED_PRECONDITION: User location is not supported`(싱가포르 서버 IP를 Gemini가 거절) | 서버 지역을 **미국 오리건**으로 옮김. 우회 프록시는 Google 약관 문제로 쓰지 않기로 결정 | `3aa3eaa` `7d3463f` |

마지막 사례에서 배운 점: AI의 첫 진단이 틀릴 수 있어서, **추측으로 고치기 전에 원인을 확인할 수 있는 로그부터 남기게** 했습니다.

---

## 6. 결과 개선

| 개선 | 내용 |
| --- | --- |
| 운영비 0원 구조 | 무료 AI(Gemini) + 무료 서버(Render) + 무료 DB(Neon) + 무료 메일(Brevo, 하루 300통). AI 월 예산 상한·사용자별 하루 한도·서비스 전체 상한으로 과금을 막음 |
| AI 없이도 동작 | AI가 꺼지거나 한도가 끝나도 규칙 기반으로 메모 분석·일정 생성·재조정이 됨 |
| 비용 없는 AI 경로 | "내 AI에 물어보기": 사용자가 쓰는 AI 채팅 앱으로 분석하고, 붙여 넣은 답은 서버가 전부 다시 검증 |
| 보안 점검 | AI에게 점검 항목(키 노출, 남의 데이터 접근, 인증 우회 등)을 주고 점검시킨 뒤 반영: 사용자 API 키 AES-256-GCM 암호화, 남의 데이터는 404, 로그인 세션 DB 저장(14일)과 재설정 때 모든 기기 로그아웃, 미인증 계정 15일 뒤 자동 삭제 |
| 사용성 | 다크 모드, 휠 피커, 삭제 확인 팝업, 임박 시험 경고(오늘 시험·22시 이후 내일 시험) |

---

## 7. 기록·발표

### AI 협업 기록이 남아 있는 곳

| 기록 | 위치 |
| --- | --- |
| 요구사항이 바뀐 이유와 시점 | `docs/PRD.md` 변경 이력(v1~v2.16) |
| 날짜순 프롬프트·응답·판단 | `docs/ai-log.md` |
| 단계별 결과 | Git 커밋 기록(단계마다 1개 이상, 메시지에 무엇을 왜 바꿨는지) |
| AI에게 준 작업 규칙 | 이 파일의 [부록](#부록-claude-code-작업-지침) |
| 설계 문서(승인 후 구현) | `docs/schedule-rules.md` |
| 실제 키 확인·모델 비교 | `docs/ai-setup.md`, PRD 오픈 이슈 |
| 배포·오류 대응 절차 | `docs/deploy.md`(5.3 Gemini 지역 오류 포함) |

### AI 활용 범위

- **AI(Claude Code)가 한 일:** 코드·테스트·설계 문서·배포 문서의 초안 작성, 테스트 실행, 오류 원인 분석.
- **내가 한 일:** 문제 정의와 PRD, 단계별 요청(프롬프트)과 완료 기준 작성, 계획 검토·승인, 설계 수정 결정(3·4장 표), 직접 실행해 확인, API 키·DB·배포 설정 입력.
- 외부 라이브러리와 폰트는 공식 배포본을 썼습니다(Gaegu: SIL OFL 1.1).

### 남은 한계 (정확히 밝힙니다)

- **F5 품질:** 메모 분석은 동작하지만, 여러 실제 메모로 한국어 품질을 다듬는 작업은 남았습니다.
- **무료 인프라의 제약:** 첫 접속이 느리고(서버 잠듦), Gemini 무료 티어는 요청 내용이 Google 제품 개선에 쓰일 수 있으며 18세 미만 서비스에는 쓸 수 없습니다(중·고등학생 확장 전에 정리 필요).
- **미구현:** 과목별 학습 조언(F9), 알림(F10), 재조정 이력 보기 화면, 과목당 시험 여러 개.
- **검증 범위:** 실제 학생 여러 명의 시험 기간 테스트는 아직 하지 못했습니다. 개인정보 처리방침은 초안입니다.

---

# 부록: Claude Code 작업 지침

아래는 Claude Code가 작업할 때 따르는 규칙입니다. 개발 중에 계속 고쳐 왔고, 상세 요구사항은 `docs/PRD.md`를 기준으로 합니다.

## 구현 원칙

- 일정의 날짜·시간 배분(생성·재조정)은 **AI 없이 규칙 기반 로직**으로 처리한다. AI는 (1) 메모 해석·구조화, (2) 학습 항목 문구와 배치 이유 작성에만 쓴다. (PRD 섹션 6·9)
- 일정 배분 규칙은 **`docs/schedule-rules.md`(승인됨)**를 따른다. 규칙·계수를 바꾸면 이 문서를 먼저 고친다.
- 일정 엔진은 `backend/.../schedule/ScheduleEngine.java`(DB·AI 없는 순수 계산, 생성·재조정 공용). 조정 값은 `ScheduleRules`(기본값 = 문서 5장, `ddaypen.schedule.*`로 변경). 문서 4장 예시는 `ScheduleEngineTest`에 그대로 있다. 규칙을 바꾸면 테스트의 예시도 함께 고친다. 추가 복습(R14)은 종류 `REVIEW` + 이유 코드 `EXTRA_REVIEW`로 구분하고, 기본 배치가 끝난 뒤 남는 시간에만 넣는다(재조정 때 가장 먼저 줄어듦).
- AI 호출은 반드시 `ai/AiGateway.call(사용자, 기능, 요청)`을 거친다. 경로: 본인 키(등록 때 고른 Claude `AnthropicProvider`·Gemini `GeminiProvider`·GPT `OpenAiCompatibleProvider`(OPENAI)) → 서비스 기본 AI(`ddaypen.ai.default.provider`: Gemini 무료 티어 또는 학교 API Gateway `OpenAiCompatibleProvider`(GATEWAY, 개발·시연용). 끔·키나 모델 없음·월 예산 0·429/402/401 잠시 닫힘·서비스 전체 상한·사용자별 하루 한도 확인, 보내기 전 `PiiMasker`로 개인정보 형태 가림) → 막히면 선택지 응답(429/503 + `options`: `ASK_MY_AI`·`CONTINUE_WITHOUT_AI`·`RETRY_TOMORROW`)을 프론트 `components/AiLimitDialog.jsx`가 보여 주고 "내 AI에 물어보기"(기본)나 "AI 없이 규칙으로"로 이어 간다. 호출마다 `ai_usage_logs`에 기록(원문 없음, 게이트웨이는 응답 billing의 실제 비용·차감 크레딧). 수치는 모두 `ddaypen.ai.*` 설정 값(공급자별 모델·주소는 `ddaypen.ai.providers.*`). **기본 프로필은 서비스 기본 AI가 꺼져 있고 `demo` 프로필(`application-demo.properties`)에서만 게이트웨이로 켠다.** 운영(Render)은 환경 변수로 Gemini 무료 티어를 켠다(`docs/deploy.md`). 테스트는 `AiTestSupport`의 모의 공급자(gemini·claude·gpt·gatewayAi)를 쓰고 실제 API를 부르지 않는다(HTTP 공급자는 `OpenAiCompatibleProviderTest`가 JDK 모의 서버로). 게이트웨이 잔액·모델 점검은 `node scripts/gateway-check.mjs credits|models`. 실제 키 확인 절차는 `docs/ai-setup.md`.
- Gemini 거절은 `GeminiProvider`가 상태·이유(키 형태는 가림)를 WARN으로 남기고, 틀린 키(400 `API_KEY_INVALID`)는 AUTH로 분류한다.
- 메모(`note/`): 메모마다 `POST /api/notes/{id}/analyze`(mode AI·RULE)로 분석해 메모에 저장(상태 NONE → ANALYZED → CONFIRMED, 같은 입력이면 재사용, 고치면 초기화). AI는 `AiMemoAnalyzer`가 결과를 검증(메모에 없는 근거·항목은 버림, 형식 오류 1회 재시도, 실패 시 기존 값 유지), 규칙은 `RuleMemoAnalyzer` 순수 계산. 프롬프트는 `resources/prompts/memo-analysis.*.txt`(코드에 문구를 두지 않음). 규칙 표현 사전은 `application.yml`의 `ddaypen.memo-rules.*`(한글이라 .properties가 아닌 YAML). **확인 전 결과는 범위 항목·일정에 반영하지 않는다**: `POST /api/notes/{id}/confirm`에서 서버가 반영한다(제안 그대로면 출처 AI·RULE·MY_AI, 사용자가 바꾼 값·직접 추가는 MANUAL, AI가 새로 만든 항목은 AI 또는 MY_AI).
- "내 AI에 물어보기"(`exchange/`): AiProvider가 아닌 별도 흐름. `POST /api/notes/{id}/exchange`(요청 ID + 프롬프트) → 사용자가 AI 채팅 앱에 붙여 넣음 → `POST /api/notes/{id}/exchange/import`(답 붙여 넣기). `ManualExchange`가 요청 ID(사용자·대상에 묶음, 만료, 성공 1회, 입력 지문)·분당 제한·JSON 추출(`PastedJson`)을 맡고, 작업별 프롬프트·스키마는 `ExchangeTask` 구현체(지금은 `note/MemoAnalysisTask`)가 맡는다. 프롬프트는 서비스 AI와 같은 파일 + `prompts/exchange-manual.txt`. 검증은 `MemoAnalysisValidator`(서비스 AI는 LENIENT, 붙여 넣은 답은 STRICT: 틀린 곳을 `problems`로 돌려줌, 근거 못 찾으면 `needsEvidenceCheck`). 서비스 AI 기록·한도·예산과 무관하고, 프롬프트·붙여 넣은 원문은 저장·로그하지 않는다. 수치는 `ddaypen.exchange.*`. AI 앱 열기 버튼은 `pages/notes/aiApps.js`(프리필 확인 결과 주석, PRD 오픈 이슈).
- 일정 API: `POST /api/schedule/preview`(저장 안 함) → `POST /api/schedule/accept`(`previewHash`로 같은 결과인지 서버가 다시 계산해 확인). 생성과 재조정(F8)은 같은 API·같은 엔진이다: 저장된 일정이 있으면 미리보기에 `revision`(사유·요약·바뀐 날만 변경 전·후)이 붙고, 수락할 때만 `ScheduleRevision`(스냅샷·기준 입력, 고치지 않음)을 한 줄 남긴다. 재조정 안내는 `GET /api/schedule/status`(마지막 수락 이후 못 한 항목·시험 날짜·범위·과목·공부 시간 변경). 순수 계산은 `schedule/Revisions`. 항목은 `GET /api/tasks`, 체크·고정은 `PATCH /api/tasks/{id}`. 범위 항목은 과목 저장 때 `exam.scopeItems`로, 또는 `PUT /api/subjects/{id}/scope-items`(목록 전체 교체, AI 분석 확정도 이 API).
- 일정 문구(단계 B, `schedule/TaskPhraser`): 미리보기 때 날짜가 있는 항목(최대 `ddaypen.ai.phrasing.max-tasks`)을 `AiGateway`(`TASK_PHRASING`)로 보내 학습 내용 문구(`detail`)와 배치 이유를 받는다. 근거는 범위 항목 중요도와 확인한 메모의 출제 형태(`NoteService.confirmedFormats`), 메모 원문은 보내지 않음. 프롬프트 `prompts/task-phrasing.*.txt`. 개수·ID·날짜·시간·과목이 하나라도 어긋나면 응답 전체를 버리고 1회 재시도, 그래도 안 되거나 한도·꺼짐·실패면 규칙 문구(`phrasing: RULE`, `phrasingCode`). 받은 문구는 `ScheduleService`가 사용자·previewHash로 메모리에 30분 보관하고 수락 때 그대로 저장한다(AI 재호출 없음). AI 호출은 DB 트랜잭션 밖에서 한다. 일정 테스트는 `AiTestSupport`를 꼭 붙인다(테스트 프로필에 키가 있어 안 붙이면 실제 공급자를 부른다).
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

## 권한 규칙

- 사용자 데이터 API는 로그인한 사용자 id(`@AuthenticationPrincipal AuthUser`)로만 조회한다. 리포지토리 조회에 항상 userId 조건을 걸고, 남의 데이터는 404로 응답한다(존재 여부를 드러내지 않음).
- "오늘" 기준은 한국 시간(`SubjectService.ZONE`).

## 작업 방식

- 단계별로 진행한다(PRD 섹션 11 개발 단계 참고). 각 단계는 **계획을 먼저 보여 주고 사용자 확인을 받은 뒤** 구현한다.
- **한 번에 여러 단계를 진행하지 않는다.**
- 단계가 끝나면 **테스트를 실행해 결과를 보고**한다.
- **단계마다 커밋**한다.
- 설계를 바꾸면 `docs/PRD.md` 변경 이력과 이 파일을 함께 고친다(AI 협업 기록이 된다).

## 디자인 원칙 (PRD 섹션 7)

- 손으로 쓴 노트·플래너 느낌의 **핸드레터링 스타일**.
- 손글씨 웹폰트는 **제목·버튼 라벨·D-day·강조**에만 쓴다. 학습 항목 본문·시간·숫자는 **읽기 쉬운 기본 글꼴**을 쓴다.
- 과목 구분은 색 + 과목명을 함께 표시한다(색에만 의존 금지).
- 밑줄·동그라미·체크 표시는 SVG 또는 CSS로 구현한다.
- **날짜·시간 입력은 `DateField`·`TimeField`(바텀시트 + 휠 피커)로 통일한다.** 브라우저 기본 `<input type="date|time">`은 쓰지 않는다. 시간은 오전/오후·시·분(5분 단위), 년은 올해부터 `YEARS_AHEAD`(10)년 뒤까지.
- 핸드레터링 효과가 가독성을 해치면 가독성을 우선한다. 터치 영역은 충분히 크게 유지한다.

## 프론트 구조

- 디자인 토큰: `frontend/src/styles/tokens.css` (색·글꼴·간격). 새 색·간격은 여기에 추가하고 컴포넌트에서 값을 직접 쓰지 않는다.
- 공통 컴포넌트: `frontend/src/components/ui.jsx` (Button, TextInput(multiline, 비밀번호면 보기 버튼), ChoiceGroup, Checkbox, SubjectTag, Mark, DdayStamp). 팝업·날짜·시간 입력은 `components/pickers.jsx`(Dialog 가운데 팝업, BottomSheet, WheelPicker, DateField, TimeField), 계산은 `components/datetime.js`·`components/dday.js`.
- 색은 토큰만 쓴다(`--color-surface`·`--color-shadow` 포함). 라이트·다크 두 세트가 `tokens.css`에 있고, 화면 모드는 `components/theme.js`(라이트·다크·기기 설정 따름, 기기 저장)로 바꾼다.
- 확인·선택 팝업은 `Dialog`(가운데), 날짜·시간은 `BottomSheet`(아래)를 쓴다. 브라우저 기본 `alert`/`confirm`은 쓰지 않는다.
- 앱 시작: `layout/Launch.jsx`가 스플래시(로고, 매번 약 1.3초)를 보여 주는 동안 로그인 상태를 확인하고, 처음 온 비로그인 사용자는 온보딩(`/welcome`, 4장)으로 보낸다. 로그인 상태는 `layout/session.js`의 `useSession()`으로 읽는다.
- 로그인 후 화면은 `layout/AppShell.jsx` 안에 라우트로 넣는다. **하단 바 5칸: 홈(요약) · 플래너(할 일 목록, F7·F8) · 캘린더(주간·월간 달력) · 과목 · 메모**, 설정은 상단 오른쪽 톱니바퀴. PRD 섹션 8의 하단 탭 4개(오늘·일정·과목·메모)를 사용자 결정(2026-11-18)으로 바꾼 것이다.
- 플래너(`pages/planner/PlannerPages.jsx`: 오늘·날짜별·과목별, 일정 미리보기 `/planner/new`)와 캘린더(`pages/calendar/CalendarPage.jsx`)는 `pages/planner/tasks.js`의 `useTasks()`(불러오기·체크·고정)와 `TaskList`·`ProgressBar`를 같이 쓴다. 홈·과목 탭의 진도율도 같다.
- 로고는 `components/Logo.jsx`(임시, 글자는 실제 텍스트로 한 자씩 떠오름), 아이콘은 `components/icons.jsx`.
- 설정 화면은 박스 6개: 닉네임(맨 위) · 테마 · 학습자 설정(유형은 팝업 선택, 요일별 공부 시간) · AI 연동(`#ai`, 서비스 무료 AI·내 AI에 물어보기 안내, 접어 둔 "고급"에 본인 키(Claude·Gemini·GPT 선택) 등록·해제와 요금 안내) · 계정(아이디·이메일 표시, 로그아웃, 계정 삭제) · 도움말(사용 가이드 `/help/guide`, 개인정보 처리방침 초안 `/help/privacy`).
- 손글씨 폰트: Gaegu (SIL OFL 1.1, Google Fonts). 스타일 확인 화면: `/style`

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
- `prod` 프로필(`application-prod.properties`): 포트 `${PORT:10000}`, 프록시 헤더 인식, Secure 쿠키, 서비스 AI 끔·월 예산 0(운영은 환경 변수로 켬). DB는 Neon 무료 PostgreSQL(만료 없음, 쉬면 잠듦이라 `hikari.minimum-idle=0`): `DATABASE_URL`(postgres://·postgresql://)을 시작할 때 JDBC로 바꾼다(`web/DatabaseUrl`, `DDAYPEN_DB_URL`이 있으면 그것이 우선).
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
