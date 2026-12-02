# 배포 (Render)

디데이펜을 Render(웹 서버)와 Neon(DB)에 올려 휴대폰 브라우저에서 쓰는 절차다. **명령은 직접 실행한다.** 비밀 값은 Render 화면의 환경 변수에만 넣고 저장소에는 넣지 않는다.

## 1. 구성 (2026-11-19 결정)

| 항목 | 선택 | 메모 |
| --- | --- | --- |
| 웹 서버 | Render 무료 웹 서비스(Docker), **오리건(미국 서부) 리전** | 처음엔 싱가포르였으나 Gemini API가 그 서버 IP를 지원 지역이 아니라고 거절해 옮겼다(2026-12-02, 5.3) |
| DB | **Neon 무료 PostgreSQL 17**, AWS US West 2(오리건) 리전 (2026-12-02 결정, 웹 서버와 같은 지역) | 만료가 없다. 처음엔 Render 무료 DB였으나 30일 만료 때문에 옮겼다(6.3) |
| 구조 | **한 서버로 묶기** | `Dockerfile`이 프론트를 빌드해 백엔드 jar의 `static/`에 넣는다. 주소가 하나라 CORS가 필요 없다 |
| 메일 | **Brevo HTTPS API** (2026-12-02) | 무료 웹 서비스는 메일 포트(465·587)가 막혀 있어 HTTPS API로 보낸다. 켜기 전(기본 `disabled`)에는 인증 생략 스위치나 관리자 인증 처리(5.2) |
| 서비스 AI | **Gemini 무료 티어** (환경 변수로 켬, 5.3) | 막히면 규칙 분석·내 AI에 물어보기로 이어 간다. 학교 게이트웨이는 학교 확인 전까지 demo에서만 |

**무료 플랜의 한계 (Render 문서 기준, 2026-11-19 확인)**

- 웹 서비스: 15분 동안 요청이 없으면 잠들고, 다음 첫 접속에 약 1분이 걸린다. 월 750시간까지 쓸 수 있다.
  - 새벽 4시 미인증 계정 정리 같은 예약 작업은 서버가 잠들어 있으면 그날 건너뛴다.
- DB(Neon 무료, Neon 문서 기준 2026-12-02 확인): **만료 없음.** 프로젝트당 저장 1GB, 월 계산 100 CU-시간. 5분 동안 쓰지 않으면 잠들고 다음 요청 때 깨어난다(잠든 동안은 계산 시간을 쓰지 않음).
  - 1GB를 넘으면 쓰기가 실패한다. 글자 데이터만 저장하므로 사용자가 적으면 충분하다.
  - 서버가 놀 때 연결을 붙잡지 않도록 prod에서 `spring.datasource.hikari.minimum-idle=0`. Render 웹이 잠들면 DB도 곧 잠든다.
  - 자동 백업은 짧은 복원 기간뿐이니, 새 마이그레이션 배포·시연 전에는 직접 덤프한다(6.3).
- 계속 운영하려면 유료 웹(메일 가능)으로 바꾸고, 사용량이 늘면 Neon 유료(쓴 만큼 냄)로 바꾼다. 요금은 각 요금표에서 확인한다.

## 2. 환경 변수

Render 대시보드 → 서비스 `ddaypen` → **Environment**에서 넣는다. `render.yaml`로 만들면 아래 표의 "자동" 값은 Render가 채우고, `DATABASE_URL`은 처음 만들 때 화면에서 묻는다.

