import { Link } from 'react-router'
import { useEffect, useState } from 'react'
import { AlertCircle, CalendarClock, CalendarDays, CalendarSync, ChevronRight, ClipboardPen, Inbox } from 'lucide-react'
import { getMyPlace } from '../../api/businessHome'
import { type ReservationSummary, getReservationSummary } from '../../api/reservations'
import type { Place } from '../../api/places'
import ReservationItem from './ReservationItem'
import { reservationCategory, useBusiness } from './businessContext'
import styles from './BusinessConsole.module.scss'

/** 업체 홈: 오늘 처리할 일(확인할 예약 요청, 오늘 예약)과 업체 찾기에 보이는 상태를 모아 보여 준다. */
export function Component() {
  const { business } = useBusiness()
  const category = reservationCategory(business)
  const [summary, setSummary] = useState<ReservationSummary | null>(null)
  const [summaryError, setSummaryError] = useState(false)
  const [place, setPlace] = useState<Place | null>(null)

  useEffect(() => {
    if (!category) return
    const controller = new AbortController()
    getReservationSummary(business.businessNumber, controller.signal).then(setSummary).catch(() => {
      if (!controller.signal.aborted) setSummaryError(true)
    })
    return () => controller.abort()
  }, [business, category])

  useEffect(() => {
    if (!business.placeId) return
    const controller = new AbortController()
    getMyPlace(business.businessNumber, controller.signal).then(setPlace).catch(() => setPlace(null))
    return () => controller.abort()
  }, [business])

  return (
    <>
      <header className={styles.pageHeader}>
        <p className={styles.eyebrow}>업체 홈</p>
        <h1>{business.name}</h1>
      </header>

      {category && (
        <>
          <div className={styles.stats}>
            <Link to="/business/reservations?view=new" className={styles.stat}
              data-attention={summary && summary.newRequests > 0 ? true : undefined}>
              <Inbox size={20} aria-hidden="true" />
              <span><small>신규 예약 요청</small><strong>{summary ? `${summary.newRequests}건` : '–'}</strong></span>
              <ChevronRight size={18} aria-hidden="true" />
            </Link>
            <Link to="/business/reservations?view=changes" className={styles.stat}
              data-attention={summary && summary.changeRequests > 0 ? true : undefined}>
              <CalendarSync size={20} aria-hidden="true" />
              <span><small>변경 요청</small><strong>{summary ? `${summary.changeRequests}건` : '–'}</strong></span>
              <ChevronRight size={18} aria-hidden="true" />
            </Link>
            <Link to="/business/reservations?view=upcoming" className={styles.stat}>
              <CalendarDays size={20} aria-hidden="true" />
              <span><small>오늘 예약</small><strong>{summary ? `${summary.today.length}건` : '–'}</strong></span>
              <ChevronRight size={18} aria-hidden="true" />
            </Link>
            <Link to="/business/reservations?view=upcoming" className={styles.stat}>
              <CalendarClock size={20} aria-hidden="true" />
              <span><small>내일 이후 예약</small><strong>{summary ? `${summary.upcoming}건` : '–'}</strong></span>
              <ChevronRight size={18} aria-hidden="true" />
            </Link>
            {!!summary?.toRecord && (
              <Link to="/business/reservations?view=past&kind=unrecorded" className={styles.stat} data-wide>
                <ClipboardPen size={20} aria-hidden="true" />
                <span>
                  <small>방문 기록 보낼 예약</small><strong>{summary.toRecord}건</strong>
                </span>
                <em>다녀간 보호자에게 한 일과 주의할 점을 보내 주세요.</em>
                <ChevronRight size={18} aria-hidden="true" />
              </Link>
            )}
          </div>

          <section className={styles.panel} aria-labelledby="today-title">
            <h2 id="today-title">오늘 예약</h2>
            {summaryError ? <p role="alert" className={styles.error}>예약을 불러오지 못했어요.</p>
              : !summary ? <p role="status" className={styles.muted}>불러오는 중이에요.</p>
                : summary.today.length === 0 ? <p className={styles.muted}>오늘 확정된 예약이 없어요.</p>
                  : (
                    <ul className={styles.reservations}>
                      {summary.today.map((item) => <ReservationItem key={item.id} reservation={item} compact />)}
                    </ul>
                  )}
          </section>
        </>
      )}

      {business.placeId && place && !place.info && (
        <Link to="/business/operations" className={styles.alert}>
          <AlertCircle size={18} aria-hidden="true" />
          <span>
            <strong>운영시간을 아직 넣지 않았어요.</strong>
            <small>업체 찾기에 &lsquo;운영 정보 미확인&rsquo;으로 보이고 있어요. 운영시간을 넣어 주세요.</small>
          </span>
          <ChevronRight size={18} aria-hidden="true" />
        </Link>
      )}

      {!category && (
        <section className={styles.panel}>
          <p className={styles.muted}>이 업종은 아직 펫생에서 예약을 받지 않아요. 열리면 여기에서 예약을 관리할 수 있어요.</p>
        </section>
      )}
    </>
  )
}
