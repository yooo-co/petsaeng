import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { useCallback, useEffect, useState } from 'react'
import {
  Bell, Building2, CalendarCheck, ChevronRight, CircleUserRound, Clock3, House, LogOut, Menu, ReceiptText, X,
  type LucideIcon,
} from 'lucide-react'
import { logout } from '../../api/businessApplications'
import { type MyBusiness, getMyBusinesses } from '../../api/businessHome'
import { type ReservationSummary, getReservationSummary } from '../../api/reservations'
import { businessHome } from '../../api/session'
import Logo from '../../components/Logo'
import Select from '../../components/Select'
import SiteFooter from '../../components/SiteFooter'
import { type BusinessContext, reservationCategory } from './businessContext'
import useReservationEvents, {
  type ReservationEventType, isMuted, reservationMessages,
} from './useReservationEvents'
import styles from './BusinessConsole.module.scss'

const currentKey = 'petsaeng.business.current'

/** 위쪽 경로 표시(펫생 파트너 > 지금 화면) */
const pageNames: Record<string, string> = {
  '/business': '홈',
  '/business/reservations': '예약 관리',
  '/business/operations': '운영 관리',
  '/business/info': '업체 정보',
}

function rememberedBusiness() {
  try {
    return localStorage.getItem(currentKey) ?? ''
  } catch {
    return ''
  }
}

/**
 * 업체 화면 공통 틀: 화면 왼쪽에 붙은 사이드바(로고·업체·메뉴·계정)와 오른쪽 본문(경로 표시 + 화면).
 * 좁은 화면에서는 사이드바가 햄버거 버튼으로 여는 서랍이 된다.
 * 로그인하지 않았으면 로그인으로, 아직 승인된 업체가 없으면 신청 내역으로 보낸다.
 */