| 이름 | 값 | 넣는 방법 |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `prod` | 자동(`render.yaml`·`Dockerfile`) |
| `DATABASE_URL` | Neon 연결 문자열 | **직접.** Neon → Connect에서 복사한 `postgresql://…?sslmode=require` 한 줄(비밀 값). 서버가 시작할 때 JDBC 주소로 바꿔 쓴다 |
| `DDAYPEN_AI_KEY_SECRET` | (비움) | 자동. Render가 무작위 base64 32바이트로 한 번 만든다. **바꾸거나 지우면 사용자가 등록한 AI 키를 풀 수 없다** |
| `DDAYPEN_APP_BASE_URL` | (비움) | 선택. 비우면 Render 주소(`RENDER_EXTERNAL_URL`, 예: `https://ddaypen.onrender.com`). 자체 도메인을 쓸 때만 넣는다 |
| `DDAYPEN_DB_URL` / `DDAYPEN_DB_USERNAME` / `DDAYPEN_DB_PASSWORD` | (비움) | 쓰지 않는다. 다른 DB를 직접 연결할 때만 넣고, 그러면 `DATABASE_URL`보다 우선한다 |
| `DDAYPEN_AI_DEFAULT_API_KEY` | Gemini 키 | 서비스 AI를 켤 때 다른 `DDAYPEN_AI_DEFAULT_*` 값과 함께(5.3) |
| `DDAYPEN_AI_GATEWAY_API_KEY` | (비움) | **넣지 않는다**(학교 게이트웨이는 공개 서비스 사용 확인 전) |
| `PORT` | (비움) | 넣지 않는다. Render는 10000번으로 보내고 앱도 기본 10000이다 |
| `DDAYPEN_MAIL_PROVIDER` | (비움) 또는 `brevo` | 비우면 `disabled`(보내지 않음). 메일을 켤 때 `brevo`(5.2). prod에서 `log`는 시작 실패 |
| `DDAYPEN_BREVO_API_KEY` | (비움) | 메일을 켤 때만. Brevo API 키(비밀 값, 5.2) |
| `DDAYPEN_MAIL_FROM` | (비움) | 메일을 켤 때만. Brevo에서 인증한 발신 주소 |
| `DDAYPEN_AUTH_SKIP_EMAIL_VERIFICATION` | (비움) | **시연 기간에만** `true`. 가입하면 메일 없이 바로 로그인(5.2). 시연이 끝나면 지운다 |

로컬 `backend/.env`는 이미지에 들어가지 않는다(`.dockerignore`).

## 3. 배포 순서 (명령은 직접 실행)

### 3.1 배포 전 확인 (로컬)

```powershell
# 백엔드 테스트
cd backend
.\gradlew.bat test
# 프론트 테스트·린트·빌드
cd ..\frontend
npm test
npm run lint
npm run build
```

Docker가 있으면 이미지를 미리 확인한다(선택).

```powershell
cd ..
docker build -t ddaypen .
# 로컬 PostgreSQL로 실행해 보기: 값은 직접 채운다(명령 기록에 비밀번호가 남지 않게 주의)
docker run --rm -p 10000:10000 -e DATABASE_URL="postgres://사용자:비밀번호@host.docker.internal:5432/ddaypen" -e DDAYPEN_AI_KEY_SECRET="base64 32바이트" ddaypen
# 다른 창에서
curl http://localhost:10000/api/health
```

### 3.2 GitHub에 올리기 (저장소가 아직 원격에 없음)

GitHub에서 **비공개** 저장소를 만든 뒤:

```powershell
git remote add origin https://github.com/<계정>/<저장소>.git
git push -u origin main
```

### 3.3 Neon에서 DB 만들기 (화면 조작)

1. Neon 가입 → **New Project**: 이름 `ddaypen`, Postgres **17**, 리전 **AWS US West 2 (Oregon)**(웹 서버와 같은 지역. 멀면 요청마다 느려진다).
2. 프로젝트 화면 → **Connect** → Database `neondb`, **Connection pooling은 끈다**(직접 연결. Flyway 마이그레이션이 풀링 주소에서 문제를 일으킬 수 있다).
3. 나온 연결 문자열(`postgresql://사용자:비밀번호@ep-…ap-southeast-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require`)을 복사한다. 비밀 값이니 채팅·문서·명령 기록에 붙여 넣지 않는다. 끝의 `channel_binding=require`는 있어도 되고(JDBC 드라이버가 모르는 이름이라 무시) 빼도 된다.

### 3.4 Render에서 만들기 (화면 조작)

1. Render 가입 → GitHub 연결.
2. **New → Blueprint** → 저장소 선택 → `render.yaml`을 읽어 웹 서비스 `ddaypen`을 보여 준다 → `DATABASE_URL`에 3.3의 연결 문자열을 넣고 **Apply**.
3. 서비스의 **Logs**에서 다음을 확인한다.
   - `The following 1 profile is active: "prod"`
   - Flyway: `Successfully applied 13 migrations to schema "public", now at version v13`(처음 한 번)
   - `Started BackendApplication`
4. 상태 확인:

```powershell
curl https://<서비스 이름>.onrender.com/api/health
# {"status":"UP","db":"UP"}
```

이후에는 `main`에 push할 때마다 자동으로 다시 배포된다(`autoDeployTrigger: commit`).

## 4. 배포 후 확인 체크리스트

