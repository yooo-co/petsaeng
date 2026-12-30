import { NavLink, useNavigate } from 'react-router'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Building2, ClipboardList, Clock3, KeyRound, LogOut, Menu, UsersRound, X } from 'lucide-react'
import { logout } from '../../api/businessApplications'
import { type OperatorMe, type OperatorPermission, getOperatorMe } from '../../api/operatorAuth'
import { OperatorContext } from './operatorContext'
import SiteFooter from '../../components/SiteFooter'
import styles from './OperatorPage.module.scss'

type Props = {
  title: string
  children: ReactNode
  /** 이 화면에 필요한 권한 */
  requires?: OperatorPermission
  /** 비밀번호 변경 화면. 임시 비밀번호 상태에서도 열린다 */
  passwordPage?: boolean
}

/**
 * 운영자 콘솔 공통 틀. 로그인하지 않았으면 운영자 로그인으로, 임시 비밀번호면 비밀번호 변경으로 보낸다.
 * 좁은 화면에서는 왼쪽 메뉴 대신 오른쪽 위 햄버거 버튼으로 여닫는 메뉴를 쓴다.
 * 메뉴는 받은 권한만 보여 준다. 실제 접근 제한은 서버(SecurityConfig)가 한다.
 */
export default function OperatorLayout({ title, children, requires, passwordPage }: Props) {
  const navigate = useNavigate()
  const [me, setMe] = useState<OperatorMe | null>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'error'>('loading')
  const [loggingOut, setLoggingOut] = useState(false)
  const [error, setError] = useState('')
  const [menuOpen, setMenuOpen] = useState(false)
  const toggle = useRef<HTMLButtonElement>(null)
  const closeButton = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    const controller = new AbortController()
    getOperatorMe(controller.signal).then((found) => {
      if (!found) {
        navigate('/operator/login', { replace: true })
        return
      }
      if (found.mustChangePassword && !passwordPage) {
        navigate('/operator/password', { replace: true })
        return
      }
      setMe(found)
      setState('ready')
    }).catch(() => {
      if (!controller.signal.aborted) setState('error')
    })
    return () => controller.abort()
  }, [navigate, passwordPage])

  // 메뉴가 열려 있으면 Esc로 닫고, 뒤 화면이 스크롤되지 않게 한다. 닫으면 열었던 버튼으로 돌아간다.
  useEffect(() => {
    if (!menuOpen) return
    const opener = toggle.current
    closeButton.current?.focus()
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMenuOpen(false)
    }
    document.addEventListener('keydown', close)
    const overflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => {
      document.removeEventListener('keydown', close)
      document.body.style.overflow = overflow
      opener?.focus()
    }
  }, [menuOpen])

  async function signOut() {
    setLoggingOut(true)
    try {
      await logout()
      navigate('/operator/login', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
      setMenuOpen(false)
    }
  }

  const allowed = !requires || me?.permissions.includes(requires)
  const can = (permission: OperatorPermission) => me?.permissions.includes(permission)

  return (
    <main className={styles.console} data-open={menuOpen || undefined}>
      <header className={styles.mobileBar}>
        <div className={styles.brand}><Building2 size={20} aria-hidden="true" /> 운영자 콘솔</div>
        <button ref={toggle} type="button" aria-label="메뉴 열기" aria-expanded={menuOpen} aria-controls="operator-menu"
          onClick={() => setMenuOpen(true)}>
          <Menu size={22} aria-hidden="true" />
        </button>
      </header>
      <div className={styles.scrim} onClick={() => setMenuOpen(false)} />
      <aside id="operator-menu" className={styles.sidebar} aria-label="운영자 메뉴">
        <div className={styles.sideTop}>
          <div className={styles.brand}><Building2 size={20} aria-hidden="true" /> 운영자 콘솔</div>
          <button ref={closeButton} type="button" className={styles.menuClose} aria-label="메뉴 닫기"
            onClick={() => setMenuOpen(false)}><X size={22} aria-hidden="true" /></button>
        </div>
        {me && (
          <p className={styles.who}>
            <strong>{me.name}</strong>
            <small>{me.loginId}{me.superAdmin && ' · 최고 관리자'}</small>
          </p>
        )}
        {me && !me.mustChangePassword && (
          <nav aria-label="운영 메뉴" onClick={() => setMenuOpen(false)}>
            {can('business_review') && (
              <NavLink to="/operator" end><ClipboardList size={18} aria-hidden="true" /> 업체 등록 심사</NavLink>
            )}
            {can('place_info') && (
              <NavLink to="/operator/places"><Clock3 size={18} aria-hidden="true" /> 업체 운영 정보</NavLink>
            )}
            {can('operator_admin') && (
              <NavLink to="/operator/accounts"><UsersRound size={18} aria-hidden="true" /> 운영자 계정</NavLink>
            )}
            <NavLink to="/operator/password"><KeyRound size={18} aria-hidden="true" /> 비밀번호 변경</NavLink>
          </nav>
        )}
        <button type="button" onClick={signOut} disabled={loggingOut}><LogOut size={17} aria-hidden="true" /> 로그아웃</button>
      </aside>
      <div className={styles.content}>
        <h1>{title}</h1>
        {error && <p className={styles.notice} role="alert">{error}</p>}
        {state === 'loading' && <p role="status">운영자 정보를 확인하는 중이에요.</p>}
        {state === 'error' && <p role="alert">운영자 정보를 불러오지 못했어요. 새로고침해 주세요.</p>}
        {state === 'ready' && (allowed
          ? <OperatorContext.Provider value={me}>{children}</OperatorContext.Provider>
          : <p role="alert" className={styles.empty}>이 메뉴를 쓸 권한이 없어요. 필요하면 최고 관리자에게 요청해 주세요.</p>)}
        <SiteFooter />
      </div>
    </main>
  )
}
