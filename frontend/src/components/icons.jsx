// 손으로 그린 느낌의 선 아이콘 (24×24). 장식용이라 항상 aria-hidden, 이름은 옆 글자나 aria-label로 붙인다.

function Icon({ children, size = 24 }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.9"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {children}
    </svg>
  )
}

export const HomeIcon = (p) => (
  <Icon {...p}>
    <path d="M3.8 11.6 12 4.4l8.3 7.3" />
    <path d="M6.3 9.8v9.8h11.5V9.6" />
    <path d="M10.3 19.6v-5.1h3.5v5.1" />
  </Icon>
)

export const PlannerIcon = (p) => (
  <Icon {...p}>
    <path d="M6.2 3.6h11.7c.6 0 .9.4.9.9v15.2c0 .5-.4.8-.9.8H6.1c-.5 0-.8-.3-.8-.8V4.5c0-.5.4-.9.9-.9z" />
    <path d="m8.3 9 1.4 1.4 2.5-2.7" />
    <path d="M14 9.1h2.6" />
    <path d="m8.3 14.4 1.4 1.4 2.5-2.7" />
    <path d="M14 14.5h2.6" />
  </Icon>
)

export const CalendarIcon = (p) => (
  <Icon {...p}>
    <path d="M4.6 6.3h14.9c.4 0 .7.3.7.7v12.3c0 .5-.3.8-.8.8H4.6c-.4 0-.8-.3-.8-.8V7.1c0-.5.3-.8.8-.8z" />
    <path d="M3.9 10.4h16.2" />
    <path d="M8.2 4v4" />
    <path d="M15.8 4v4" />
    <path d="M8.3 14.4h2.2M13.6 14.4h2.2M8.3 17.3h2.2" />
  </Icon>
)

export const SubjectIcon = (p) => (
  <Icon {...p}>
    <path d="M3.8 5.6c2.7-1.1 5.4-.9 8.2 1.1 2.8-2 5.5-2.2 8.2-1.1v13.1c-2.7-1-5.4-.8-8.2 1.1-2.8-1.9-5.5-2.1-8.2-1.1z" />
    <path d="M12 6.8v12.9" />
  </Icon>
)

export const MemoIcon = (p) => (
  <Icon {...p}>
    <path d="M5 4.4h14v10.2l-5.1 5H5.1z" />
    <path d="M19 14.5h-4.3c-.5 0-.8.3-.8.8v4.3" />
    <path d="M8.2 8.8h7.4M8.2 11.8h4.6" />
  </Icon>
)

export const EyeIcon = (p) => (
  <Icon {...p}>
    <path d="M2.6 12.2C4.7 8.3 8 6.2 12 6.2s7.3 2.1 9.4 6c-2.1 3.8-5.4 5.8-9.4 5.8s-7.3-2-9.4-5.8z" />
    <circle cx="12" cy="12.1" r="2.9" />
  </Icon>
)

export const EyeOffIcon = (p) => (
  <Icon {...p}>
    <path d="M2.6 12.2C4.7 8.3 8 6.2 12 6.2s7.3 2.1 9.4 6c-2.1 3.8-5.4 5.8-9.4 5.8s-7.3-2-9.4-5.8z" />
    <circle cx="12" cy="12.1" r="2.9" />
    <path d="M4 3.8 20.2 20.3" strokeWidth="2.2" />
  </Icon>
)

export const GearIcon = (p) => (
  <Icon {...p}>
    <circle cx="12" cy="12" r="6.3" />
    <circle cx="12" cy="12" r="2.4" />
    <path
      strokeWidth="2.6"
      d="M12 5.4V2.8M16.7 7.3l1.8-1.8M18.6 12h2.6M16.7 16.7l1.8 1.8M12 18.6v2.6M7.3 16.7l-1.8 1.8M5.4 12H2.8M7.3 7.3 5.5 5.5"
    />
  </Icon>
)

export const LockIcon = (p) => (
  <Icon {...p}>
    <rect x="5.2" y="10.6" width="13.6" height="9.4" rx="2" />
    <path d="M8.3 10.5V7.6c0-2.2 1.6-3.8 3.7-3.8s3.7 1.6 3.7 3.8v2.9" />
  </Icon>
)

export const UnlockIcon = (p) => (
  <Icon {...p}>
    <rect x="5.2" y="10.6" width="13.6" height="9.4" rx="2" />
    <path d="M8.3 10.5V7.6c0-2.2 1.6-3.8 3.7-3.8 1.6 0 2.9.9 3.4 2.3" />
  </Icon>
)