PC 브라우저와 **휴대폰 브라우저(안드로이드 Chrome, 아이폰 Safari)** 에서 각각 확인한다. 무료 플랜이라 첫 접속은 1분쯤 걸릴 수 있다.

- [ ] `https://<서비스>.onrender.com`이 자물쇠(HTTPS)와 함께 열리고 스플래시 → 온보딩이 나온다
- [ ] 주소창에 `/planner`를 직접 치거나 새로고침해도 화면이 열린다(404가 아님)
- [ ] **가입:** 아이디·비밀번호·이메일 입력 → "메일을 확인해 주세요" 화면(메일을 켰으면 인증 메일이 온다. 스팸함도 확인)
- [ ] **인증:** 인증 생략을 켰으면 "가입이 끝났어요. 로그인해 주세요"와 함께 로그인 화면으로 간다. 껐으면 5.2의 SQL로 관리자가 인증 처리
- [ ] **로그인** → 홈. 개발자 도구 → Application → Cookies에서 `SESSION`이 `Secure`·`HttpOnly`인지
- [ ] 설정 → 학습자 설정에서 요일별 공부 시간 저장
- [ ] **과목 추가:** 시험 날짜(휠 피커)·범위 항목
- [ ] 메모 작성 → "AI 없이 규칙으로" 분석 → 확인하고 반영
- [ ] **일정 생성:** 플래너 → 일정 만들기 → 미리보기("기본 문구로 보여 드려요": 서비스 AI 꺼짐) → 이대로 저장 → 오늘 할 일 체크
- [ ] **재조정:** 과목의 시험 날짜를 바꿈 → 플래너에 "일정에 반영되지 않은 변경이 있어요" → 변경 전·후 화면 → "그대로 두기"(바뀌지 않음) → 다시 들어가 "이대로 바꾸기"
- [ ] 캘린더 주간·월간, 다크 모드
- [ ] Render에서 **Manual Deploy → Restart service** 뒤에도 로그인이 유지된다(세션 DB 저장)
- [ ] 로그아웃 → 다시 로그인
- [ ] 휴대폰: 하단 바 5칸이 가려지지 않는지, 날짜·시간 휠, 버튼 터치 크기, 가로 스크롤 없음

## 5. 설정 상세

### 5.1 운영 PostgreSQL과 Flyway

- 연결: Render 환경 변수 `DATABASE_URL`에 넣은 Neon 연결 문자열을 쓴다. 서버가 시작할 때 `backend/.../web/DatabaseUrl`이 이를 JDBC 주소·사용자·비밀번호로 바꾼다(값은 로그에 남기지 않음).
- 마이그레이션: 서버가 켜질 때 Flyway가 `db/migration`의 V1~를 자동으로 적용한다. 따로 실행할 명령은 없다. 스키마 검증(`ddl-auto=validate`)이 맞지 않으면 서버가 시작되지 않고, 이전 배포가 계속 동작한다.
- 직접 들여다보기: Neon 화면의 **Tables**·**SQL Editor**, 또는 연결 문자열(비밀 값)로 접속한다.

```powershell
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" "<Neon 연결 문자열>"
```
```sql
select version, description, success from flyway_schema_history order by installed_rank;
```

### 5.2 이메일 (Brevo HTTPS API)

Render 무료 웹은 메일 포트(465·587)가 막혀 있어, 메일은 **Brevo 트랜잭션 메일 API(HTTPS)** 로 보낸다(`mail/BrevoEmailSender`). Brevo 무료 플랜은 하루 300통(2026-12-02 Brevo 안내 기준).

**발송 방식(`DDAYPEN_MAIL_PROVIDER`)**

| 값 | 동작 | 쓰는 곳 |
| --- | --- | --- |
| `log` | 보내지 않고 백엔드 로그에 메일 내용(링크 포함)을 출력 | 로컬 기본. **prod에서 고르면 서버가 시작되지 않는다**(링크가 로그에 남으면 로그를 볼 수 있는 사람이 남의 계정을 인증할 수 있음) |
| `disabled` | 보내지 않고 `mail disabled` 한 줄만 남김(링크·주소 없음) | prod 기본 |
| `brevo` | Brevo API로 발송. `DDAYPEN_BREVO_API_KEY`·`DDAYPEN_MAIL_FROM`이 없으면 서버가 시작되지 않는다 | 배포 |

**Brevo 준비 (화면 조작, 값은 직접 넣는다)**

