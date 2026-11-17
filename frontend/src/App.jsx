import { Route, Routes } from 'react-router-dom'
import AppShell, { PlaceholderPage } from './layout/AppShell.jsx'
import Launch from './layout/Launch.jsx'
import {
  LoginPage,
  PasswordResetConfirmPage,
  PasswordResetRequestPage,
  SignupPage,
  SignupSentPage,
  VerifyEmailPage,
} from './pages/auth/AuthPages.jsx'
import { GuidePage, PrivacyPage } from './pages/help/HelpPages.jsx'
import HomePage from './pages/home/HomePage.jsx'
import OnboardingPage from './pages/onboarding/OnboardingPage.jsx'
import SettingsPage from './pages/settings/SettingsPage.jsx'
import StylePage from './pages/StylePage.jsx'
import { SubjectFormPage, SubjectsPage } from './pages/subjects/SubjectPages.jsx'

export default function App() {
  return (
    <Launch>
      <Routes>
        {/* 로그인 필요: 하단 바 5칸 + 설정(톱니바퀴) */}
        <Route element={<AppShell />}>
          <Route path="/" element={<HomePage />} />
          <Route path="/planner" element={<PlaceholderPage title="플래너">오늘 할 일과 날짜별 목록이 여기에 생겨요.</PlaceholderPage>} />
          <Route path="/calendar" element={<PlaceholderPage title="캘린더">주간·월간 달력이 여기에 생겨요.</PlaceholderPage>} />
          <Route path="/subjects" element={<SubjectsPage />} />
          <Route path="/subjects/new" element={<SubjectFormPage />} />
          <Route path="/subjects/:id/edit" element={<SubjectFormPage />} />
          <Route path="/notes" element={<PlaceholderPage title="메모">교수님·선생님이 말한 내용을 적는 곳이 여기에 생겨요.</PlaceholderPage>} />
          <Route path="/settings" element={<SettingsPage />} />
        </Route>

        <Route path="/welcome" element={<OnboardingPage />} />
        <Route path="/signup" element={<SignupPage />} />
        <Route path="/signup/sent" element={<SignupSentPage />} />
        <Route path="/verify-email" element={<VerifyEmailPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/password-reset" element={<PasswordResetRequestPage />} />
        <Route path="/password-reset/confirm" element={<PasswordResetConfirmPage />} />
        <Route path="/help/guide" element={<GuidePage />} />
        <Route path="/help/privacy" element={<PrivacyPage />} />
        <Route path="/style" element={<StylePage />} />
      </Routes>
    </Launch>
  )
}
