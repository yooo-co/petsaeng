import { createBrowserRouter, Navigate, RouterProvider } from 'react-router'
import AccountPage from './pages/login/AccountPage'
import GuardianHomePage from './pages/home/GuardianHomePage'
import FamilyInvitePage from './pages/home/FamilyInvitePage'
import BusinessHomePage from './pages/home/BusinessHomePage'
import BusinessApplicationsPage from './pages/login/BusinessApplicationsPage'
import LoginPage from './pages/login/LoginPage'
import SignupPage from './pages/login/SignupPage'
import StatusPage from './pages/status/StatusPage'
import OperatorPage from './pages/operator/OperatorPage'

const router = createBrowserRouter([
  { path: '/', element: <LoginPage /> },
  { path: '/signup', element: <SignupPage /> },
  { path: '/find-account', element: <AccountPage action="find-account" /> },
  { path: '/reset-password', element: <AccountPage action="reset-password" /> },
  { path: '/home', element: <GuardianHomePage /> },
  { path: '/family-invite', element: <FamilyInvitePage /> },
  { path: '/business', element: <BusinessHomePage /> },
  { path: '/account/business-applications', element: <BusinessApplicationsPage /> },
  { path: '/operator', element: <OperatorPage /> },
  { path: '/operator/places', lazy: () => import('./pages/operator/OperatorPlacesPage') },
  { path: '/operator/login', lazy: () => import('./pages/operator/OperatorLoginPage') },
  { path: '/operator/password', lazy: () => import('./pages/operator/OperatorPasswordPage') },
  { path: '/operator/accounts', lazy: () => import('./pages/operator/OperatorAccountsPage') },
  // 카카오맵을 쓰는 화면은 들어갈 때 따로 불러온다.
  { path: '/places', lazy: () => import('./pages/places/PlacesPage') },
  { path: '/status', element: <StatusPage /> },
  { path: '*', element: <Navigate to="/" replace /> },
])

export default function App() {
  return <RouterProvider router={router} />
}