1. Brevo 가입 → 계정 활성화(가입 메일 인증, 프로필 입력).
2. **발신자 등록:** Settings → **Senders, Domains & Dedicated IPs** → **Senders** → **Add a sender**. 보내는 사람 이름 `디데이펜`과 주소를 넣고, 그 주소로 온 확인 메일(코드)로 인증한다.
   - **Gmail 같은 무료 메일 주소는 인증(DKIM·DMARC)을 할 수 없다.** Brevo는 이런 발신 주소를 임시로 `@brevosend.com` 주소로 바꿔 보낸다(Brevo 도움말). 보내지기는 하지만 스팸함으로 갈 수 있다.
   - 확실하게 보내려면 **자기 도메인**을 사서 Domains → **Authenticate this email domain**으로 DNS(Brevo 코드·DKIM·DMARC)를 등록하고, 그 도메인 주소(예: `noreply@도메인`)를 발신자로 쓴다.
3. **API 키 발급:** 오른쪽 위 계정 메뉴 → **SMTP & API** → **API Keys** → **Generate a new API key**. 키(`xkeysib-…`)는 한 번만 보이니 바로 Render에 넣는다. 채팅·문서·저장소에 붙여 넣지 않는다.
   - 화면 이름은 Brevo가 바꿀 수 있다. 메뉴가 다르면 Brevo 도움말에서 "API key", "sender"로 찾는다.

**Render 환경 변수 (서비스 → Environment)**

| 이름 | 값 |
| --- | --- |
| `DDAYPEN_MAIL_PROVIDER` | `brevo` |
| `DDAYPEN_BREVO_API_KEY` | 3에서 만든 키(비밀 값) |
| `DDAYPEN_MAIL_FROM` | 2에서 인증한 발신 주소 |
| `DDAYPEN_APP_BASE_URL` | 비움(메일 링크는 Render 주소 `https://ddaypen.onrender.com`). 자체 도메인을 쓸 때만 넣는다 |
| `DDAYPEN_AUTH_SKIP_EMAIL_VERIFICATION` | **지운다**(메일 인증을 실제로 쓰려면) |

저장하면 서버가 다시 시작된다. 확인: 새 이메일로 가입 → 메일함(스팸함 포함)에 "[디데이펜] 이메일 인증" → 링크로 인증 → 로그인. Brevo 화면의 **Transactional → Logs**(또는 Statistics)에서 발송 기록도 볼 수 있다.

**동작 규칙**

- 인증 링크 24시간, 재설정 링크 30분, 둘 다 1회용. 토큰은 해시만 저장한다. 같은 사람에게 다시 보내려면 60초를 기다린다.
- **발송에 실패해도 가입·재설정 요청은 성공**한다. 로그에 `mail send failed (type=EMAIL_VERIFY, reason=status=401)`처럼 종류와 이유만 남는다(키·주소·링크 없음). 사용자는 "인증 메일 다시 보내기" 버튼(60초 뒤)으로 다시 받는다.
  - `status=401`: 키가 틀림 · `status=400`: 발신 주소가 인증되지 않음 등 · `network …`: Brevo에 닿지 못함.
- **남용 방지**(메모리, 서버 한 대 기준): 가입·인증 재발송·재설정 요청을 합쳐 **이메일당 1시간 5번, IP당 1시간 20번**. 넘으면 429 `MAIL_RATE_LIMITED`("메일 요청이 너무 잦아요…"). 실제 발송은 **서비스 전체 최근 24시간 250통**까지, 넘으면 보내지 않고 `mail daily limit reached` WARN. 수치는 `ddaypen.mail.per-email-per-hour`·`per-ip-per-hour`·`daily-limit`.
  - IP는 프록시 헤더(`X-Forwarded-For`)에서 읽으므로 꾸미면 피할 수 있다. 하루 상한은 그래도 지켜진다. 서버가 다시 시작되면 횟수는 0부터 센다.

**시연 기간 인증 생략 (메일을 켜지 않았을 때)**

- Render 서비스 → **Environment**에 `DDAYPEN_AUTH_SKIP_EMAIL_VERIFICATION` = `true`. 가입하면 메일 없이 바로 정식 계정이 되고, 켜기 전에 가입한 미인증 계정도 로그인하며 인증된다. 서버 로그에 `email verification is SKIPPED (demo only)` 경고가 남는다.
- 켜 둔 동안에는 남의 이메일 주소로도 가입할 수 있으니 **시연이 끝나면 지운다.**
- 메일도 인증 생략도 끈 상태에서 가입한 사람은 관리자가 인증 처리한다.

