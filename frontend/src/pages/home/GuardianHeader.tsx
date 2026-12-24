import { useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import { Link, useNavigate } from 'react-router'
import { LogOut, Menu, X } from 'lucide-react'
import Logo from '../../components/Logo'
import { logout } from '../../api/businessApplications'
import GuardianMenuItems from './GuardianMenu'
import styles from './PetNotebook.module.scss'

/**
 * 보호자 화면의 위 머리: 로고, 로그아웃, 햄버거로 여닫는 메뉴(로그아웃도 그 안에).
 * alwaysMenu: 왼쪽 메뉴가 없는 화면(업체 찾기)은 넓은 화면에서도 햄버거를 쓴다.
 */
export default function GuardianHeader({ pending, alwaysMenu = false }: {
  /** 내가 답할 예약 수. 있으면 햄버거에 점을 찍는다 */
  pending: number
  alwaysMenu?: boolean
}) {
  const navigate = useNavigate()
  const [loggingOut, setLoggingOut] = useState(false)
  const [error, setError] = useState('')
  const [menuOpen, setMenuOpen] = useState(false)

  // 메뉴가 열려 있으면 Esc로 닫고, 뒤 화면이 스크롤되지 않게 한다.
  useEffect(() => {
    if (!menuOpen) return
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMenuOpen(false)
    }
    document.addEventListener('keydown', close)
    const overflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => {
      document.removeEventListener('keydown', close)
      document.body.style.overflow = overflow
    }
  }, [menuOpen])

  async function signOut() {
    setLoggingOut(true)
    setError('')
    try {
      await logout()
      navigate('/', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
      setMenuOpen(false)
    }
  }

  const logoutLabel = loggingOut ? '로그아웃 중' : '로그아웃'

  return (
    <>
      <header className={styles.header}>
        {/* 로고를 누르면 내 수첩(홈)으로 */}
        <Link to="/home" className={styles.homeLink} aria-label="펫생 홈"><Logo /></Link>
        <nav className={styles.headerActions} data-always={alwaysMenu || undefined} aria-label="계정">
          {!alwaysMenu && (
            <button type="button" className={styles.desktopOnly} disabled={loggingOut} onClick={signOut}>
              {logoutLabel}
            </button>
          )}
          <button type="button" className={styles.menuToggle} aria-label="메뉴 열기" aria-expanded={menuOpen}
            aria-controls="guardian-drawer" onClick={() => setMenuOpen(true)}>
            <Menu size={22} aria-hidden="true" />
            {pending > 0 && <span className={styles.menuDot} aria-label={`확인할 예약 ${pending}건`} />}
          </button>
        </nav>
      </header>
      {error && <p className={styles.error} role="alert">{error}</p>}
      {createPortal(
        <div className={styles.drawerLayer} data-always={alwaysMenu || undefined} data-open={menuOpen || undefined}
          aria-hidden={!menuOpen}>
          <div className={styles.drawerBackdrop} onClick={() => setMenuOpen(false)} />
          <nav id="guardian-drawer" className={styles.drawer} aria-label="보호자 메뉴" inert={!menuOpen}>
            <div className={styles.drawerTop}>
              <strong>메뉴</strong>
              <button type="button" className={styles.drawerClose} aria-label="메뉴 닫기"
                onClick={() => setMenuOpen(false)}><X size={22} aria-hidden="true" /></button>
            </div>
            <GuardianMenuItems onNavigate={() => setMenuOpen(false)} pendingReservations={pending} />
            <button type="button" className={styles.drawerLogout} disabled={loggingOut} onClick={signOut}>
              <LogOut size={17} aria-hidden="true" /> {logoutLabel}
            </button>
          </nav>
        </div>,
        document.body,
      )}
    </>
  )
}
