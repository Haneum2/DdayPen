import { Route, Routes } from 'react-router-dom'
import AppShell, { PlaceholderPage } from './layout/AppShell.jsx'
import {
  LoginPage,
  PasswordResetConfirmPage,
  PasswordResetRequestPage,
  SignupPage,
  SignupSentPage,
  VerifyEmailPage,
} from './pages/auth/AuthPages.jsx'
import SettingsPage from './pages/settings/SettingsPage.jsx'
import StylePage from './pages/StylePage.jsx'
import { SubjectFormPage, SubjectsPage } from './pages/subjects/SubjectPages.jsx'

export default function App() {
  return (
    <Routes>
      {/* 로그인 필요: 하단 탭 4개 */}
      <Route element={<AppShell />}>
        <Route path="/" element={<PlaceholderPage title="오늘" />} />
        <Route path="/schedule" element={<PlaceholderPage title="일정" />} />
        <Route path="/subjects" element={<SubjectsPage />} />
        <Route path="/subjects/new" element={<SubjectFormPage />} />
        <Route path="/subjects/:id/edit" element={<SubjectFormPage />} />
        <Route path="/notes" element={<PlaceholderPage title="메모" />} />
        <Route path="/settings" element={<SettingsPage />} />
      </Route>

      <Route path="/signup" element={<SignupPage />} />
      <Route path="/signup/sent" element={<SignupSentPage />} />
      <Route path="/verify-email" element={<VerifyEmailPage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/password-reset" element={<PasswordResetRequestPage />} />
      <Route path="/password-reset/confirm" element={<PasswordResetConfirmPage />} />
      <Route path="/style" element={<StylePage />} />
    </Routes>
  )
}
