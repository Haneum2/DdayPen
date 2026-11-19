// 도움말: 사용 가이드, 개인정보 처리방침. 로그인 전(가입 화면)에서도 열 수 있다.
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useSession } from '../../layout/session.js'
import './help.css'

function HelpLayout({ title, children }) {
  const navigate = useNavigate()
  const location = useLocation()
  const { me } = useSession()

  // 앱 안에서 넘어왔을 때만 뒤로 간다. 주소로 바로 열었으면(첫 화면, key === 'default')
  // 브라우저 뒤로 가기는 앱 밖으로 나가거나 아무 일도 안 일어나므로 앱 안의 화면으로 보낸다.
  const goBack = () => {
    if (location.key !== 'default') navigate(-1)
    else navigate(me ? '/settings' : '/login', { replace: true })
  }

  return (
    <main className="dp-page help">
      <p className="help__back">
        <button type="button" onClick={goBack}>
          ← 돌아가기
        </button>
      </p>
      <h1 className="dp-title">{title}</h1>
      {children}
    </main>
  )
}

const FAQ = [
  ['일정은 AI가 짜나요?', '날짜와 시간 배분은 정해진 규칙으로 계산해요. AI는 메모를 정리하고 할 일 문구를 다듬는 데만 써서, AI를 못 쓰는 날에도 일정은 만들어져요.'],
  ['하루를 통째로 못 했어요.', '플래너에서 "재조정"을 누르면 못 한 항목을 남은 날에 다시 나눠요. 바뀌는 내용을 먼저 보여 주고, 확인해야 저장돼요.'],
  ['공부할 시간이 모자라면요?', '몰래 줄이지 않아요. 몇 분이 모자란지와 뺄 만한 항목을 보여 드리고, 직접 고르게 해요.'],
  ['다른 기기에서도 볼 수 있나요?', '같은 아이디로 로그인하면 어느 기기에서든 같은 일정을 볼 수 있어요. 화면 모드만 기기마다 따로 저장돼요.'],
]

export function GuidePage() {
  return (
    <HelpLayout title="사용 가이드">
      <section className="help__section">
        <h2 className="help__h2">처음 시작하기</h2>
        <ol className="help__steps">
          <li>
            <strong>설정 → 학습자 설정</strong>에서 요일별로 공부할 수 있는 시간을 넣어요.
          </li>
          <li>
            <strong>과목</strong> 탭에서 과목과 시험 날짜·범위를 넣어요. 범위는 "3장, 4장, 5장"처럼 나눠 쓰면 더 정확해요.
          </li>
          <li>
            교수님·선생님이 강조한 내용은 <strong>메모</strong>에 적어 두세요.
          </li>
          <li>
            <strong>플래너</strong>에서 일정을 만들고, 매일 할 일을 체크해요.
          </li>
        </ol>
      </section>

      <section className="help__section">
        <h2 className="help__h2">아래 메뉴</h2>
        <dl className="help__dl">
          <dt>홈</dt>
          <dd>가장 가까운 시험, 오늘 할 일, 이번 주, 과목, 메모를 한눈에 봐요. 누르면 해당 화면으로 가요.</dd>
          <dt>플래너</dt>
          <dd>오늘 할 일 체크리스트와 날짜별·과목별 목록, 재조정.</dd>
          <dt>캘린더</dt>
          <dd>주간·월간 달력에서 시험일과 날마다 할 양을 봐요.</dd>
          <dt>과목</dt>
          <dd>과목과 시험(날짜·범위·비중)을 넣고 고쳐요.</dd>
          <dt>메모</dt>
          <dd>수업 중 들은 중요한 내용을 적어요.</dd>
        </dl>
        <p className="help__note">메모 분석은 AI(무료 한도 안) 또는 AI 없이 규칙으로 할 수 있고, 확인한 것만 범위 항목에 반영돼요.</p>
      </section>

      <section className="help__section">
        <h2 className="help__h2">자주 묻는 질문</h2>
        {FAQ.map(([q, a]) => (
          <details key={q} className="help__faq">
            <summary>{q}</summary>
            <p>{a}</p>
          </details>
        ))}
      </section>
    </HelpLayout>
  )
}