export function Component() {
  const navigate = useNavigate()
  const [businesses, setBusinesses] = useState<MyBusiness[] | null>(null)
  const [current, setCurrent] = useState(rememberedBusiness)
  const [loaded, setLoaded] = useState<{ businessNumber: string; summary: ReservationSummary } | null>(null)
  const [summaryFailed, setSummaryFailed] = useState(false)
  const [summaryVersion, setSummaryVersion] = useState(0)
  const [error, setError] = useState('')
  const [loggingOut, setLoggingOut] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  const location = useLocation()
  const pageName = pageNames[location.pathname.replace(/\/$/, '')] ?? ''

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
  // 업체를 바꾼 직후에는 앞 업체의 요약을 쓰지 않는다.
  const summary = category && loaded?.businessNumber === business?.businessNumber ? loaded?.summary ?? null : null
  // 다시 세지 못했으면 확인할 요청 수를 보이지 않는다.
  const newRequests = summary && !summaryFailed ? summary.newRequests : 0
  const changeRequests = summary && !summaryFailed ? summary.changeRequests : 0
  const recentCancels = summary?.recentGuardianCancels ?? 0

  useEffect(() => {
    if (!business || !category) return
    const controller = new AbortController()
    getReservationSummary(business.businessNumber, controller.signal)
      .then((found) => {
        setLoaded({ businessNumber: business.businessNumber, summary: found })
        setSummaryFailed(false)
      })
      .catch(() => {
        if (!controller.signal.aborted) setSummaryFailed(true)
      })
    return () => controller.abort()
  }, [business, category, summaryVersion])

  // 보호자가 요청·변경·취소하면 서버가 바로 알려 준다(SSE). 그때 요약과 예약 목록을 다시 불러온다.
  // 창을 보고 있을 때는 브라우저 알림 대신 화면 위에 잠깐 안내를 띄운다(예약 알림을 끄면 띄우지 않는다).
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const onReservationEvent = useCallback((type: ReservationEventType) => {
    setSummaryVersion((previous) => previous + 1)
    const message = reservationMessages[type]
    if (message && document.visibilityState === 'visible' && !isMuted()) setToast({ id: Date.now(), message })
  }, [])
  useEffect(() => {
    if (!toast) return
    const timer = window.setTimeout(() => setToast(null), 6000)
    return () => window.clearTimeout(timer)
  }, [toast])
  useReservationEvents(category ? business?.businessNumber ?? null : null, business?.name ?? '펫생', onReservationEvent)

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
      business, summary, summaryFailed, newRequests, changeRequests, recentCancels,
      refreshSummary, onBusinessChanged, summaryVersion,
    } : null

  const pending = newRequests + changeRequests
  const closeMenu = () => setMenuOpen(false)

  return (
    <div className={styles.shell} data-open={menuOpen || undefined}>
      <aside className={styles.sidebar} aria-label="업체 메뉴">
        <div className={styles.sideTop}>
          <Link to="/business" className={styles.brand} onClick={closeMenu} aria-label="업체 홈">
            <Logo /><span className={styles.brandTag}>업체</span>
          </Link>
          <button type="button" className={styles.menuClose} aria-label="메뉴 닫기" onClick={closeMenu}>
            <X size={20} aria-hidden="true" />
          </button>
        </div>
        {business && (
          <div className={styles.businessCard}>
            <span className={styles.businessIcon}><Building2 size={20} aria-hidden="true" /></span>
            <span className={styles.businessName}>
              <strong>{business.name}</strong>
              <small>대표 {business.representativeName}</small>
            </span>
          </div>
        )}
        {business && businesses && businesses.length > 1 && (
          <div className={styles.businessPicker}>
            <Select label="업체 고르기" value={business.businessNumber} onChange={choose}
              options={businesses.map((item) => ({ value: item.businessNumber, label: item.name }))} />
          </div>
        )}
        {business && (
          <nav aria-label="업체 메뉴">
            <ul className={styles.menuItems}>
              <li><MenuLink to="/business" end icon={House} label="홈" hint="오늘 할 일 한눈에" onClick={closeMenu} /></li>
              {category && (
                <li>
                  <MenuLink to="/business/reservations" icon={CalendarCheck} label="예약 관리" hint="예약 확인·추가"
                    onClick={closeMenu}
                    badge={pending > 0
                      ? [newRequests > 0 && `신규 ${newRequests}`, changeRequests > 0 && `변경 ${changeRequests}`]
                        .filter(Boolean).join(' · ')
                      : recentCancels > 0 ? `취소 ${recentCancels}` : undefined} />
                </li>
              )}
              {business.placeId && (
                <li><MenuLink to="/business/operations" icon={Clock3} label="운영 관리" hint="운영시간·공휴일·휴진"
                  onClick={closeMenu} /></li>
              )}
              <li><MenuLink to="/business/info" icon={ReceiptText} label="업체 정보" hint="계정·사업자 정보"
                onClick={closeMenu} /></li>
            </ul>
          </nav>
        )}
        <div className={styles.sideBottom}>
          <span className={styles.account}>
            <CircleUserRound size={22} aria-hidden="true" />
            {business ? `${business.representativeName}` : '업체 계정'}
          </span>
          <button type="button" onClick={() => void signOut()} disabled={loggingOut}>
            <LogOut size={16} aria-hidden="true" /> {loggingOut ? '로그아웃 중' : '로그아웃'}
          </button>
        </div>
      </aside>
      <button type="button" className={styles.scrim} aria-label="메뉴 닫기" tabIndex={-1} onClick={closeMenu} />

      <div className={styles.content}>
        <header className={styles.mobileBar}>
          <Link to="/business" className={styles.brand} aria-label="업체 홈">
            <Logo /><span className={styles.brandTag}>업체</span>
          </Link>
          <button type="button" className={styles.menuToggle} aria-label="메뉴 열기" aria-expanded={menuOpen}
            onClick={() => setMenuOpen(true)}>
            <Menu size={22} aria-hidden="true" />
            {pending > 0 && <span className={styles.menuDot} aria-label={`확인할 요청 ${pending}건`} />}
          </button>
        </header>
        <main className={styles.main}>
          {pageName && (
            <nav className={styles.breadcrumb} aria-label="현재 위치">
              <span>펫생 파트너</span>
              <ChevronRight size={14} aria-hidden="true" />
              <span aria-current="page">{pageName}</span>
            </nav>
          )}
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
        <SiteFooter />
      </div>
    </div>
  )
}

/** 사이드바 메뉴 한 줄: 아이콘 + 이름·한 줄 설명, 확인할 건수가 있으면 오른쪽에 배지 */
function MenuLink({ to, end, icon: Icon, label, hint, badge, onClick }: {
  to: string
  end?: boolean
  icon: LucideIcon
  label: string
  hint: string
  badge?: string
  onClick?: () => void
}) {
  return (
    <NavLink to={to} end={end} className={styles.menuItem} onClick={onClick}>
      <Icon size={20} aria-hidden="true" className={styles.menuIcon} />
      <span className={styles.menuText}>
        <strong>{label}</strong>
        <small>{hint}</small>
      </span>
      {badge && <span className={styles.menuBadge}>{badge}</span>}
    </NavLink>
  )
}
