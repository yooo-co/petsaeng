import { NavLink, Outlet, useNavigate } from 'react-router'
import { useCallback, useEffect, useState } from 'react'
import { Bell, BellOff, CalendarCheck, X, House, LogOut, ReceiptText, Stethoscope, type LucideIcon } from 'lucide-react'
import { logout } from '../../api/businessApplications'
import { type MyBusiness, getMyBusinesses } from '../../api/businessHome'
import { getReservationSummary } from '../../api/reservations'
import { businessHome } from '../../api/session'
import Logo from '../../components/Logo'
import Select from '../../components/Select'
import { type BusinessContext, reservationCategory } from './businessContext'
import useReservationEvents, {
  type ReservationEventType, reservationMessages, useNotificationPermission,
} from './useReservationEvents'
import styles from './BusinessConsole.module.scss'

const currentKey = 'petsaeng.business.current'

function rememberedBusiness() {
  try {
    return localStorage.getItem(currentKey) ?? ''
  } catch {
    return ''
  }
}

/**
 * 업체 화면 공통 틀: 왼쪽 메뉴(홈·예약 관리·우리 병원 정보·업체 정보)와 업체 고르기.
 * 로그인하지 않았으면 로그인으로, 아직 승인된 업체가 없으면 신청 내역으로 보낸다.
 */