/** 초안: 운영자 정보 등 [ ] 부분은 출시 전에 채우고 법률 검토를 받아야 한다(PRD 리스크 표). */
export function PrivacyPage() {
  return (
    <HelpLayout title="개인정보 처리방침">
      <p className="help__draft" role="note">
        초안이에요. [ ] 부분은 출시 전에 채우고 법률 검토를 거쳐 확정해요.
      </p>

      <section className="help__section">
        <h2 className="help__h2">1. 모으는 정보</h2>
        <table className="help__table">
          <thead>
            <tr>
              <th scope="col">정보</th>
              <th scope="col">언제</th>
              <th scope="col">왜</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>아이디, 이메일, 비밀번호(되돌릴 수 없는 해시로만 저장)</td>
              <td>가입</td>
              <td>로그인, 이메일 인증, 비밀번호 재설정</td>
            </tr>
            <tr>
              <td>닉네임, 학습자 유형, 요일별 공부 가능 시간</td>
              <td>설정에서 입력할 때</td>
              <td>화면 표시, 일정 계산</td>
            </tr>
            <tr>
              <td>과목, 시험 날짜·범위·비중, 난이도·학습량, 메모</td>
              <td>입력할 때</td>
              <td>학습 일정 만들기</td>
            </tr>
            <tr>
              <td>로그인 세션 쿠키</td>
              <td>로그인 중</td>
              <td>로그인 유지, 보안(위조 요청 방지)</td>
            </tr>
          </tbody>
        </table>
        <p>화면 모드와 소개 화면을 봤는지는 이 기기의 브라우저에만 저장되고 서버로 보내지 않아요.</p>
      </section>

      <section className="help__section">
        <h2 className="help__h2">2. 보관 기간</h2>
        <ul>
          <li>계정을 삭제하면 계정과 모든 학습 정보를 바로 지워요.</li>
          <li>이메일 인증을 하지 않은 계정은 가입하고 15일 뒤 지워요.</li>
          <li>법령에 따라 보관해야 하는 정보가 생기면 그 기간 동안만 따로 보관해요. [해당 시 기재]</li>
        </ul>
      </section>

      <section className="help__section">
        <h2 className="help__h2">3. 다른 곳에 맡기거나 보내는 정보</h2>
        <ul>
          <li>정보를 팔거나 다른 회사에 제공하지 않아요.</li>
          <li>서버 운영: [호스팅 업체] / 메일 발송: [메일 발송 업체]</li>
          <li>
            메모 분석(AI 기능)을 쓸 때는 분석에 필요한 메모 내용만 보내고, 서버 기록에 메모 원문을 남기지 않아요.
            서비스 기본 AI는 [Google Gemini API 무료 티어]이며, 보낸 내용이 Google 제품 개선에 쓰이거나 사람이 검토할 수 있어요.
            보내기 전에 전화번호·이메일·주민등록번호 형태는 가려요. [무료 티어 데이터 이용 문구는 법률 검토 후 확정]
            본인 AI 키(Claude)를 연결하면 해당 업체(Anthropic)의 처리방침이 적용돼요. AI 없이 규칙으로 분석하면 외부로 보내지 않아요.
          </li>
        </ul>
      </section>

      <section className="help__section">
        <h2 className="help__h2">4. 내 정보에 대한 권리</h2>
        <ul>
          <li>설정에서 내 정보를 보고 고칠 수 있고, 계정 삭제로 모든 정보를 지울 수 있어요.</li>
          <li>그 밖의 요청은 아래 연락처로 보내 주세요.</li>
        </ul>
      </section>

      <section className="help__section">
        <h2 className="help__h2">5. 만 14세 미만</h2>
        <p>[중·고등학생 가입 정책과 법정대리인 동의 방식 확정 후 기재]</p>
      </section>

      <section className="help__section">
        <h2 className="help__h2">6. 연락처</h2>
        <p>개인정보 보호 책임자: [이름] / [이메일]</p>
        <p>시행일: [날짜]</p>
      </section>

      <p>
        <Link to="/help/guide">사용 가이드 보기 ›</Link>
      </p>
    </HelpLayout>
  )
}
