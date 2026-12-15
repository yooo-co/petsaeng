import { NavLink, useNavigate } from 'react-router'
import { useState, type ReactNode } from 'react'
import { Building2, ClipboardList, Clock3, LogOut } from 'lucide-react'
import { logout } from '../../api/businessApplications'
import styles from './OperatorPage.module.scss'

/** 운영자 콘솔 공통 틀: 왼쪽 메뉴와 로그아웃 */
export default function OperatorLayout({ title, children }: { title: string; children: ReactNode }) {
  const navigate = useNavigate()
  const [loggingOut, setLoggingOut] = useState(false)
  const [error, setError] = useState('')

  async function signOut() {
    setLoggingOut(true)
    try {
      await logout()
      navigate('/?next=operator', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  return (
    <main className={styles.console}>
      <aside className={styles.sidebar}>
        <div className={styles.brand}><Building2 size={20} aria-hidden="true" /> 운영자 콘솔</div>
        <nav aria-label="운영 메뉴">
          <NavLink to="/operator" end><ClipboardList size={18} aria-hidden="true" /> 업체 등록 심사</NavLink>
          <NavLink to="/operator/places"><Clock3 size={18} aria-hidden="true" /> 업체 운영 정보</NavLink>
        </nav>
        <button type="button" onClick={signOut} disabled={loggingOut}><LogOut size={17} aria-hidden="true" /> 로그아웃</button>
      </aside>
      <div className={styles.content}>
        <h1>{title}</h1>
        {error && <p className={styles.notice} role="alert">{error}</p>}
        {children}
      </div>
    </main>
  )
}
