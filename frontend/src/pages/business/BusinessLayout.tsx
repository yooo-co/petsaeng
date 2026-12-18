import { NavLink, Outlet, useNavigate } from 'react-router'
import { useCallback, useEffect, useState } from 'react'
import { CalendarCheck, House, LogOut, ReceiptText, Store, Stethoscope } from 'lucide-react'
import { logout } from '../../api/businessApplications'
import { type MyBusiness, getMyBusinesses } from '../../api/businessHome'
import { getReservationSummary } from '../../api/reservations'
import { businessHome } from '../../api/session'
import Select from '../../components/Select'
import { type BusinessContext, reservationCategory } from './businessContext'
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
  const [pendingRequests, setPendingRequests] = useState(0)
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
      .then((summary) => setPendingRequests(summary.requested))
      .catch(() => setPendingRequests(0))
    return () => controller.abort()
  }, [business, category, summaryVersion])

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

  const context: BusinessContext | null = business
    ? { business, pendingRequests: category ? pendingRequests : 0, refreshSummary } : null

  return (
    <div className={styles.console}>
      <aside className={styles.sidebar}>
        <div className={styles.brand}><Store size={20} aria-hidden="true" /> 펫생 업체</div>
        {businesses && business && (
          businesses.length > 1 ? (
            <div className={styles.switcher}>
              <Select label="업체 고르기" value={business.businessNumber} onChange={choose}
                options={businesses.map((item) => ({ value: item.businessNumber, label: item.name }))} />
            </div>
          ) : <p className={styles.who}><strong>{business.name}</strong></p>
        )}
        {business && (
          <nav aria-label="업체 메뉴">
            <NavLink to="/business" end><House size={18} aria-hidden="true" /> 홈</NavLink>
            {category && (
              <NavLink to="/business/reservations">
                <CalendarCheck size={18} aria-hidden="true" /> 예약 관리
                {pendingRequests > 0 && (
                  <span className={styles.navBadge} aria-label={`확인할 요청 ${pendingRequests}건`}>{pendingRequests}</span>
                )}
              </NavLink>
            )}
            {business.placeId && (
              <NavLink to="/business/place"><Stethoscope size={18} aria-hidden="true" /> 우리 병원 정보</NavLink>
            )}
            <NavLink to="/business/info"><ReceiptText size={18} aria-hidden="true" /> 업체 정보</NavLink>
          </nav>
        )}
        <button type="button" className={styles.logout} onClick={() => void signOut()} disabled={loggingOut}>
          <LogOut size={17} aria-hidden="true" /> {loggingOut ? '로그아웃 중' : '로그아웃'}
        </button>
      </aside>
      <main className={styles.main}>
        {error && <p role="alert" className={styles.error}>{error}</p>}
        {context ? <Outlet key={context.business.businessNumber} context={context} />
          : !error && <p role="status" className={styles.muted}>업체 정보를 불러오는 중이에요.</p>}
      </main>
    </div>
  )
}
