import { useState, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import { PawPrint } from 'lucide-react'
import { logout } from '../../api/businessApplications'
import GuardianMenu from './GuardianMenu'
import styles from './PetNotebook.module.scss'

/**
 * 보호자 화면의 틀: 위 머리(펫생, 로그아웃), 제목, 왼쪽 서랍(side + 메뉴), 오른쪽 본문.
 * side: 메뉴 위에 둘 패널(수첩의 반려동물 목록 등)
 */
export default function GuardianShell({ title, side, children }: {
  title: string
  side?: ReactNode
  children: ReactNode
}) {
  const navigate = useNavigate()
  const [loggingOut, setLoggingOut] = useState(false)
  const [error, setError] = useState('')

  async function signOut() {
    setLoggingOut(true)
    setError('')
    try {
      await logout()
      navigate('/', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        {/* 로고를 누르면 내 수첩(홈)으로 */}
        <Link to="/home" className={styles.homeLink}><PawPrint size={19} aria-hidden="true" /> 펫생</Link>
        <nav className={styles.headerActions} aria-label="계정">
          <button type="button" disabled={loggingOut} onClick={signOut}>{loggingOut ? '로그아웃 중' : '로그아웃'}</button>
        </nav>
      </header>
      <div className={styles.heading}>
        <h1>{title}</h1>
      </div>
      {error && <p className={styles.error} role="alert">{error}</p>}
      <div className={styles.dashboard}>
        <div className={styles.side}>
          {side}
          <GuardianMenu />
        </div>
        <div className={styles.sections}>{children}</div>
      </div>
    </main>
  )
}
