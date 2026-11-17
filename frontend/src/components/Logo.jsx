// 임시 로고: 빨간 도장 안에 펜촉과 "D". 정식 로고가 생기면 이 파일만 바꾼다.
// (public/favicon.svg 도 같은 모양)

export function LogoMark({ size = 48, className = '' }) {
  return (
    <svg className={className} width={size} height={size} viewBox="0 0 64 64" aria-hidden="true">
      <g fill="none" stroke="var(--color-pen-red, #d9483b)" strokeLinecap="round" strokeLinejoin="round">
        {/* 손으로 찍은 듯 살짝 찌그러진 겹 테두리 */}
        <path strokeWidth="3.2" d="M32 4.5c15.6-.4 27.8 12 27.4 27.6-.3 15.3-12.6 27.6-27.9 27.4C16.2 59.3 4.3 47 4.6 31.7 4.9 16.6 17 4.9 32 4.5z" />
        <path strokeWidth="1.4" d="M32 9.6c12.8-.2 22.5 9.8 22.3 22.5-.2 12.4-10.1 22.2-22.6 22.1C19.3 54 9.6 44.2 9.8 31.8 10 19.5 19.8 9.8 32 9.6z" />
        {/* D */}
        <path strokeWidth="4.2" d="M22 19.5v25.2h7.6c8 0 13-5.4 13-12.7 0-7.4-5.2-12.5-13.2-12.5H22z" />
      </g>
      {/* 펜촉: D 오른쪽 아래로 비스듬히 */}
      <g transform="rotate(38 46 44)">
        <path fill="var(--color-ink, #2b2a33)" d="M42.5 34h7l1.6 9.5L46 52.5l-5.1-9z" />
        <path fill="none" stroke="var(--color-paper, #fdfbf4)" strokeWidth="1.3" strokeLinecap="round" d="M46 41.5v8.4" />
        <circle cx="46" cy="40.6" r="1.4" fill="var(--color-paper, #fdfbf4)" />
      </g>
    </svg>
  )
}

const WORD = '디데이펜'

/** 글자는 이미지가 아니라 실제 텍스트. 글자마다 --i 순번을 줘서 CSS가 차례로 띄운다(스플래시). */
export function Logo({ size = 96 }) {
  return (
    <div className="dp-logo">
      <LogoMark size={size} className="dp-logo__mark" />
      <span className="dp-logo__word" aria-label={WORD}>
        {[...WORD].map((ch, i) => (
          <span key={i} className="dp-logo__char" style={{ '--i': i }} aria-hidden="true">
            {ch}
          </span>
        ))}
      </span>
    </div>
  )
}
