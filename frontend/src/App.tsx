import { createBrowserRouter, Navigate, RouterProvider } from 'react-router'
import ServerWakeNotice from './components/ServerWakeNotice'
import TrialBar from './components/TrialBar'
import LoginPage from './pages/login/LoginPage'

const accountPage = (action: 'find-account' | 'reset-password') => async () => {
  const { Component } = await import('./pages/login/AccountPage')
  // 두 화면이 같은 컴포넌트라, 오갈 때 앞 화면의 상태가 남지 않게 key를 준다.
  return { element: <Component key={action} action={action} /> }
}

// 첫 화면(로그인)만 바로 싣고, 나머지는 들어갈 때 불러와 처음 여는 속도를 줄인다.
const router = createBrowserRouter([
  {
    // 첫 화면 파일을 받는 짧은 동안에는 아무것도 그리지 않는다.
    hydrateFallbackElement: <></>,
    children: [
      { path: '/', element: <LoginPage /> },
      { path: '/login/kakao', lazy: () => import('./pages/login/SocialLoginPage') },
      { path: '/login/naver', lazy: () => import('./pages/login/SocialLoginPage') },
      { path: '/login/google', lazy: () => import('./pages/login/SocialLoginPage') },
      { path: '/signup/social', lazy: () => import('./pages/login/SocialSignupPage') },
      { path: '/signup', lazy: () => import('./pages/login/SignupPage') },
      { path: '/find-account', lazy: accountPage('find-account') },
      { path: '/reset-password', lazy: accountPage('reset-password') },
      { path: '/restore-account', lazy: () => import('./pages/login/RestoreAccountPage') },
      { path: '/withdraw', lazy: () => import('./pages/login/WithdrawPage') },
      { path: '/home', lazy: () => import('./pages/home/GuardianHomePage') },
      { path: '/home/entries', lazy: () => import('./pages/home/NotebookEntriesPage') },
      { path: '/family-invite', lazy: () => import('./pages/home/FamilyInvitePage') },
      { path: '/pet-transfer', lazy: () => import('./pages/home/PetTransferPage') },
      { path: '/reservations', lazy: () => import('./pages/home/MyReservationsPage') },
      { path: '/settings', element: <Navigate to="/settings/sharing" replace /> },
      { path: '/settings/sharing', lazy: () => import('./pages/home/SharingPage') },
      { path: '/settings/account', lazy: () => import('./pages/home/MyAccountPage') },
      { path: '/me', element: <Navigate to="/settings/account" replace /> },
      {
        path: '/business',
        lazy: () => import('./pages/business/BusinessLayout'),
        children: [
          { index: true, lazy: () => import('./pages/business/BusinessDashboardPage') },
          { path: 'reservations', lazy: () => import('./pages/business/BusinessReservationsPage') },
          { path: 'operations', lazy: () => import('./pages/business/BusinessPlacePage') },
          { path: 'place', element: <Navigate to="/business/operations" replace /> },
          { path: 'info', lazy: () => import('./pages/business/BusinessInfoPage') },
        ],
      },
      { path: '/account/business-applications', lazy: () => import('./pages/login/BusinessApplicationsPage') },
      { path: '/operator', lazy: () => import('./pages/operator/OperatorPage') },
      { path: '/operator/places', lazy: () => import('./pages/operator/OperatorPlacesPage') },
      { path: '/operator/login', lazy: () => import('./pages/operator/OperatorLoginPage') },
      { path: '/operator/password', lazy: () => import('./pages/operator/OperatorPasswordPage') },
      { path: '/operator/accounts', lazy: () => import('./pages/operator/OperatorAccountsPage') },
      { path: '/places', lazy: () => import('./pages/places/PlacesPage') },
      { path: '/privacy', lazy: () => import('./pages/privacy/PrivacyPage') },
      { path: '*', element: <Navigate to="/" replace /> },
    ],
  },
])

export default function App() {
  return (
    <>
      <TrialBar router={router} />
      <RouterProvider router={router} />
      {/* 배포한 무료 서버만 잠든다. 로컬에서는 필요 없다. */}
      {import.meta.env.PROD && <ServerWakeNotice />}
    </>
  )
}
