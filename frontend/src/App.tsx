import AccountPage from './pages/login/AccountPage'
import GuardianHomePage from './pages/home/GuardianHomePage'
import FamilyInvitePage from './pages/home/FamilyInvitePage'
import BusinessHomePage from './pages/home/BusinessHomePage'
import BusinessApplicationsPage from './pages/login/BusinessApplicationsPage'
import LoginPage from './pages/login/LoginPage'
import SignupPage from './pages/login/SignupPage'
import StatusPage from './pages/status/StatusPage'
import OperatorPage from './pages/operator/OperatorPage'

export default function App() {
  switch (window.location.pathname) {
    case '/business':
      return <BusinessHomePage />
    case '/family-invite':
      return <FamilyInvitePage />
    case '/home':
      return <GuardianHomePage />
    case '/operator':
      return <OperatorPage />
    case '/account/business-applications':
      return <BusinessApplicationsPage />
    case '/signup':
      return <SignupPage />
    case '/find-account':
      return <AccountPage action="find-account" />
    case '/reset-password':
      return <AccountPage action="reset-password" />
    case '/status':
      return <StatusPage />
    default:
      return <LoginPage />
  }
}