```sql
update users set email_verified = true where login_id = '<아이디>';
```

- 미인증 계정은 가입 15일 뒤 지워진다.

### 5.3 서비스 AI와 월 예산 상한

- `application-prod.properties`: `ddaypen.ai.default.enabled=false`, `ddaypen.ai.default.monthly-budget-krw=0`. 실수로 켜도 부르지 않는다.
- 사용자는 "내 AI에 물어보기"(서비스 비용 0)와 본인 키(Claude·Gemini·GPT, `DDAYPEN_AI_KEY_SECRET`로 암호화 저장)를 쓸 수 있다.
- 켜야 할 때(학교·약관 확인 뒤)는 코드 수정 없이 환경 변수로 덮어쓴다(환경 변수가 설정 파일보다 우선).

| 환경 변수 | 예 |
| --- | --- |
| `DDAYPEN_AI_DEFAULT_ENABLED` | `true` |
| `DDAYPEN_AI_DEFAULT_PROVIDER` | `GEMINI` |
| `DDAYPEN_AI_DEFAULT_API_KEY` | (Gemini 키) |
| `DDAYPEN_AI_DEFAULT_MONTHLYBUDGETKRW` | `3000` (월 예산 상한, 원) |
| `DDAYPEN_AI_DAILYLIMIT_MEMOANALYSIS` / `…_TASKPHRASING` | `10` / `10` |

지금 배포 값(2026-12-02): 위 표에 더해 `DDAYPEN_AI_DEFAULT_COOLDOWNSECONDS=60`, `DDAYPEN_AI_PROVIDERS_GEMINI_TIMEOUTSECONDS=60`.

Gemini 무료 티어는 약관상 18세 미만이 쓸 수 있는 앱에 쓸 수 없다(PRD 오픈 이슈).

**Gemini 지역 오류(2026-12-02 겪음):** 싱가포르 리전 서버에서 Gemini가 `400 FAILED_PRECONDITION "User location is not supported for the API use"`로 거절했다(로그 `gemini rejected status=400 … reason=…`). 싱가포르는 지원 국가지만 클라우드 서버 IP를 잘못 판정하는 사례가 Google 포럼에 여럿 있다. 키를 바꿔도 소용없고, 오리건 리전으로 새 서비스를 만들자 정상 동작했다. 화면에는 "AI 응답을 받지 못했어요"가 뜬다. 다른 나라 서버를 거쳐 우회하는 방식은 Google 약관 문제로 쓰지 않는다.

**리전을 옮길 때(Render는 리전 변경 불가 → 새 서비스):** 새 서비스에 환경 변수를 그대로 복사하되 **`DDAYPEN_AI_KEY_SECRET`은 기존 값과 같아야 한다**(다르면 사용자 AI 키를 못 푼다). `DDAYPEN_APP_BASE_URL`은 비워 두면 메일 링크가 새 주소로 바뀐다. 주소(`*.onrender.com`)가 바뀌므로 판넬 QR 등도 고친다. DB도 같은 지역의 Neon으로 옮긴다(6.3 스크립트, 원본에 옛 Neon 주소). 옛 서비스는 Suspend·Delete(무료 750시간은 서비스 전체 합), Blueprint로 만들었다면 옛 Blueprint도 지운다.

### 5.4 HTTPS

- `*.onrender.com`은 Render가 인증서를 자동으로 붙인다. 접속 주소는 언제나 `https://`로 안내한다.
- 앱 쪽: `server.forward-headers-strategy=framework`(Render 프록시 뒤의 원래 주소 인식), 세션 쿠키 `Secure`(`ddaypen.session.secure-cookie=true`)·`HttpOnly`·`SameSite=Lax`.
- 자체 도메인: Render 서비스 → **Settings → Custom Domains**에서 추가하고 DNS를 연결하면 인증서는 자동으로 붙는다. 그 뒤 `DDAYPEN_APP_BASE_URL`을 그 주소로 넣는다.

### 5.5 CORS

- **설정하지 않는다.** 프론트와 API가 같은 주소(`https://<서비스>.onrender.com`, API는 `/api`)라서 브라우저가 교차 출처 요청을 하지 않는다. 그래서 로그인 쿠키·CSRF(`XSRF-TOKEN` 쿠키 → `X-XSRF-TOKEN` 헤더)가 개발 때와 똑같이 동작한다.
- 나중에 프론트를 다른 주소로 떼어 내면 해야 할 일: CORS에서 그 출처만 허용(자격 증명 포함), 세션 쿠키를 `SameSite=None; Secure`로, CSRF 쿠키를 프론트에서 읽을 수 있게 할 방법(같은 상위 도메인 등)을 정한다.

