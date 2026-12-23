import { useEffect, useState, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { Link, useNavigate } from 'react-router'
import { LogOut, Menu, X } from 'lucide-react'
import Logo from '../../components/Logo'
import { logout } from '../../api/businessApplications'
import GuardianMenuItems from './GuardianMenu'
import useMyReservations from './useMyReservations'
import { isActive, isProposal } from '../../api/reservations'
import styles from './PetNotebook.module.scss'

/**
 * 보호자 화면의 틀: 위 머리(펫생, 로그아웃), 제목, 왼쪽 서랍(side + 메뉴), 오른쪽 본문.
 * 좁은 화면에서는 왼쪽 메뉴 대신 오른쪽 위 햄버거 버튼으로 여닫는 메뉴를 쓴다(로그아웃도 그 안에).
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
  const [menuOpen, setMenuOpen] = useState(false)
  // 병원이 시각을 바꿔 내 수락을 기다리는 예약 수(메뉴에 알림으로). 업체가 처리하면 바로 다시 센다(SSE).
  const { items } = useMyReservations()
  const pending = items?.filter((item) => isProposal(item) && isActive(item)).length ?? 0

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
    <main className={styles.page}>
      <header className={styles.header}>
        {/* 로고를 누르면 내 수첩(홈)으로 */}
        <Link to="/home" className={styles.homeLink} aria-label="펫생 홈"><Logo /></Link>
        <nav className={styles.headerActions} aria-label="계정">
          <button type="button" className={styles.desktopOnly} disabled={loggingOut} onClick={signOut}>
            {logoutLabel}
          </button>
          <button type="button" className={styles.menuToggle} aria-label="메뉴 열기" aria-expanded={menuOpen}
            aria-controls="guardian-drawer" onClick={() => setMenuOpen(true)}>
            <Menu size={22} aria-hidden="true" />
            {pending > 0 && <span className={styles.menuDot} aria-label={`확인할 예약 ${pending}건`} />}
          </button>
        </nav>
      </header>
      <div className={styles.heading}>
        <h1>{title}</h1>
      </div>
      {error && <p className={styles.error} role="alert">{error}</p>}
      <div className={styles.dashboard}>
        <div className={styles.side}>
          {side}
          <nav className={`${styles.panel} ${styles.menuPanel}`} aria-label="보호자 메뉴">
            <h2>메뉴</h2>
            <GuardianMenuItems pendingReservations={pending} submenu />
          </nav>
        </div>
        <div className={styles.sections}>{children}</div>
      </div>
      {createPortal(
        <div className={styles.drawerLayer} data-open={menuOpen || undefined} aria-hidden={!menuOpen}>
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
    </main>
  )
}
