import { createBrowserRouter, Navigate, RouterProvider } from 'react-router'
import ServerWakeNotice from './components/ServerWakeNotice'
import TrialBar from './components/TrialBar'
import AccountPage from './pages/login/AccountPage'
import GuardianHomePage from './pages/home/GuardianHomePage'
import FamilyInvitePage from './pages/home/FamilyInvitePage'
import BusinessLayout from './pages/business/BusinessLayout'
import BusinessApplicationsPage from './pages/login/BusinessApplicationsPage'
import LoginPage from './pages/login/LoginPage'
import SignupPage from './pages/login/SignupPage'
import OperatorPage from './pages/operator/OperatorPage'

const router = createBrowserRouter([
  { path: '/', element: <LoginPage /> },
  { path: '/signup', element: <SignupPage /> },
  { path: '/find-account', element: <AccountPage action="find-account" /> },
  { path: '/reset-password', element: <AccountPage action="reset-password" /> },
  { path: '/home', element: <GuardianHomePage /> },
  { path: '/family-invite', element: <FamilyInvitePage /> },
  { path: '/reservations', lazy: () => import('./pages/home/MyReservationsPage') },
  { path: '/me', lazy: () => import('./pages/home/MyAccountPage') },
  {
    path: '/business',
    element: <BusinessLayout />,
    children: [
      { index: true, lazy: () => import('./pages/business/BusinessDashboardPage') },
      { path: 'reservations', lazy: () => import('./pages/business/BusinessReservationsPage') },
      { path: 'operations', lazy: () => import('./pages/business/BusinessPlacePage') },
      { path: 'place', element: <Navigate to="/business/operations" replace /> },
      { path: 'info', lazy: () => import('./pages/business/BusinessInfoPage') },
    ],
  },
  { path: '/account/business-applications', element: <BusinessApplicationsPage /> },
  { path: '/operator', element: <OperatorPage /> },
  { path: '/operator/places', lazy: () => import('./pages/operator/OperatorPlacesPage') },
  { path: '/operator/login', lazy: () => import('./pages/operator/OperatorLoginPage') },
  { path: '/operator/password', lazy: () => import('./pages/operator/OperatorPasswordPage') },
  { path: '/operator/accounts', lazy: () => import('./pages/operator/OperatorAccountsPage') },
  // 카카오맵을 쓰는 화면은 들어갈 때 따로 불러온다.
  { path: '/places', lazy: () => import('./pages/places/PlacesPage') },
  { path: '*', element: <Navigate to="/" replace /> },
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