export default function BusinessLayout() {
  const navigate = useNavigate()
  const [businesses, setBusinesses] = useState<MyBusiness[] | null>(null)
  const [current, setCurrent] = useState(rememberedBusiness)
  const [newRequests, setNewRequests] = useState(0)
  const [changeRequests, setChangeRequests] = useState(0)
  const [recentCancels, setRecentCancels] = useState(0)
  const [summaryVersion, setSummaryVersion] = useState(0)
  const [error, setError] = useState('')
  const [loggingOut, setLoggingOut] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    getMyBusinesses(controller.signal).then((items) => {
      if (!items) navigate('/', { replace: true })
      else if (items.length === 0) navigate(businessHome(true, false), { replace: true })
      else setBusinesses(items)
    }).catch(() => {
      if (!controller.signal.aborted) setError('업체 정보를 불러올 수 없어요. 새로고침해 주세요.')
    })
    return () => controller.abort()
  }, [navigate])

  const business = businesses?.find((item) => item.businessNumber === current) ?? businesses?.[0]
  const category = business ? reservationCategory(business) : null

  useEffect(() => {
    if (!business || !category) return
    const controller = new AbortController()
    getReservationSummary(business.businessNumber, controller.signal)
      .then((summary) => {
        setNewRequests(summary.newRequests)
        setChangeRequests(summary.changeRequests)
        setRecentCancels(summary.recentGuardianCancels)
      })
      .catch(() => {
        if (controller.signal.aborted) return
        setNewRequests(0)
        setChangeRequests(0)
      })
    return () => controller.abort()
  }, [business, category, summaryVersion])

  // 보호자가 요청·변경·취소하면 서버가 바로 알려 준다(SSE). 그때 요약과 예약 목록을 다시 불러온다.
  // 창을 보고 있을 때는 브라우저 알림 대신 화면 위에 잠깐 안내를 띄운다.
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const onReservationEvent = useCallback((type: ReservationEventType) => {
    setSummaryVersion((previous) => previous + 1)
    const message = reservationMessages[type]
    if (message && document.visibilityState === 'visible') setToast({ id: Date.now(), message })
  }, [])
  useEffect(() => {
    if (!toast) return
    const timer = window.setTimeout(() => setToast(null), 6000)
    return () => window.clearTimeout(timer)
  }, [toast])
  useReservationEvents(category ? business?.businessNumber ?? null : null, business?.name ?? '펫생', onReservationEvent)
  const notifications = useNotificationPermission()

  // 연결이 잠깐 끊겨 놓친 소식에 대비해 5분마다, 그리고 창으로 돌아올 때도 다시 센다.
  useEffect(() => {
    const refresh = () => {
      if (document.visibilityState === 'visible') setSummaryVersion((previous) => previous + 1)
    }
    const timer = window.setInterval(refresh, 5 * 60_000)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [])

  const refreshSummary = useCallback(() => setSummaryVersion((previous) => previous + 1), [])

  function choose(businessNumber: string) {
    setCurrent(businessNumber)
    try {
      localStorage.setItem(currentKey, businessNumber)
    } catch {
      // 기억하지 못해도 이번 화면에서는 바뀐다.
    }
  }

  async function signOut() {
    setLoggingOut(true)
    try {
      await logout()
      navigate('/', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  const onBusinessChanged = useCallback((changed: MyBusiness) => {
    setBusinesses((previous) => previous?.map((item) =>
      item.businessNumber === changed.businessNumber ? changed : item) ?? null)
  }, [])

  const context: BusinessContext | null = business
    ? {
      business, newRequests: category ? newRequests : 0, changeRequests: category ? changeRequests : 0,
      recentCancels: category ? recentCancels : 0,
      refreshSummary, onBusinessChanged, summaryVersion,
    } : null

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <span className={styles.brand}><Logo /><span className={styles.brandTag}>업체</span></span>
        <div className={styles.headerActions}>
          <button type="button" onClick={() => void signOut()} disabled={loggingOut}>
            <LogOut size={16} aria-hidden="true" /> {loggingOut ? '로그아웃 중' : '로그아웃'}
          </button>
        </div>
      </header>
      <div className={styles.dashboard}>
        {business && (
          <nav className={`${styles.panel} ${styles.menuPanel}`} aria-label="업체 메뉴">
            <h2>{business.name}</h2>
            {businesses && businesses.length > 1 && (
              <Select label="업체 고르기" value={business.businessNumber} onChange={choose}
                options={businesses.map((item) => ({ value: item.businessNumber, label: item.name }))} />
            )}
            <ul className={styles.menuItems}>
              <li><MenuLink to="/business" end icon={House} label="홈" hint="오늘 할 일 한눈에" /></li>
              {category && (
                <li>
                  <MenuLink to="/business/reservations" icon={CalendarCheck} label="예약 관리"
                    hint={newRequests + changeRequests > 0
                      ? [newRequests > 0 && `신규 ${newRequests}건`, changeRequests > 0 && `변경 ${changeRequests}건`]
                        .filter(Boolean).join(' · ')
                      : recentCancels > 0 ? `보호자 취소 ${recentCancels}건` : '요청 확정·예약 추가'}
                    attention={newRequests + changeRequests > 0 || recentCancels > 0} />
                </li>
              )}
              {business.placeId && (
                <li><MenuLink to="/business/place" icon={Stethoscope} label="우리 병원 정보" hint="운영시간·업체 찾기 미리보기" /></li>
              )}
              <li><MenuLink to="/business/info" icon={ReceiptText} label="업체 정보" hint="로그인 계정·사업자 정보" /></li>
            </ul>
            {category && notifications.permission !== 'unsupported' && (
              <>
                {notifications.on ? (
                  <button type="button" className={styles.notifyButton} data-on onClick={notifications.turnOff}>
                    <BellOff size={16} aria-hidden="true" /> 예약 알림 끄기
                  </button>
                ) : (
                  <button type="button" className={styles.notifyButton} onClick={() => void notifications.turnOn()}>
                    <Bell size={16} aria-hidden="true" /> 예약 알림 켜기
                  </button>
                )}
                {notifications.permission === 'denied' && (
                  <p className={styles.notifyHint}>브라우저에서 알림이 막혀 있어요. 주소창 왼쪽 자물쇠를 눌러 알림을 허용해 주세요.</p>
                )}
              </>
            )}
          </nav>
        )}
        <main className={styles.main}>
          {toast && (
            <div key={toast.id} className={styles.toast} role="status">
              <Bell size={16} aria-hidden="true" />
              <NavLink to="/business/reservations" onClick={() => setToast(null)}>{toast.message}</NavLink>
              <button type="button" aria-label="안내 닫기" onClick={() => setToast(null)}><X size={15} aria-hidden="true" /></button>
            </div>
          )}
          {error && <p role="alert" className={styles.error}>{error}</p>}
          {context ? <Outlet context={context} />
            : !error && <p role="status" className={styles.muted}>업체 정보를 불러오는 중이에요.</p>}
        </main>
      </div>
    </div>
  )
}

/** 왼쪽 메뉴 한 줄: 수첩의 반려동물 카드와 같은 모양(아이콘 칸 + 이름 + 한 줄 설명) */
function MenuLink({ to, end, icon: Icon, label, hint, attention }: {
  to: string
  end?: boolean
  icon: LucideIcon
  label: string
  hint: string
  attention?: boolean
}) {
  return (
    <NavLink to={to} end={end} className={styles.menuItem}>
      <span className={styles.menuIcon}><Icon size={20} aria-hidden="true" /></span>
      <span>
        <strong>{label}</strong>
        <small data-attention={attention || undefined}>{hint}</small>
      </span>
    </NavLink>
  )
}
