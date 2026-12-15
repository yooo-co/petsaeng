import { NavLink, useNavigate } from 'react-router'
import { useEffect, useState, type ReactNode } from 'react'
import { Building2, ClipboardList, Clock3, KeyRound, LogOut, UsersRound } from 'lucide-react'
import { logout } from '../../api/businessApplications'
import { type OperatorMe, type OperatorPermission, getOperatorMe } from '../../api/operatorAuth'
import { OperatorContext } from './operatorContext'
import styles from './OperatorPage.module.scss'


type Props = {
  title: string
  children: ReactNode
  /** 이 화면에 필요한 권한. super_admin은 최고 관리자 전용 */
  requires?: OperatorPermission | 'super_admin'
  /** 비밀번호 변경 화면. 임시 비밀번호 상태에서도 열린다 */
  passwordPage?: boolean
}

/**
 * 운영자 콘솔 공통 틀. 로그인하지 않았으면 운영자 로그인으로, 임시 비밀번호면 비밀번호 변경으로 보낸다.
 * 메뉴는 받은 권한만 보여 준다. 실제 접근 제한은 서버(SecurityConfig)가 한다.
 */
export default function OperatorLayout({ title, children, requires, passwordPage }: Props) {
  const navigate = useNavigate()
  const [me, setMe] = useState<OperatorMe | null>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'error'>('loading')
  const [loggingOut, setLoggingOut] = useState(false)
  const [error, setError] = useState('')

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

  async function signOut() {
    setLoggingOut(true)
    try {
      await logout()
      navigate('/operator/login', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  const allowed = !requires || (requires === 'super_admin' ? me?.superAdmin : me?.permissions.includes(requires))
  const can = (permission: OperatorPermission) => me?.permissions.includes(permission)

  return (
    <main className={styles.console}>
      <aside className={styles.sidebar}>
        <div className={styles.brand}><Building2 size={20} aria-hidden="true" /> 운영자 콘솔</div>
        {me && (
          <p className={styles.who}>
            <strong>{me.name}</strong>
            <small>{me.loginId}{me.superAdmin && ' · 최고 관리자'}</small>
          </p>
        )}
        {me && !me.mustChangePassword && (
          <nav aria-label="운영 메뉴">
            {can('business_review') && (
              <NavLink to="/operator" end><ClipboardList size={18} aria-hidden="true" /> 업체 등록 심사</NavLink>
            )}
            {can('place_info') && (
              <NavLink to="/operator/places"><Clock3 size={18} aria-hidden="true" /> 업체 운영 정보</NavLink>
            )}
            {me.superAdmin && (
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
      </div>
    </main>
  )
}