## 6. 장애 때 되돌리기

### 6.1 앱 되돌리기

- **빌드가 실패하거나 서버가 시작되지 않으면** 새 배포는 실패로 끝나고, 이전 배포가 그대로 동작한다(Render 문서). 로그에서 원인을 본다.
- **배포는 됐는데 문제가 있으면:** 서비스 → **Deploys** → 정상이던 배포의 **Rollback** → **Rollback to this deploy**.
  - 그 배포의 빌드 결과와 환경 변수로 다시 배포된다.
  - **대시보드에서 롤백하면 자동 배포가 꺼진다.** 고친 뒤 **Settings**에서 다시 켠다.
- 코드로 되돌리기(자동 배포가 켜져 있을 때):

```powershell
git revert <문제 커밋>
git push
```

### 6.2 DB와 마이그레이션

- 롤백은 **DB를 되돌리지 않는다.** 그래서 마이그레이션은 **추가만** 한다(열·표 추가, 기존 열 삭제·이름 변경 금지). 그러면 이전 버전 앱도 새 스키마에서 그대로 동작한다(Flyway는 앱이 모르는 새 버전을 무시하고, `validate`는 남는 열을 문제 삼지 않는다).
- 마이그레이션이 잘못됐으면 되돌리는 SQL을 새 `V<n>__*.sql`로 만들어 **앞으로** 고친다. 적용된 파일은 고치지 않는다.

### 6.3 백업·복원과 Render DB에서 옮기기

**새 마이그레이션이 있는 배포 전과 시연 전에는** 직접 덤프한다. 외부 접속 주소는 비밀 값이니 명령 기록·채팅에 남기지 않는다.

```powershell
& "C:\Program Files\PostgreSQL\17\bin\pg_dump.exe" "<Neon 연결 문자열>" -Fc -f ddaypen-20261119.dump
```

복원(덮어씀, 되돌릴 수 없으니 대상 DB를 확인한 뒤):

```powershell
& "C:\Program Files\PostgreSQL\17\bin\pg_restore.exe" --clean --if-exists --no-owner -d "<Neon 연결 문자열>" ddaypen-20261119.dump
```

**처음 배포한 Render 무료 DB(`ddaypen-db`, 30일 만료)에서 Neon으로 옮기기:**

1. (데이터를 가져갈 때만) Render DB 페이지 → **Connect → External Connection** 주소로 덤프한다. 위 `pg_dump` 명령에서 주소만 바꾼다.
2. 3.3대로 Neon DB를 만든다.
3. (데이터를 가져갈 때만) 위 `pg_restore` 명령으로 Neon에 복원한다. 가져가지 않으면 이 단계를 건너뛴다. 빈 DB면 서버가 켜질 때 Flyway가 테이블을 새로 만든다.
4. Render 서비스 → **Environment** → `DATABASE_URL` 값을 Neon 연결 문자열로 바꾸고 저장한다(서버가 다시 시작된다). Render DB에 연결된 값이라 고칠 수 없으면 지우고 같은 이름으로 새로 추가한다.
5. 로그에서 Flyway·`Started BackendApplication`을 보고, `/api/health`가 `"db":"UP"`인지, 가입·과목 저장 뒤 Neon **Tables**에 데이터가 생기는지 확인한다.
6. 확인이 끝나면 Render 대시보드에서 옛 DB `ddaypen-db`를 지운다(되돌릴 수 없음). 그대로 두어도 만료되어 사라진다.

`render.yaml`에서 DB를 뺐어도 Render는 이미 만든 DB를 자동으로 지우지 않는다. `DATABASE_URL`은 `sync: false`라 Blueprint 동기화가 값을 덮어쓰지 않는다.

### 6.4 그 밖의 장애

- 월 750시간을 다 쓰면 그 달 무료 서비스가 멈춘다. 대시보드의 사용량을 본다.
- 사용자 AI 키를 못 푼다는 안내(`AI_KEY_UNREADABLE`)가 나오면 `DDAYPEN_AI_KEY_SECRET`이 바뀐 것이다. 원래 값으로 되돌리거나, 사용자에게 키를 다시 등록하게 한다.
